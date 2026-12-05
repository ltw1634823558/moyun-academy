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
        /** 当前连续打卡天数：今天有作答从今天回溯，否则从昨天回溯（今天还没学不算断签） */
        val streak: Int,
        /** 历史最长连续打卡天数 */
        val bestStreak: Int,
        /** 今天是否已学习 */
        val studiedToday: Boolean,
        /** 今日答题数 */
        val todayCount: Int
    )

    /**
     * 计算热力图。
     *
     * @param timestamps 所有答题时间戳（毫秒）
     * @param now 当前时间戳
     * @param days 热力图显示的天数（默认 365）
     */
    fun compute(
        timestamps: List<Long>,
        now: Long = System.currentTimeMillis(),
        days: Int = 365,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
    ): HeatmapResult {
        // 与 HabitEngine / 统计页「今日作答」统一口径：按**设备本地时区**的自然日分桶。
        // 不能用 ts - ts % DAY_MS（那是 UTC 日）：UTC+8 用户在 0:00-8:00 答题时，
        // 热力图会把今天的题算到昨天，与同屏的「今日 x/目标」「连续打卡」自相矛盾。
        val todayEpochDay = epochDayOf(now, zone)
        val byDay = HashMap<Int, Int>() // daysAgo -> count
        for (ts in timestamps) {
            val dayAgo = (todayEpochDay - epochDayOf(ts, zone)).toInt()
            if (dayAgo in 0 until days) {
                byDay[dayAgo] = (byDay[dayAgo] ?: 0) + 1
            }
        }

        // 生成 cells（从旧到新）
        val cells = (days - 1 downTo 0).map { ago ->
            val count = byDay[ago] ?: 0
            DayCell(daysAgo = ago, count = count, level = heatLevel(count))
        }

        // 连续打卡：与 HabitEngine（同屏的「研习台账」卡）同口径——今天还没学不算断签，从昨天回溯。
        // 旧实现在今天没作答时直接给 0，于是同一屏一张卡写「连续 0 天」、另一张写「当前连续 5 天」。
        fun studied(daysAgo: Int) = (byDay[daysAgo] ?: 0) > 0
        var streak = 0
        var ago = if (studied(0)) 0 else 1
        while (ago < days && studied(ago)) {
            streak++
            ago++
        }

        // 历史最长：窗口内最长的一段连续有作答日
        var best = 0
        var running = 0
        for (d in days - 1 downTo 0) {
            running = if (studied(d)) running + 1 else 0
            if (running > best) best = running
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

    /** epoch 毫秒 → 本地时区 epochDay。刻意不用 LocalDate.ofInstant（API 34 才有）。 */
    private fun epochDayOf(ts: Long, zone: java.time.ZoneId): Long =
        java.time.Instant.ofEpochMilli(ts).atZone(zone).toLocalDate().toEpochDay()

    private fun heatLevel(count: Int): Int = when {
        count == 0 -> 0
        count < 5 -> 1
        count < 15 -> 2
        count < 30 -> 3
        else -> 4
    }
}
