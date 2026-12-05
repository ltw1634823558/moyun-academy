package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * StudyHeatmap 纯函数测试。
 */
class StudyHeatmapTest {

    private val DAY = 86_400_000L

    private fun timestampsForDays(vararg daysAgo: Int, now: Long = System.currentTimeMillis()): List<Long> =
        daysAgo.map { now - it * DAY }

    @Test
    fun `无数据时全部为零`() {
        val result = StudyHeatmap.compute(emptyList())
        assertThat(result.streak).isEqualTo(0)
        assertThat(result.studiedToday).isFalse()
        assertThat(result.cells.count { it.count > 0 }).isEqualTo(0)
    }

    @Test
    fun `今天有学习则 studiedToday 为 true`() {
        val result = StudyHeatmap.compute(timestampsForDays(0))
        assertThat(result.studiedToday).isTrue()
        assertThat(result.todayCount).isEqualTo(1)
    }

    @Test
    fun `连续三天打卡 streak 为 3`() {
        val result = StudyHeatmap.compute(timestampsForDays(0, 1, 2))
        assertThat(result.streak).isEqualTo(3)
    }

    @Test
    fun `昨天有今天没有则不断签`() {
        // 今天还没学不算断签：与同屏「研习台账」卡（HabitEngine）同口径。
        // 旧实现在这里给 0，同一屏两张卡的连续天数对不上。
        val result = StudyHeatmap.compute(timestampsForDays(1, 2))
        assertThat(result.streak).isEqualTo(2)
        assertThat(result.studiedToday).isFalse()
    }

    @Test
    fun `连续天数与 HabitEngine 始终一致`() {
        val zone = java.time.ZoneOffset.UTC
        val now = 1000L * DAY + 12 * 3600_000L // 固定某天正午，避免跨日边界
        fun both(daysAgo: List<Int>): Pair<Int, Int> {
            val timestamps = daysAgo.map { now - it * DAY }
            val heatmap = StudyHeatmap.compute(timestamps, now = now, zone = zone)
            val habit = HabitEngine.evaluate(
                daysAgo.map { HabitDay(epochDay = now / DAY - it, count = 1) },
                todayEpochDay = now / DAY
            )
            assertThat(heatmap.bestStreak).isEqualTo(habit.longestStreak)
            return heatmap.streak to habit.currentStreak
        }
        // 今天学过：都从今天回溯
        assertThat(both(listOf(0, 1, 2, 5, 6, 40))).isEqualTo(3 to 3)
        // 今天还没学：都从昨天回溯
        assertThat(both(listOf(1, 2, 3, 30))).isEqualTo(3 to 3)
        // 前天断了：都是 0
        assertThat(both(listOf(2, 3, 4))).isEqualTo(0 to 0)
    }

    @Test
    fun `中断后重新开始 streak 只算到今天`() {
        // 今天 + 昨天 + 3 天前（跳过 2 天前）
        val result = StudyHeatmap.compute(timestampsForDays(0, 1, 3))
        assertThat(result.streak).isEqualTo(2)
    }

    @Test
    fun `多题同日计数正确`() {
        val result = StudyHeatmap.compute(timestampsForDays(0, 0, 0, 0))
        assertThat(result.todayCount).isEqualTo(4)
    }

    @Test
    fun `热力等级分桶`() {
        val result = StudyHeatmap.compute(timestampsForDays(0, 0, 0, 0, 0, 0))
        val today = result.cells.last()
        assertThat(today.level).isEqualTo(2) // 5-14 → level 2
    }

    @Test
    fun `bestStreak 记录历史最长`() {
        // 5 天连续 + 间隔 + 2 天连续（今天）
        val result = StudyHeatmap.compute(timestampsForDays(0, 1, 5, 6, 7, 8, 9))
        assertThat(result.bestStreak).isEqualTo(5) // 5-9 共 5 天
        assertThat(result.streak).isEqualTo(2)     // 0-1 共 2 天
    }

    @Test
    fun `cells 长度等于 days 参数`() {
        val result = StudyHeatmap.compute(emptyList(), days = 30)
        assertThat(result.cells).hasSize(30)
    }

    @Test
    fun `按设备本地时区而不是 UTC 日分桶`() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        // 2024-03-10 07:30 +08:00 = 2024-03-09 23:30 UTC：按 UTC 分桶会算成「昨天」
        val ts = java.time.ZonedDateTime.of(2024, 3, 10, 7, 30, 0, 0, zone).toInstant().toEpochMilli()
        val now = java.time.ZonedDateTime.of(2024, 3, 10, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        val result = StudyHeatmap.compute(listOf(ts), now = now, zone = zone)
        assertThat(result.todayCount).isEqualTo(1)
        assertThat(result.studiedToday).isTrue()
        assertThat(result.streak).isEqualTo(1)
    }
}
