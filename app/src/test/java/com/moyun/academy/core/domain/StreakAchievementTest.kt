package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * P16：连续复习成就（ach_streak_7）判定。
 * 关键语义：里程碑用「曾达成」（longestStreak）而非当前连续——断签后进度不回退。
 */
class StreakAchievementTest {

    private val streakDef = AchievementCatalog.permanent().single { it.id == "ach_streak_7" }

    @Test
    fun `catalog contains streak-seven achievement`() {
        assertThat(streakDef.title).isNotEmpty()
        assertThat(streakDef.description).contains("7")
        assertThat(streakDef.target).isEqualTo(7)
        assertThat(streakDef.rewardToken).isGreaterThan(0)
        assertThat(streakDef.weekly).isFalse()
    }

    @Test
    fun `six days does not unlock`() {
        val r = AchievementEngine.evaluate(
            listOf(streakDef), AchievementSnapshot(longestStreak = 6), emptyList(), now = 1_000L
        )
        assertThat(r.items.single().progress).isEqualTo(6)
        assertThat(r.items.single().unlocked).isFalse()
        assertThat(r.newlyUnlocked).isEmpty()
    }

    @Test
    fun `seven days unlocks once and grants reward marker`() {
        val r = AchievementEngine.evaluate(
            listOf(streakDef), AchievementSnapshot(longestStreak = 7), emptyList(), now = 2_000L
        )
        assertThat(r.items.single().unlocked).isTrue()
        assertThat(r.items.single().unlockedAt).isEqualTo(2_000L)
        assertThat(r.newlyUnlocked.map { it.id }).containsExactly("ach_streak_7")
    }

    @Test
    fun `over target is capped at seven`() {
        val r = AchievementEngine.evaluate(
            listOf(streakDef), AchievementSnapshot(longestStreak = 60), emptyList(), now = 1L
        )
        assertThat(r.items.single().progress).isEqualTo(7)
    }

    @Test
    fun `once unlocked stays unlocked even if metric regresses`() {
        val first = AchievementEngine.evaluate(
            listOf(streakDef), AchievementSnapshot(longestStreak = 7), emptyList(), now = 1_000L
        )
        // 模拟异常回退的 metric：引擎的 wasUnlocked 保护应让成就不倒退
        val second = AchievementEngine.evaluate(
            listOf(streakDef), AchievementSnapshot(longestStreak = 2), first.items, now = 9_000L
        )
        assertThat(second.items.single().unlocked).isTrue()
        assertThat(second.items.single().unlockedAt).isEqualTo(1_000L)
        assertThat(second.newlyUnlocked).isEmpty()
    }

    @Test
    fun `current streak zero but historic seven still unlocks`() {
        // 今天断签（currentStreak=0）但曾连续 7 天（longestStreak=7）→ 里程碑达成
        val r = AchievementEngine.evaluate(
            listOf(streakDef),
            AchievementSnapshot(longestStreak = 7), // 快照只喂 longest，验证指标来源正确
            emptyList(),
            now = 3_000L
        )
        assertThat(r.newlyUnlocked.map { it.id }).containsExactly("ach_streak_7")
    }

    @Test
    fun `legacy snapshot without streak stays at zero`() {
        val r = AchievementEngine.evaluate(
            listOf(streakDef), AchievementSnapshot(), emptyList(), now = 1L
        )
        assertThat(r.items.single().progress).isEqualTo(0)
        assertThat(r.items.single().unlocked).isFalse()
    }

    @Test
    fun `weekly keys do not duplicate or alter streak achievement`() {
        val a = AchievementCatalog.all("2026W47").filter { it.id == "ach_streak_7" }
        val b = AchievementCatalog.all("2026W48").filter { it.id == "ach_streak_7" }
        assertThat(a).hasSize(1)
        assertThat(b).hasSize(1)
        assertThat(a.single().target).isEqualTo(b.single().target)
    }

    @Test
    fun `permanent count grew to thirteen`() {
        // P16 时为 9；P30 增 4 条（设计 11 节：登峰造极/专精一域 + 图鉴收集两条）→ 13。
        // 此计数是「成就膨胀」看门狗：新增成就必须有对应阶段的验收记录才允许改这里。
        assertThat(AchievementCatalog.permanent()).hasSize(13)
    }
}
