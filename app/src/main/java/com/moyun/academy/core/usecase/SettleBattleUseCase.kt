package com.moyun.academy.core.usecase

import com.moyun.academy.core.domain.ItemEconomy
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.domain.BalanceConfig
import com.moyun.academy.core.domain.AffinityRules
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.LeafEconomy
import com.moyun.academy.core.domain.MasteryRules
import com.moyun.academy.core.domain.RemediationCandidate
import com.moyun.academy.core.domain.RemediationEngine
import com.moyun.academy.core.domain.RemediationResult
import com.moyun.academy.core.domain.RemediationWrong
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.data.room.entity.*
import com.moyun.academy.core.model.BattleState
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.ScholarGrowth
import java.util.UUID

/**
 * 结算落库返回值。
 * @param battleId   战斗记录 id
 * @param remediated P18 回炉补漏结果（空结果表示本场无需回炉）
 * @param academy    P21 书院入账结果（经验/金币/升级补体力）；入账失败为 null，不影响结算
 * @param scholars   P23 出战名士经验入账结果（含自动升级）；无入账/失败为空列表
 */
data class SettleOutcome(
    val battleId: String,
    val remediated: RemediationResult = RemediationResult(),
    val academy: AcademyProgressUseCase.Award? = null,
    val scholars: List<ScholarExpGain> = emptyList(),
    /** P24：本场入账的金叶子总数（胜利奖励 + 掌握度里程碑）。 */
    val leafGained: Int = 0,
    /** P24：其中因「知识点首次达 80%」发放的个数，用于结算页说明来源。 */
    val leafMilestones: Int = 0,
    /** P31：本场入账的养成道具（设计 9.2：经验书/玉樱），id → 数量。 */
    val itemsGained: Map<String, Int> = emptyMap(),
    /** P25：本场按「答对该名士主领域的题」入账的好感（替代原先的纯点击「好感 +10」）。 */
    val affinity: List<AffinityGain> = emptyList()
)

/**
 * 出战名士好感入账结果（P25）。
 * 设计方案 9.1 要求好感来自「完成该名士擅长领域的题目」；第 11 节明令禁止纯点击领奖。
 */
data class AffinityGain(
    val scholarId: String,
    val name: String,
    val amount: Int
)

/**
 * 出战名士单场经验入账结果（P23）。
 * 设计方案 9.1 写明「战斗获得经验，达阈值自动升级」；此前 `scholar_progress.exp` 在生产代码里
 * 只被写 0（`GrowScholarUseCase.levelUp` 传 amount=0），名士永远停在 Lv.1。
 */
data class ScholarExpGain(
    val scholarId: String,
    val name: String,
    val expGained: Int,
    val levelBefore: Int,
    val levelAfter: Int,
    val rank: Int
) {
    val leveledUp: Boolean get() = levelAfter > levelBefore
}

/**
 * SettleBattle（P1-8）：结算落库——
 * ① battle_logs + battle_answers + team_members 同事务；
 * ② 逐题 grade 驱动 SRS 更新（到期/间隔/宿敌 lapses）；
 * ③ 答对提升对应 KP 的 mastery（学习真进度，8.1 底线）；
 * ④ P18 回炉补漏（设计方案 6.3）：答错且前置 KP 掌握度低时，把前置卡的 dueAt 提前到现在。
 * ⑤ P21 书院入账（设计方案 9.3）：本场经验/金币写入 player_state，升级补体力。
 * ⑥ P23 名士经验入账（设计方案 9.1）：每位出战名士吃满本场经验并自动升级。
 * ⑦ P24 金叶子入账（设计方案 11A.4）：胜利 +1；本场有知识点首次达 80% 掌握，每个再 +1。
 * ⑧ P25 好感入账（设计方案 9.1）：答对「出战名士主领域」的题，该名士好感 +2（单场 ≤10）。
 *
 * 回炉只改 dueAt，绝不碰 repetitions/intervalDays/ease/lapses——排期可以提前，学习历史不伪造。
 * 练习模式（P6）不走本用例，天然不触发回炉，也不产生经验/金币/名士经验/金叶子（结算页显示「不计入」）。
 */
class SettleBattleUseCase(
    private val gameDao: GameDao,
    private val learningDao: LearningDao,
    private val srsScheduler: SrsScheduler,
    private val academy: AcademyProgressUseCase,
    private val scholarDao: ScholarDao,
    private val growthEngine: GrowthEngine,
    private val leafEconomy: LeafEconomyUseCase,
    /** 数值配置按调用取（P2-6 运行时可重载）；默认内置值，便于单测直接构造。 */
    private val configProvider: () -> BalanceConfig = { BalanceConfig.Default }
) {
    data class Params(
        val state: BattleState,
        val grades: Map<String, Int>,          // cardId -> grade(0..5)
        val now: Long = System.currentTimeMillis()
    )

    suspend operator fun invoke(params: Params): SettleOutcome {
        val s = params.state
        val result = requireNotNull(s.result) { "战斗尚未结算（无 BattleResult）" }
        val battleId = "battle-${params.now}-${UUID.randomUUID().toString().take(8)}"

        // ① 战斗记录 + 逐题明细 + 编队快照
        val log = BattleLogEntity(
            id = battleId, startedAt = params.now - 60_000L, endedAt = params.now,
            cardCount = s.total, correctCount = s.correctCount,
            maxCombo = s.maxCombo, expGained = result.exp,
            result = if (result.win) 1 else 0
        )
        val answers = s.logs.mapIndexed { i, entry ->
            BattleAnswerEntity(
                id = 0, battleId = battleId, cardId = entry.cardId,
                correct = entry.correct, costMs = entry.costMs,
                grade = params.grades[entry.cardId] ?: if (entry.correct) 3 else 1,
                answeredAt = params.now + i
            )
        }
        val team = s.team.mapIndexed { i, st ->
            TeamMemberEntity(
                battleId = battleId, scholarId = st.scholarId,
                position = st.position.ordinal, index = i
            )
        }
        gameDao.saveBattle(log, answers, team)

        // ② SRS 更新（每题按 grade 重排）
        s.logs.forEach { entry ->
            val grade = params.grades[entry.cardId] ?: if (entry.correct) 3 else 1
            val current = learningDao.srs(entry.cardId)
                ?: SrsStateEntity(entry.cardId, 2.5f, 0, 0, 0L, 0)
            val domainState = com.moyun.academy.core.model.SrsState(
                cardId = current.cardId, repetitions = current.repetitions,
                intervalDays = current.intervalDays, easeFactor = current.ease,
                lapses = current.lapses, dueAt = current.dueDate
            )
            val updated = srsScheduler.schedule(domainState, grade, params.now)
            learningDao.upsertSrs(
                current.copy(
                    repetitions = updated.repetitions, intervalDays = updated.intervalDays,
                    ease = updated.easeFactor, lapses = updated.lapses, dueDate = updated.dueAt
                )
            )
        }

        // ③ KP mastery 更新（P26：按题型权重 + 高等级加成，不再固定 +0.05）
        //    答错不直接降级（第 5 节「遗忘不直接降级」）；上限 1.0
        //    P24：顺手统计「首次达 80%」的知识点——金叶子的第三个产出点（设计方案 11A.4）。
        var milestones = 0
        val correctKpIds = s.logs.filter { it.correct }.map { it.cardId }.distinct()
        correctKpIds.forEach { cardId ->
            val card = learningDao.card(cardId) ?: return@forEach
            val kp = learningDao.kp(card.kpId) ?: return@forEach
            val cardType = CardType.entries.getOrNull(card.type) ?: CardType.SINGLE_CHOICE
            val gain = MasteryRules.gainByDifficulty(cardType, card.difficulty, kp.currentLevel)
            val after = (kp.mastery + gain).coerceAtMost(1f)
            learningDao.updateKpProgress(kp.kpId, after, kp.currentLevel)
            if (LeafEconomy.reachedMilestone(after, kp.leafMilestoneAwarded)) {
                // 先标记再计数：同一 KP 挂了多张卡时，第二次读到的标记已是 true，不会重复计。
                learningDao.markLeafMilestone(kp.kpId)
                milestones++
            }
        }

        // ④ P18 回炉补漏：答错 → 前置 KP 掌握度低 → 前置卡提前加入复习
        val remediated = remediate(s, params.now)

        // ⑤ P21 书院入账：经验/金币真实落库（结算页从 P1 起就在显示它们，但此前从未写库）。
        // 入账失败不阻断结算——SRS 与战绩已经落好了，玩家不该因为一个附属奖励丢掉整场结果。
        val award = runCatching { academy.award(result.exp, result.gold, params.now) }.getOrNull()

        // ⑥ P23 名士经验：设计方案 9.1「战斗获得经验，达阈值自动升级」。
        // 与书院入账同理，失败不阻断结算（SRS/战绩已落好）。
        val scholarGains = runCatching { awardScholarExp(s, configProvider()) }.getOrDefault(emptyList())

        // ⑦ P24 金叶子：结算奖励 + 掌握度里程碑。失败不阻断结算（同理）。
        //    战斗奖励判定见 LeafEconomy.battleReward：胜利或答对 ≥3 题，
        //    只认胜利会变成「新手数学上不可能拿到」的死产出（见该字段注释）。
        val battleLeaf = runCatching { leafEconomy.awardBattle(result.win, s.correctCount) }.getOrDefault(0)
        val milestoneLeaf = runCatching { leafEconomy.awardMilestones(milestones) }.getOrDefault(0)

        // ⑦-b P31 养成道具：战斗结算掉经验书（设计 9.2），与金叶子同门槛（胜利或答对 ≥3 题）。
        val itemDrops = runCatching {
            ItemEconomy.battleDrop(result.win, s.correctCount).also { gameDao.grantItems(it) }
        }.getOrDefault(emptyMap())

        // ⑧ P25 好感：答对「该名士主领域」的题 → 好感 +2（单场每名士 ≤10）。
        //    此前好感只能靠名士详情页的「好感 +10」按钮刷，违反「奖励必须经过答题」的底线。
        val affinity = runCatching { awardAffinity(s) }.getOrDefault(emptyList())

        return SettleOutcome(
            battleId = battleId,
            remediated = remediated,
            academy = award,
            scholars = scholarGains,
            leafGained = battleLeaf + milestoneLeaf,
            leafMilestones = milestones,
            itemsGained = itemDrops,
            affinity = affinity
        )
    }

    /**
     * 好感入账（P25）：按卡的领域与名士主领域匹配。
     *
     * 只统计**答对**的题；练习模式不走本用例，因此自测刷不出好感。
     * 单场每名士上限见 [AffinityRules.PER_BATTLE_CAP]，避免超长战斗一次刷穿传记门槛。
     */
    private suspend fun awardAffinity(s: BattleState): List<AffinityGain> {
        if (s.logs.isEmpty()) return emptyList()
        // 出战名士 → 主领域代码（D3 等）
        val deployed = s.team.mapNotNull { st ->
            scholarDao.scholar(st.scholarId)?.let { st.scholarId to it.mainDomain.take(2) }
        }.toMap()
        if (deployed.isEmpty()) return emptyList()

        // 逐题取卡所属领域；卡或 KP 缺失时安全跳过（好感是附属奖励，不该阻断结算）
        val answers = s.logs.map { entry ->
            val kpId = learningDao.card(entry.cardId)?.kpId
            val domain = kpId?.let { learningDao.kp(it)?.domainPath?.take(2) }.orEmpty()
            domain to entry.correct
        }
        val gains = AffinityRules.gains(deployed, answers)
        if (gains.isEmpty()) return emptyList()

        val names = s.team.associate { it.scholarId to it.name }
        return gains.mapNotNull { (id, amount) ->
            val p = scholarDao.progress(id) ?: return@mapNotNull null
            val growth = ScholarGrowth(
                scholarId = p.scholarId, owned = p.owned, level = p.level, rank = p.rank,
                breakthrough = p.breakthrough, skillLevel = p.skillLevel,
                affinity = p.affinity, fragments = p.fragments,
                starLevel = p.starLevel, exp = p.exp, equippedCount = p.equippedCount
            )
            // 走上限钳制与「跨过传记门槛」的事件判定，保持与养成引擎同一套口径
            val after = growthEngine.addAffinity(growth, amount).growth.affinity
            if (after == p.affinity) return@mapNotNull null
            scholarDao.upsertProgressOne(p.copy(affinity = after))
            AffinityGain(scholarId = id, name = names[id] ?: id, amount = after - p.affinity)
        }
    }

    /**
     * 给每位出战名士发本场经验并自动升级。
     *
     * 口径：每位出战名士都吃满「答对数 × scholarExpPerCorrect + 最高连击 × scholarExpPerCombo」，
     * 不按人头摊薄——否则带 6 人反而练不动，与「多带人 = 多参与」的直觉相反。
     * 经验为 0（全错且无连击）时不写库，避免无意义的 IO。
     */
    private suspend fun awardScholarExp(s: BattleState, config: BalanceConfig): List<ScholarExpGain> {
        val per = s.correctCount * config.scholarExpPerCorrect + s.maxCombo * config.scholarExpPerCombo
        if (per <= 0) return emptyList()
        val names = s.team.associate { it.scholarId to it.name }
        return s.team.map { it.scholarId }.distinct().mapNotNull { id ->
            val p = scholarDao.progress(id) ?: return@mapNotNull null
            val growth = ScholarGrowth(
                scholarId = p.scholarId, owned = p.owned, level = p.level, rank = p.rank,
                breakthrough = p.breakthrough, skillLevel = p.skillLevel,
                affinity = p.affinity, fragments = p.fragments,
                starLevel = p.starLevel, exp = p.exp, equippedCount = p.equippedCount
            )
            // addExp 内部按当前阶的等级上限封顶，不会越阶；经验不注入 mastery，学习底线不变。
            val after = growthEngine.addExp(growth, per)
            scholarDao.upsertProgressOne(
                p.copy(level = after.growth.level, exp = after.growth.exp)
            )
            ScholarExpGain(
                scholarId = id, name = names[id] ?: id, expGained = per,
                levelBefore = growth.level, levelAfter = after.growth.level, rank = p.rank
            )
        }
    }

    /**
     * 回炉选卡与排期提前。任何一步数据缺失都安全跳过（回炉是补漏，不该阻断结算）。
     */
    private suspend fun remediate(s: BattleState, now: Long): RemediationResult {
        val wrongEntries = s.logs.filter { !it.correct }
        if (wrongEntries.isEmpty()) return RemediationResult()

        val wrongCards = wrongEntries.mapNotNull { e ->
            learningDao.card(e.cardId)?.let { RemediationWrong(e.cardId, it.kpId) }
        }
        if (wrongCards.isEmpty()) return RemediationResult()

        // 薄弱前置 KP：答错卡的 KP 的前置，且掌握度 < 阈值
        val prereqsOf = HashMap<String, List<String>>()
        val masteryOf = HashMap<String, Float>()
        val kpTitles = HashMap<String, String>()
        wrongCards.forEach { w ->
            if (w.kpId !in prereqsOf) prereqsOf[w.kpId] = learningDao.prereqsOf(w.kpId)
        }
        prereqsOf.values.flatten().distinct().forEach { pre ->
            val kp = learningDao.kp(pre) ?: return@forEach
            masteryOf[pre] = kp.mastery
            kpTitles[pre] = kp.title
        }

        // 候选卡：各前置 KP 的卡 + 当前 dueAt
        val candidates = masteryOf.keys.flatMap { pre ->
            learningDao.cardsByKp(pre).mapNotNull { c ->
                learningDao.srs(c.cardId)?.let {
                    RemediationCandidate(cardId = c.cardId, kpId = pre, dueAt = it.dueDate)
                }
            }
        }
        if (candidates.isEmpty()) return RemediationResult()

        val plan = RemediationEngine.evaluate(
            wrongCards = wrongCards,
            prereqsOf = prereqsOf,
            masteryOf = masteryOf,
            kpTitles = kpTitles,
            candidates = candidates,
            answeredCardIds = s.logs.map { it.cardId }.toSet(),  // 本场作答过的卡刚被重排，不回炉
            now = now
        )

        // 只把选中卡的 dueAt 提前到现在；repetitions/intervalDays/ease/lapses 原样保留
        plan.groups.flatMap { it.cardIds }.forEach { cardId ->
            val cur = learningDao.srs(cardId) ?: return@forEach
            learningDao.upsertSrs(cur.copy(dueDate = minOf(cur.dueDate, now)))
        }
        return plan
    }
}
