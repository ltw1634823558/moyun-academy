package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import org.junit.Test

/**
 * BattleEngine 单元测试：覆盖设计方案第 23 节 TC-P0-01~05 与第 17.2 节单测重点。
 * 全部为纯 JVM 测试，无 Android 依赖。
 */
class BattleEngineTest {

    private val engine = BattleEngine(BalanceConfig.Default)

    private fun card(id: String, mastery: Float, difficulty: Int = 1) = Card(
        cardId = id, kpId = "D3.1.$id", domain = Domain.D3, type = CardType.SINGLE_CHOICE,
        question = "题:$id", options = listOf("A", "B"), correctOptionIndexes = listOf(0),
        explanation = "", difficulty = difficulty, mastery = mastery
    )

    private fun scholar(id: String, rarity: Rarity, skill: SkillType = SkillType.SINGLE_TARGET) = Scholar(
        id = id, name = id, title = "学科", domain = Domain.D3, rarity = rarity,
        skillName = "技", skillType = skill,
        baseHp = 100, baseAtk = 50, baseDef = 10, crit = 0f, speed = 100
    )

    private fun setup(cards: List<Card>, vararg scholars: Scholar): BattleState {
        val map = scholars.associateBy { it.id }
        val slots = scholars.map { TeamSlot(it.id, Position.FRONT) }
        return engine.createInitialState(cards, slots, map)
    }

    /**
     * P23：养成档位真正参与属性（设计方案 9.1「升阶/突破只加属性」）。
     * 同时钉住「默认档位不改变任何数值」——旧存档/新号的手感不能被这次改动带偏。
     */
    @Test
    fun `P23 养成档位抬高攻防血且默认档位不变`() {
        val card = card("c1", 0.9f)
        val plain = setup(listOf(card), scholar("s1", Rarity.R))
        val grown = setup(
            listOf(card),
            scholar("s1", Rarity.R).copy(level = 20, rank = 1, breakthrough = 2)
        )
        val p = plain.team.first()
        val g = grown.team.first()
        assertThat(g.atk).isGreaterThan(p.atk)
        assertThat(g.def).isGreaterThan(p.def)
        assertThat(g.maxHp).isGreaterThan(p.maxHp)
        // 默认档位（Lv.1/0 阶/0 突破）与改造前完全一致
        assertThat(p.atk).isEqualTo(BalanceConfig.Default.atkByRarity[Rarity.R])
        assertThat(p.maxHp).isEqualTo(BalanceConfig.Default.hpByRarity[Rarity.R])
    }

    // TC-P0-01：连续 5 次答对 → combo=5、敌人掉血、BATTLE_WIN
    // 用 R 名士（ATK55）+ 慢答（消除速度暴击）+ mastery0.9，5 题伤害累计约 341 > 敌人 300 血，
    // 恰好第 5 题获胜，从而验证连击递增到 5。
    @Test
    fun `TC-P0-01 连续答对连击递增并胜利`() {
        val cards = (1..5).map { card("c$it", 0.9f) }
        var s = setup(cards, scholar("s1", Rarity.R))
        val hpBefore = s.enemyHp
        cards.forEach { c ->
            s = engine.reduce(s, BattleEvent.Answer(c.cardId, "s1", true, 10_000L))
        }
        assertThat(s.maxCombo).isEqualTo(5)
        assertThat(s.enemyHp).isLessThan(hpBefore)
        assertThat(s.phase).isEqualTo(BattlePhase.BATTLE_WIN)
        assertThat(s.result?.win).isTrue()
    }

    // TC-P0-02：答对后答错 → combo 归零，前排名士掉血
    @Test
    fun `TC-P0-02 答错清零连击且前排名士受击`() {
        val cards = listOf(card("c1", 0.8f), card("c2", 0.8f))
        var s = setup(cards, scholar("s1", Rarity.R))
        s = engine.reduce(s, BattleEvent.Answer("c1", "s1", true, 1_000L))
        assertThat(s.combo).isEqualTo(1)
        val scholarHpBefore = s.team.first().hp

        s = engine.reduce(s, BattleEvent.Answer("c2", "s1", false, 1_000L))
        assertThat(s.combo).isEqualTo(0)
        assertThat(s.team.first().hp).isLessThan(scholarHpBefore)
    }

    // TC-P0-03：名士血量打到 0 → BATTLE_LOSE
    @Test
    fun `TC-P0-03 名士血量归零判负`() {
        val cards = (1..10).map { card("c$it", 0f) } // 低 mastery：名士易被磨死
        var s = setup(cards, scholar("s1", Rarity.R))
        for (i in cards.indices) {
            s = engine.reduce(s, BattleEvent.Answer(cards[i].cardId, "s1", false, 1_000L))
            if (s.phase == BattlePhase.BATTLE_LOSE) break
        }
        assertThat(s.phase).isEqualTo(BattlePhase.BATTLE_LOSE)
        assertThat(s.team.first().hp).isEqualTo(0)
    }

    // TC-P0-04：超时事件按答错处理
    @Test
    fun `TC-P0-04 超时按答错处理`() {
        val cards = listOf(card("c1", 0.5f), card("c2", 0.5f))
        var s = setup(cards, scholar("s1", Rarity.R))
        s = engine.reduce(s, BattleEvent.Answer("c1", "s1", true, 2_000L))
        assertThat(s.combo).isEqualTo(1)
        val hp = s.team.first().hp

        s = engine.reduce(s, BattleEvent.Timeout)
        assertThat(s.combo).isEqualTo(0)
        assertThat(s.team.first().hp).isLessThan(hp)
    }

    // TC-P0-05：UR 低 mastery vs R 高 mastery 打同一卡 → 后者伤害更高（8.1 学习底线）
    @Test
    fun `TC-P0-05 R高掌握度伤害高于UR低掌握度`() {
        fun damageOf(rarity: Rarity, mastery: Float): Int {
            val c1 = card("c1", mastery)
            val c2 = card("c2", mastery)
            var s = setup(listOf(c1, c2), scholar("x", rarity))
            s = engine.reduce(s, BattleEvent.Answer("c1", "x", true, 10_000L)) // 慢答消除速度暴击
            return s.enemyMaxHp - s.enemyHp
        }
        val urLow = damageOf(Rarity.UR, 0.1f)
        val rHigh = damageOf(Rarity.R, 0.9f)
        assertThat(rHigh).isGreaterThan(urLow)
    }

    // 怒气：答对积攒，满 100 可放绝技且不超过 150（先手+连击，用 8 题保证足够攒满而不提前胜利）
    @Test
    fun `怒气积攒与上限以及绝技释放`() {
        val cards = (1..8).map { card("c$it", 0.2f) } // 低 mastery 避免提前胜利
        var s = setup(cards, scholar("s1", Rarity.SSR, SkillType.SINGLE_TARGET))
        cards.take(4).forEach { c ->
            s = engine.reduce(s, BattleEvent.Answer(c.cardId, "s1", true, 10_000L))
        }
        // 25 + 30 + 30 + 30 = 115（首题25，之后每题25+连击5）
        assertThat(s.team.first().rage).isAtLeast(100)
        assertThat(s.team.first().rage).isAtMost(150)
        val before = s.team.first().rage
        val enemyBefore = s.enemyHp
        s = engine.reduce(s, BattleEvent.UseUltimate("s1"))
        assertThat(s.team.first().rage).isEqualTo(before - 100)
        assertThat(s.enemyHp).isLessThan(enemyBefore)
    }

    /**
     * P34（设计 9.1「突破提升技能等级与属性」）：技能等级只放大「答对攒怒气换来的」绝技，
     * 普通答对伤害不受影响；mastery 系数仍是唯一学习战力入口（8.1 底线）。
     */
    @Test
    fun `技能等级放大绝技但不碰普通答题伤害`() {
        val cards = (1..8).map { card("c$it", 0.2f) }
        fun withRage(skillLevel: Int): BattleState {
            var s = setup(cards, scholar("s1", Rarity.R).copy(skillLevel = skillLevel))
            cards.take(4).forEach { c ->
                s = engine.reduce(s, BattleEvent.Answer(c.cardId, "s1", true, 10_000L))
            }
            return s
        }
        val low = withRage(1)
        val high = withRage(7)
        assertThat(low.team.first().rage).isAtLeast(100)
        // 4 次普通答对：两档技能等级的敌人血量完全一致
        assertThat(high.enemyHp).isEqualTo(low.enemyHp)
        val afterLow = engine.reduce(low, BattleEvent.UseUltimate("s1"))
        val afterHigh = engine.reduce(high, BattleEvent.UseUltimate("s1"))
        assertThat(afterHigh.enemyHp).isLessThan(afterLow.enemyHp)
        assertThat(afterLow.team.first().rage).isEqualTo(afterHigh.team.first().rage)
    }

    @Test
    fun `技能等级同样放大治疗型绝技`() {
        val cards = (1..8).map { card("c$it", 0.2f) }
        fun hurtThenHeal(skillLevel: Int): BattleState {
            var s = setup(cards, scholar("s1", Rarity.R, SkillType.HEAL).copy(skillLevel = skillLevel))
            cards.take(4).forEach { c ->
                s = engine.reduce(s, BattleEvent.Answer(c.cardId, "s1", true, 10_000L))
            }
            // 抬高血上限，避免两档治疗都被 maxHp 钳成同一个数而测不出差异
            val wounded = s.copy(
                team = s.team.map { it.copy(hp = 100, maxHp = 1000) },
                enemyHp = 10_000
            )
            return engine.reduce(wounded, BattleEvent.UseUltimate("s1"))
        }
        val low = hurtThenHeal(1)
        val high = hurtThenHeal(7)
        assertThat(high.team.first().hp).isGreaterThan(low.team.first().hp)
    }

    // 怒气上限：连续答对超过 150 不溢出
    @Test
    fun `怒气不超过150上限`() {
        val cards = (1..12).map { card("c$it", 0f) } // 极低 mastery，慢慢攒怒气
        var s = setup(cards, scholar("s1", Rarity.R))
        cards.forEach { c ->
            if (s.phase == BattlePhase.BATTLE_WIN || s.phase == BattlePhase.BATTLE_LOSE) return@forEach
            s = engine.reduce(s, BattleEvent.Answer(c.cardId, "s1", true, 10_000L))
        }
        assertThat(s.team.first().rage).isAtMost(150)
    }

    // 血量不为负
    @Test
    fun `敌人与名士血量均不为负`() {
        val cards = listOf(card("c1", 1f), card("c2", 1f))
        var s = setup(cards, scholar("s1", Rarity.R))
        s = engine.reduce(s, BattleEvent.Answer("c1", "s1", true, 1L))
        assertThat(s.enemyHp).isAtLeast(0)
        s = engine.reduce(s, BattleEvent.Timeout)
        assertThat(s.team.first().hp).isAtLeast(0)
    }

    // 终态幂等 + 错配事件被忽略（事件顺序无关性）
    @Test
    fun `终态幂等且非法事件被忽略`() {
        val cards = listOf(card("c1", 1f))
        var s = setup(cards, scholar("s1", Rarity.UR))
        s = engine.reduce(s, BattleEvent.Answer("c1", "s1", true, 1_000L))
        assertThat(s.phase).isEqualTo(BattlePhase.BATTLE_WIN)
        val snapshot = s
        val after = engine.reduce(s, BattleEvent.Answer("c1", "s1", true, 1_000L))
        assertThat(after).isEqualTo(snapshot)

        val s2 = setup(cards, scholar("s1", Rarity.R))
        val ignored = engine.reduce(s2, BattleEvent.Answer("WRONG_ID", "s1", true, 1_000L))
        assertThat(ignored).isEqualTo(s2)
    }

    // 结算数值：EXP = 正确数×10 + 连击奖励，GOLD = ceil(EXP/2)
    // mastery0.3 使第 1 题不致死，第 2 题才获胜，确保 correct=2、maxCombo=2。
    @Test
    fun `结算经验金币公式正确`() {
        val cards = listOf(card("c1", 0.3f), card("c2", 0.3f))
        var s = setup(cards, scholar("s1", Rarity.UR))
        cards.forEach { s = engine.reduce(s, BattleEvent.Answer(it.cardId, "s1", true, 10_000L)) }
        assertThat(s.phase).isEqualTo(BattlePhase.BATTLE_WIN)
        val expectedExp = 2 * 10 + 2 * 2
        assertThat(s.result?.exp).isEqualTo(expectedExp)
        assertThat(s.result?.gold).isEqualTo(kotlin.math.ceil(expectedExp / 2f).toInt())
    }
}
