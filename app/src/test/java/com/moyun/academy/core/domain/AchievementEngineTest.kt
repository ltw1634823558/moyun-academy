package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * P2-5 成就与周挑战：判定、进度封顶、幂等（不重复发奖）、周键隔离。
 */
class AchievementEngineTest {

    private fun def(
        id: String,
        target: Int,
        reward: Int = 10,
        metric: (AchievementSnapshot) -> Int
    ) = AchievementDef(
        id = id, title = "标题-$id", description = "描述-$id",
        target = target, rewardToken = reward, metric = metric
    )

    @Test
    fun `未达标不解锁且进度如实记录`() {
        val defs = listOf(def("a", 50) { it.totalCorrect })
        val result = AchievementEngine.evaluate(
            defs, AchievementSnapshot(totalCorrect = 49), emptyList(), now = 1_000L
        )
        val item = result.items.single()
        assertThat(item.progress).isEqualTo(49)
        assertThat(item.unlocked).isFalse()
        assertThat(item.unlockedAt).isEqualTo(0L)
        assertThat(result.newlyUnlocked).isEmpty()
    }

    @Test
    fun `达标即解锁并记录解锁时间`() {
        val defs = listOf(def("a", 5) { it.bestCombo })
        val result = AchievementEngine.evaluate(
            defs, AchievementSnapshot(bestCombo = 7), emptyList(), now = 2_000L
        )
        val item = result.items.single()
        assertThat(item.unlocked).isTrue()
        assertThat(item.unlockedAt).isEqualTo(2_000L)
        assertThat(result.newlyUnlocked.map { it.id }).containsExactly("a")
    }

    @Test
    fun `进度不超过目标值`() {
        val defs = listOf(def("a", 10) { it.totalCorrect })
        val result = AchievementEngine.evaluate(
            defs, AchievementSnapshot(totalCorrect = 999), emptyList(), now = 1L
        )
        assertThat(result.items.single().progress).isEqualTo(10)
    }

    @Test
    fun `重复判定不重复发奖且保留首次解锁时间`() {
        val defs = listOf(def("a", 1) { it.wins })
        val snapshot = AchievementSnapshot(wins = 1)

        val first = AchievementEngine.evaluate(defs, snapshot, emptyList(), now = 1_000L)
        assertThat(first.newlyUnlocked).hasSize(1)

        val second = AchievementEngine.evaluate(defs, snapshot, first.items, now = 5_000L)
        assertThat(second.newlyUnlocked).isEmpty()
        // 解锁时间沿用首次，避免重复计时导致「看起来又达成一次」
        assertThat(second.items.single().unlockedAt).isEqualTo(1_000L)
    }

    @Test
    fun `周挑战按周键生成且不与长期成就冲突`() {
        val w47 = AchievementCatalog.all("2026W47")
        val w48 = AchievementCatalog.all("2026W48")

        assertThat(w47.map { it.id }).contains("week_2026W47_correct")
        assertThat(w48.map { it.id }).doesNotContain("week_2026W47_correct")

        val permanent47 = w47.filter { !it.weekly }.map { it.id }
        val permanent48 = w48.filter { !it.weekly }.map { it.id }
        assertThat(permanent47).isEqualTo(permanent48)
        assertThat(permanent47).hasSize(13) // P16：+1（七日不辍）；P30：+4（L4/单域百点/集录×2）
    }

    @Test
    fun `P30 新成长就按快照如实计进度`() {
        // 设计 11 节：「首次点亮某领域 L4」「单领域 100 KP」+ 图鉴收集两条
        val snapshot = AchievementSnapshot(
            maxKpLevel = 4, maxDomainLit = 100, cardsCollected = 250
        )
        val update = AchievementEngine.evaluate(
            AchievementCatalog.permanent(), snapshot, emptyList(), now = 1L
        )
        val byId = update.items.associateBy { it.id }
        assertThat(byId["ach_kp_l4"]!!.unlocked).isTrue()
        assertThat(byId["ach_domain_100"]!!.unlocked).isTrue()
        assertThat(byId["ach_cards_200"]!!.unlocked).isTrue()
        assertThat(byId["ach_cards_1000"]!!.unlocked).isFalse()
        assertThat(byId["ach_cards_1000"]!!.progress).isEqualTo(250)
    }

    @Test
    fun `成就 id 全局唯一`() {
        val ids = AchievementCatalog.all("2026W47").map { it.id }
        assertThat(ids).containsNoDuplicates()
    }
}
