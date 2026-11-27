package com.moyun.academy.core.domain

/**
 * 学习热力图 + 连续打卡天数（streak）。
 *
 * 纯函数，输入每日答题时间戳列表，输出热力图数据和 streak。
 * 数据来源：battle_answers.answeredAt（毫秒时间戳）。
 */
object StudyHeatmap {

    /** 单日学习数据。 */
    data class DayCell(
        /** 距今天的天数（0=今天，1=昨天，…） */
        val daysAgo: Int,
        /** 该日答题数 */
        val count: Int,
        /** 热力等级 0-4（按 count 分桶） */
        val level: Int
    )

    /** 热力图结果。 */
    data class HeatmapResult(
        /** 最近 N 天的热力格（从旧到新排列） */
        val cells: List<DayCell>,
        /** 当前连续打卡天数 */
        val streak: Int,
        /** 历史最长连续打卡天数 */
        val bestStreak: Int,
        /** 今天是否已学习 */
        val studiedToday: Boolean,
        /** 今日答题数 */
        val todayCount: Int
    )

    private const val DAY_MS = 86_400_000L

    /**
     * 计算热力图。
     *
     * @param timestamps 所有答题时间戳（毫秒）
     * @param now 当前时间戳
     * @param days 热力图显示的天数（默认 365）
     */
    fun compute(timestamps: List<Long>, now: Long = System.currentTimeMillis(), days: Int = 365): HeatmapResult {
        // 按「本地日历日」分桶：取当天 0 点作为 key
        val todayStart = dayStart(now)
        val byDay = HashMap<Int, Int>() // daysAgo -> count
        for (ts in timestamps) {
            val dayAgo = ((todayStart - dayStart(ts)) / DAY_MS).toInt()
            if (dayAgo in 0 until days) {
                byDay[dayAgo] = (byDay[dayAgo] ?: 0) + 1
            }
        }

        // 生成 cells（从旧到新）
        val cells = (days - 1 downTo 0).map { ago ->
            val count = byDay[ago] ?: 0
            DayCell(daysAgo = ago, count = count, level = heatLevel(count))
        }

        // 从今天往回扫描全部天数
        var streak = 0
        var best = 0
        var current = 0
        var streakDone = false
        for (ago in 0 until days) {
            if ((byDay[ago] ?: 0) > 0) {
                current++
                if (current > best) best = current
                if (!streakDone && ago == streak) streak = current
            } else {
                if (!streakDone && ago == streak) streakDone = true
                current = 0
            }
        }

        val todayCount = byDay[0] ?: 0
        return HeatmapResult(
            cells = cells,
            streak = streak,
            bestStreak = best,
            studiedToday = todayCount > 0,
            todayCount = todayCount
        )
    }

    private fun dayStart(ts: Long): Long {
        // 粗略取 UTC 日（实际可按本地时区调整）
        return ts - (ts % DAY_MS)
    }

    private fun heatLevel(count: Int): Int = when {
        count == 0 -> 0
        count < 5 -> 1
        count < 15 -> 2
        count < 30 -> 3
        else -> 4
    }
}
