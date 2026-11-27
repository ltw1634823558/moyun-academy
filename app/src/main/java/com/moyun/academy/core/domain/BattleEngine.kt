package com.moyun.academy.core.domain

import com.moyun.academy.core.domain.DomainQuest.BossSpec
import com.moyun.academy.core.model.*

/**
 * 战斗引擎（设计方案 8.6 公式 + 17.2 职责）：
 * reduce(state, event): BattleState —— 纯函数，无 Android 依赖、不写库。
 *
 * 学习底线（8.1）：伤害必乘 mastery 系数；只有「答对」才是造成伤害的唯一入口。
 * 绝技虽由怒气释放，但其伤害同样乘 mastery，且怒气只能由答对积攒——不存在免费大招。
 */
class BattleEngine(private val configProvider: () -> BalanceConfig) {

    /** 固定配置构造（单测与只读场景）；DI 走函数式构造以支持 P2-6 运行时重载配置。 */
    constructor(config: BalanceConfig = BalanceConfig.Default) : this({ config })

    private val config: BalanceConfig get() = configProvider()

    /** 由编队与题目构造初始状态。先手值累加比大小决定先手（8.3）。 */
    fun createInitialState(
        cards: List<Card>,
        slots: List<TeamSlot>,
        scholars: Map<String, Scholar>,
        /** 领域闯关（P8）守关 BOSS：为空时沿用普通战斗的遗忘怪兽强度。 */
        boss: BossSpec? = null
    ): BattleState {
        require(cards.isNotEmpty()) { "本场题目不可为空" }
        require(slots.isNotEmpty()) { "上阵名士不可为空" }
        require(slots.size <= 6) { "最多 6 名名士上阵" }

        val team = slots.mapNotNull { slot ->
            scholars[slot.scholarId]?.let { s ->
                // P23：养成档位真正参与属性计算（设计方案 9.1「升阶/突破只加属性」）。
                // P25：掌握度进化星级也计入（此前 starLevel 只喂一个成就，战斗里完全不生效，
                //      而设计把这条轨写成「唯一真正提升战力的路径」——名实不符）。
                // Lv.1 / 0 阶 / 0 突破 / 1 星倍率为 1.0，旧存档与新号手感不变。
                val growth = GrowthStats.apply(
                    hp = config.hpByRarity[s.rarity] ?: 80,
                    atk = config.atkByRarity[s.rarity] ?: 55,
                    def = config.defByRarity[s.rarity] ?: 8,
                    level = s.level,
                    rank = s.rank,
                    breakthrough = s.breakthrough,
                    star = s.starLevel
                )
                BattleScholarState(
                    scholarId = s.id,
                    name = s.name,
                    rarity = s.rarity,
                    position = slot.position,
                    skillType = s.skillType,
                    hp = growth.hp,
                    maxHp = growth.hp,
                    atk = growth.atk,
                    def = growth.def,
                    crit = s.crit,
                    rage = s.initialRage.coerceAtMost(config.rageMax),
                    skillName = s.skillName,
                    skillLevel = s.skillLevel,
                    paletteSeed = s.paletteSeed,
                    artKey = s.artKey
                )
            }
        }
        require(team.isNotEmpty()) { "编队中的名士 id 无效" }

        val avgDifficulty = cards.map { it.difficulty }.average().toInt().coerceAtLeast(1)
        // P8：BOSS 战在基础敌值上乘章节倍率；普通战斗倍率为 1，行为与改造前完全一致。
        val hpScale = boss?.hpMultiplier ?: 1f
        val atkScale = boss?.atkMultiplier ?: 1f
        val enemyHp = (cards.size * config.enemyHpPerCard * hpScale).toInt().coerceAtLeast(1)
        val enemyAtk = ((config.enemyBaseAtk + avgDifficulty * config.enemyAtkPerDifficulty) * atkScale)
            .toInt().coerceAtLeast(1)
        val mySpeed = team.sumOf { scholars[it.scholarId]?.speed ?: 0 }

        return BattleState(
            // P0 简化：编队确认已在进入战斗前完成（TeamScreen），此处直接进入出题阶段，
            // 保证首题 index=0 可被 Answer 处理（若停留在 TEAM_CONFIRM，onAnswer 会拒绝事件）。
            phase = BattlePhase.QUESTION_SHOW,
            cards = cards,
            currentIndex = 0,
            team = team,
            enemyHp = enemyHp,
            enemyMaxHp = enemyHp,
            enemyAtk = enemyAtk,
            combo = 0,
            maxCombo = 0,
            correctCount = 0,
            firstMoveMine = mySpeed >= config.enemyBaseSpeed,
            logs = emptyList(),
            floating = emptyList(),
            rngSeed = 20261119L, // 固定初始种子保证可复现；P1 可注入时间种子
            bossName = boss?.name.orEmpty(),
            bossTitle = boss?.title.orEmpty(),
            bossArtKey = boss?.artKey.orEmpty(),
            bossSkillName = boss?.skillName.orEmpty(),
            bossEntryLine = boss?.entryLine.orEmpty(),
            bossHitLine = boss?.hitLine.orEmpty(),
            bossWinLine = boss?.winLine.orEmpty(),
            bossLoseLine = boss?.loseLine.orEmpty()
        )
    }

    /**
     * 状态转移。严格纯函数：不修改入参，返回新 state。
     * 非法/过时事件（如结算后作答、错配 cardId、名士已阵亡）原样返回，保证事件顺序无关性。
     */
    fun reduce(state: BattleState, event: BattleEvent): BattleState {
        if (state.phase in setOf(BattlePhase.BATTLE_WIN, BattlePhase.BATTLE_LOSE, BattlePhase.SETTLE)) {
            return state // 终态幂等
        }
        return when (event) {
            is BattleEvent.Answer -> onAnswer(state, event)
            is BattleEvent.Timeout -> onWrong(state, "超时", isTimeout = true)
            is BattleEvent.Skip -> if (state.phase == BattlePhase.TEAM_CONFIRM) {
                state.copy(phase = BattlePhase.QUESTION_SHOW) // 编队确认→出题，不跳过首题
            } else {
                state
            }
            is BattleEvent.UseUltimate -> onUltimate(state, event.scholarId)
            is BattleEvent.Flee -> settle(state.copy(phase = BattlePhase.BATTLE_LOSE), win = false)
        }
    }

    // ------------------------------------------------------------------
    // 答对：唯一伤害入口
    // ------------------------------------------------------------------
    private fun onAnswer(state: BattleState, e: BattleEvent.Answer): BattleState {
        val card = state.currentCard ?: return state
        if (card.cardId != e.cardId) return state // 卡片错配，防止乱序事件
        if (state.phase != BattlePhase.QUESTION_SHOW && state.phase != BattlePhase.ANSWER_INPUT) return state

        val actor = state.team.firstOrNull { it.scholarId == e.scholarId && !it.isDown }
            ?: return state // 出招名士必须存活

        if (!e.correct) return onWrong(state, "答错", isTimeout = false, actorId = e.scholarId)

        val newCombo = state.combo + 1
        val mastery = card.mastery
        // 8.6: DMG = ATK × (0.3 + 0.7×mastery) × (1 + combo×0.1) × crit × (1+增伤-减伤)
        val masteryFactor = config.masteryBase + config.masteryScale * mastery
        val comboFactor = 1f + newCombo * config.comboStep
        val critChance = (actor.crit + if (e.costMs in 0..config.speedBonusWindowMs) config.speedCritBonus else 0f)
            .coerceIn(0f, 1f)
        val (critRoll, seedAfterCrit) = nextRandom(state.rngSeed)
        val critTriggered = critRoll < critChance
        val critFactor = if (critTriggered) config.critMultiplier else 1f
        val firstMoveFactor = if (state.firstMoveMine && state.correctCount == 0) 1f + config.firstMoveBonus else 1f
        val damage = (actor.atk * masteryFactor * comboFactor * critFactor * firstMoveFactor)
            .toInt().coerceAtLeast(1)

        val newEnemyHp = (state.enemyHp - damage).coerceAtLeast(0)
        val rageGain = config.ragePerCorrect + if (newCombo > 1) config.rageComboBonus else 0
        val newTeam = state.team.map {
            if (it.scholarId == actor.scholarId) {
                it.copy(rage = (it.rage + rageGain).coerceAtMost(config.rageMax))
            } else it
        }

        val newRage = newTeam.first { it.scholarId == actor.scholarId }.rage
        val log = BattleLogEntry(
            cardId = card.cardId, scholarId = actor.scholarId, correct = true,
            costMs = e.costMs, damage = damage, masteryUsed = mastery,
            critTriggered = critTriggered, rageAfter = newRage
        )
        val floatKind = if (critTriggered) FloatingText.Kind.CRIT else FloatingText.Kind.DAMAGE
        // P10：用独立的演出序号（而非 logs.size）——中途题目 floating 被 advance 清空后，
        // 演出快照 lastFx 仍在，保证每次出招都能触发 UI 演出（含绝技这种不写 log 的分支）。
        val fxSeq = (state.lastFx?.seq ?: 0) + 1
        val floatText = "-$damage${if (critTriggered) " 暴击" else ""}"
        val floats = state.floating + FloatingText(
            id = fxSeq.toLong(), scholarId = actor.scholarId,
            text = floatText, kind = floatKind
        )

        val next = state.copy(
            phase = BattlePhase.RESOLVE,
            enemyHp = newEnemyHp,
            combo = newCombo,
            maxCombo = maxOf(state.maxCombo, newCombo),
            correctCount = state.correctCount + 1,
            team = newTeam,
            logs = state.logs + log,
            floating = floats,
            lastFx = BattleFx(
                fxSeq, floatKind, skillName = actor.skillName, text = floatText,
                skillType = actor.skillType // P11：带出招名士技能类型，UI 选独立粒子演出
            ),
            rngSeed = seedAfterCrit
        )
        return checkEnd(next)
    }

    // ------------------------------------------------------------------
    // 答错 / 超时：连击清零，前排名士受击（8.5）
    // ------------------------------------------------------------------
    private fun onWrong(
        state: BattleState,
        reason: String,
        isTimeout: Boolean,
        actorId: String? = null
    ): BattleState {
        val card = state.currentCard
        // 超时事件没有 cardId，用当前卡；答错事件已校验过 cardId
        if (card == null) return state
        val front = state.frontline.ifEmpty { state.team.filter { !it.isDown } }
        if (front.isEmpty()) return settle(state.copy(phase = BattlePhase.BATTLE_LOSE), win = false)

        val target = front.first()
        // 受击减伤 = k/(k+DEF)，DEF 越高受伤越少（8.3）
        val taken = (state.enemyAtk * config.defMitigationK.toFloat() /
                (config.defMitigationK + target.def)).toInt().coerceAtLeast(1)
        val newHp = (target.hp - taken).coerceAtLeast(0)
        val newTeam = state.team.map { if (it.scholarId == target.scholarId) it.copy(hp = newHp) else it }

        val log = BattleLogEntry(
            cardId = card.cardId, scholarId = actorId ?: target.scholarId, correct = false,
            costMs = if (isTimeout) Long.MAX_VALUE else 0L, damage = 0,
            masteryUsed = card.mastery, critTriggered = false,
            rageAfter = newTeam.first { it.scholarId == target.scholarId }.rage
        )
        val fxSeq = (state.lastFx?.seq ?: 0) + 1
        val hurtText = "-$taken ($reason)"
        val floats = state.floating + FloatingText(
            id = fxSeq.toLong(), scholarId = target.scholarId,
            text = hurtText, kind = FloatingText.Kind.HURT
        )

        val next = state.copy(
            phase = BattlePhase.RESOLVE,
            combo = 0,
            team = newTeam,
            logs = state.logs + log,
            floating = floats,
            // P11：答错(HURT)的 skillType 保持 null——UI 不演出玩家出招特效（守住「答对才出招」）
            lastFx = BattleFx(fxSeq, FloatingText.Kind.HURT, text = hurtText)
        )
        return checkEnd(next)
    }

    // ------------------------------------------------------------------
    // 怒气技能：只能由已积攒的怒气释放；伤害同样乘 mastery（守住底线）
    // ------------------------------------------------------------------
    private fun onUltimate(state: BattleState, scholarId: String): BattleState {
        val actor = state.team.firstOrNull { it.scholarId == scholarId && it.canUltimate }
            ?: return state // 怒气不足或已阵亡：无操作
        val card = state.currentCard ?: return state
        val masteryFactor = config.masteryBase + config.masteryScale * card.mastery
        // P34：技能等级只放大「已答对攒怒气换来的」绝技；普通答题伤害不含此因子。
        val skillFactor = SkillRules.multiplier(config, actor.skillLevel)

        var newEnemyHp = state.enemyHp
        var newTeam = state.team
        var healText: FloatingText? = null
        var fxKind = FloatingText.Kind.CRIT
        var fxText = ""

        when (actor.skillType) {
            SkillType.SINGLE_TARGET, SkillType.AREA, SkillType.SUPPORT -> {
                val areaFactor = if (actor.skillType == SkillType.AREA) 0.7f else 1f
                val dmg = (actor.atk * config.ultimateMultiplier * skillFactor * masteryFactor * areaFactor)
                    .toInt().coerceAtLeast(1)
                newEnemyHp = (newEnemyHp - dmg).coerceAtLeast(0)
                // P10：绝技飘字用名士真实技能名（skillName），不再是写死的「绝技」。
                fxText = "${actor.skillName} -$dmg"
                healText = FloatingText(
                    id = (state.lastFx?.seq ?: 0).toLong() + 1000L, scholarId = actor.scholarId,
                    text = fxText, kind = fxKind
                )
            }
            SkillType.HEAL, SkillType.SHIELD -> {
                val heal = (actor.atk * config.ultimateMultiplier * skillFactor).toInt()
                newTeam = state.team.map {
                    if (!it.isDown) it.copy(hp = (it.hp + heal).coerceAtMost(it.maxHp)) else it
                }
                fxKind = FloatingText.Kind.HEAL
                fxText = "${actor.skillName} +$heal"
                healText = FloatingText(
                    id = (state.lastFx?.seq ?: 0).toLong() + 1000L, scholarId = actor.scholarId,
                    text = fxText, kind = fxKind
                )
            }
        }

        newTeam = newTeam.map {
            if (it.scholarId == actor.scholarId) it.copy(rage = it.rage - config.ultimateCost) else it
        }

        // P10：绝技也写 lastFx（修复 P9 遗留——绝技不写 logs 导致 BOSS 演出不触发）。
        // 绝技是「答对积攒怒气换来的出招」，仍守住 mastery 系数底线，演出与答对一致。
        val fxSeq = (state.lastFx?.seq ?: 0) + 1
        val next = state.copy(
            enemyHp = newEnemyHp,
            team = newTeam,
            floating = state.floating + listOfNotNull(healText),
            // P11：绝技同样带出招名士技能类型，演出与普通答对一致（绝技是答对攒怒气换来的合法出招）
            lastFx = BattleFx(fxSeq, fxKind, skillName = actor.skillName, text = fxText, skillType = actor.skillType)
        )
        return checkEnd(next)
    }

    /** 推进到下一题或结算。 */
    private fun advance(state: BattleState): BattleState {
        val nextIndex = state.currentIndex + 1
        return if (nextIndex >= state.cards.size) {
            // 题目打完但敌人未死 → 判定失败（约需答对多数卡才能胜利）
            settle(state.copy(phase = BattlePhase.QUESTION_SHOW), win = false)
        } else {
            state.copy(
                phase = BattlePhase.QUESTION_SHOW,
                currentIndex = nextIndex,
                floating = emptyList() // 清空上一题飘字（P10：lastFx 保留，供 UI 演出读刚这一击）
            )
        }
    }

    private fun checkEnd(state: BattleState): BattleState {
        // P25：检定战斗不是「打怪兽」，而是作答考试。若沿用「敌方血量归零即胜」，
        // 高练度名士两题就能把 3 题的血条打空——第 3 题根本没出，却按 2/3 判「未全对」，
        // 玩家明明全对也过不了检定。所以检定只看「题是否都答完」：全对才通过。
        if (state.exam != null) {
            if (!state.anyAlive) return settle(state.copy(phase = BattlePhase.BATTLE_LOSE), win = false)
            if (state.logs.size >= state.total) {
                return settle(state.copy(phase = BattlePhase.BATTLE_WIN), win = state.correctCount == state.total)
            }
            return advance(state)
        }
        if (state.enemyHp <= 0) return settle(state.copy(phase = BattlePhase.BATTLE_WIN), win = true)
        if (!state.anyAlive) return settle(state.copy(phase = BattlePhase.BATTLE_LOSE), win = false)
        return advance(state)
    }

    private fun settle(state: BattleState, win: Boolean): BattleState {
        val exp = state.correctCount * config.expPerCorrect + state.maxCombo * config.expPerCombo
        val gold = kotlin.math.ceil(exp / 2f).toInt()
        val result = BattleResult(
            win = win, total = state.total, correct = state.correctCount,
            maxCombo = state.maxCombo, exp = exp, gold = gold, logs = state.logs
        )
        return state.copy(phase = if (win) BattlePhase.BATTLE_WIN else BattlePhase.BATTLE_LOSE, result = result)
    }

    /** 确定性伪随机（LCG），保证 reduce 可复现、便于单测。返回 [0,1) 与下一个种子。 */
    private fun nextRandom(seed: Long): Pair<Float, Long> {
        val next = seed * 6364136223846793005L + 1442695040888963407L
        val value = ((next ushr 11) and 0x7FFFFFFFL).toFloat() / 0x80000000L.toFloat()
        return value to next
    }
}
