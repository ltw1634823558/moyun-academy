package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Challenge
import com.moyun.academy.core.model.Domain
import org.junit.Test

/**
 * P30 挑战引擎（纯函数层）：周主题选取 / 主题周挑战与月挑战定义 / 进度指标 / 行更新。
 */
class ChallengeEngineTest {

    // ---------- 周主题选取（定向补齐薄弱领域） ----------

    @Test
    fun `周主题取平均掌握度最低的领域`() {
        // 生产口径：八领域都有内容，服务层传全量平均掌握度；这里 D2 明显最弱
        val theme = ChallengeThemeEngine.pickTheme(
            "2026W47",
            Domain.entries.associateWith { if (it == Domain.D2) 0.1f else 0.4f }
        )
        assertThat(theme).isEqualTo(Domain.D2)
    }

    @Test
    fun `缺项领域视为零掌握度优先于有掌握度的领域`() {
        // D2/D4–D8 缺项按 0 算，主题一定落在缺项集里（补白），不会选 D1/D3
        val theme = ChallengeThemeEngine.pickTheme(
            "2026W47",
            mapOf(Domain.D1 to 0.5f, Domain.D3 to 0.4f)
        )
        assertThat(theme).isAnyOf(Domain.D2, Domain.D4, Domain.D5, Domain.D6, Domain.D7, Domain.D8)
    }

    @Test
    fun `并列时按周键确定性破平同输入必同输出`() {
        // D1/D2/D3 并列最低，其余更高——破平只可能落在这三者
        val mastery = Domain.entries.associateWith {
            if (it in setOf(Domain.D1, Domain.D2, Domain.D3)) 0.2f else 0.6f
        }
        val a = ChallengeThemeEngine.pickTheme("2026W47", mastery)
        val b = ChallengeThemeEngine.pickTheme("2026W47", mastery)
        assertThat(a).isEqualTo(b)
        assertThat(setOf(Domain.D1, Domain.D2, Domain.D3)).contains(a)
        // 周键不同允许换主题，但仍必须落在并列集合内
        val c = ChallengeThemeEngine.pickTheme("2026W48", mastery)
        assertThat(setOf(Domain.D1, Domain.D2, Domain.D3)).contains(c)
    }

    @Test
    fun `空掌握度表也能确定选一个领域`() {
        val theme = ChallengeThemeEngine.pickTheme("2026W47", emptyMap())
        assertThat(Domain.entries).contains(theme)
    }

    // ---------- 定义目录 ----------

    @Test
    fun `主题周挑战两条目标与奖励符合设计`() {
        val defs = ChallengeCatalog.themedWeekly("2026W47", Domain.D2)
        assertThat(defs).hasSize(2)
        assertThat(defs[0].id).isEqualTo("wch_2026W47_D2_correct")
        assertThat(defs[0].title).contains("程序设计")
        assertThat(defs[0].target).isEqualTo(30)
        assertThat(defs[1].id).isEqualTo("wch_2026W47_D2_battles")
        assertThat(defs[1].target).isEqualTo(2)
        defs.forEach {
            assertThat(it.periodKey).isEqualTo("2026W47")
            assertThat(it.periodType).isEqualTo(Challenge.TYPE_WEEK)
            assertThat(it.themeDomain).isEqualTo("D2")
            assertThat(it.rewardToken).isGreaterThan(0)
        }
    }

    @Test
    fun `月挑战两条覆盖总量与广度`() {
        val defs = ChallengeCatalog.monthly("2026-11")
        assertThat(defs).hasSize(2)
        assertThat(defs[0].id).isEqualTo("mch_2026-11_correct")
        assertThat(defs[0].target).isEqualTo(300)
        assertThat(defs[1].id).isEqualTo("mch_2026-11_breadth")
        assertThat(defs[1].target).isEqualTo(4)
        defs.forEach {
            assertThat(it.periodType).isEqualTo(Challenge.TYPE_MONTH)
            assertThat(it.themeDomain).isNull()
        }
    }

    // ---------- 进度指标 ----------

    private val cardDomain = mapOf(
        "c_d2_a" to "D2", "c_d2_b" to "D2", "c_d3_a" to "D3"
    )

    @Test
    fun `主题答对只统计主题领域的正确作答`() {
        val answers = listOf(
            ChallengeMetrics.Answer("b1", "c_d2_a", true),
            ChallengeMetrics.Answer("b1", "c_d2_b", false), // 错答不计
            ChallengeMetrics.Answer("b1", "c_d3_a", true)   // 他域不计
        )
        assertThat(ChallengeMetrics.themeCorrect(answers, cardDomain, "D2")).isEqualTo(1)
    }

    @Test
    fun `主题战斗按半数归属判定`() {
        val answers = listOf(
            // b1：1/2 主题卡 → 算
            ChallengeMetrics.Answer("b1", "c_d2_a", true),
            ChallengeMetrics.Answer("b1", "c_d3_a", true),
            // b2：0/2 主题卡 → 不算
            ChallengeMetrics.Answer("b2", "c_d3_a", true),
            ChallengeMetrics.Answer("b2", "c_d3_a", false)
        )
        assertThat(ChallengeMetrics.themeBattles(answers, cardDomain, "D2")).isEqualTo(1)
    }

    @Test
    fun `月度博闻按领域阈值计数`() {
        val answers = mutableListOf<ChallengeMetrics.Answer>()
        repeat(15) { answers += ChallengeMetrics.Answer("b", "c_d2_a", true) }   // D2 达标
        repeat(14) { answers += ChallengeMetrics.Answer("b", "c_d3_a", true) }   // D3 差 1
        answers += ChallengeMetrics.Answer("b", "c_d2_b", false)                 // 错答不计
        assertThat(ChallengeMetrics.monthCorrect(answers)).isEqualTo(29)
        assertThat(ChallengeMetrics.monthDomains(answers, cardDomain)).isEqualTo(1)
    }

    // ---------- 行更新 ----------

    @Test
    fun `进度封顶且已领取状态幂等继承`() {
        val defs = ChallengeCatalog.themedWeekly("2026W47", Domain.D2)
        val existing = listOf(
            Challenge(
                id = defs[0].id, periodKey = "2026W47", periodType = Challenge.TYPE_WEEK,
                title = defs[0].title, description = defs[0].description, themeDomain = "D2",
                target = 30, progress = 30, rewardToken = 60, claimed = true, createdAt = 111L
            )
        )
        val rows = ChallengeEngine.evaluate(
            defs,
            mapOf(defs[0].id to 999, defs[1].id to 1),
            existing,
            now = 222L
        )
        // 超量进度被封顶
        assertThat(rows[0].progress).isEqualTo(30)
        // claimed / createdAt 从旧行继承，不重复发奖
        assertThat(rows[0].claimed).isTrue()
        assertThat(rows[0].createdAt).isEqualTo(111L)
        // 新行 createdAt = now
        assertThat(rows[1].progress).isEqualTo(1)
        assertThat(rows[1].claimed).isFalse()
        assertThat(rows[1].createdAt).isEqualTo(222L)
    }

    @Test
    fun `缺少指标时进度为零`() {
        val defs = ChallengeCatalog.monthly("2026-11")
        val rows = ChallengeEngine.evaluate(defs, emptyMap(), emptyList(), now = 1L)
        rows.forEach {
            assertThat(it.progress).isEqualTo(0)
            assertThat(it.claimable).isFalse()
        }
    }

    @Test
    fun `达标后可领取领取后不可再领`() {
        val row = Challenge(
            id = "x", periodKey = "2026-11", periodType = Challenge.TYPE_MONTH,
            title = "t", description = "d", target = 4, progress = 4, rewardToken = 120
        )
        assertThat(row.claimable).isTrue()
        assertThat(row.copy(claimed = true).claimable).isFalse()
        assertThat(row.copy(progress = 3).claimable).isFalse()
    }
}
