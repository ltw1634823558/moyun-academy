package com.moyun.academy.core.domain

/**
 * P15 研习台账：习惯养成维度（设计方案 G3 / TC-P1-07「连续 7 天复习」的底层能力）。
 *
 * 与 P12 境界（累计成果）、P13 预测（未来负荷）、P14 诊断（过去失分）互补：
 * 本引擎回答「我坚持得怎么样」——把真实逐题作答时间戳聚合成跨天连续与每日热力。
 *
 * 设计原则：
 *  - 纯 Kotlin，零 Android / 零时区依赖：调用方传入 [todayEpochDay]（本地今日的 epochDay），
 *    本函数只用整数运算，同一输入必得同一输出。
 *  - 只读不写：不碰 SRS / 战绩 / 阶段；连续天数从真实作答派生，不落库、不缓存。
 *  - 数据来源为 battle_answers.answeredAt（每答一题一条），故「活跃日」= 当天至少答过 1 题。
 */

/** 某一天的作答聚合；epochDay 由调用方按设备时区换算（java.time.LocalDate.toEpochDay）。 */
data class HabitDay(
    val epochDay: Long,
    val count: Int
)

/** 热力网格中的一格。 */
data class HabitCell(
    val epochDay: Long,
    val count: Int,          // 当天作答数，未来日恒为 0
    val inWindow: Boolean,   // 是否落在 [startEpochDay, todayEpochDay] 窗口内
    val isToday: Boolean,
    val inFuture: Boolean    // 晚于今天：占位格，不参与任何统计
)

/**
 * @param cells          自周一至周日、自 startEpochDay 起的连续 weeks*7 格（列优先由 UI 重排）
 * @param weeks          实际渲染周数（<=0 回退 [DEFAULT_WEEKS]）
 * @param currentStreak  当前连续作答天数：今天有作答则从今天回溯，否则若昨天有作答则从昨天回溯
 *                       （今天还没学不算断签）；两者都无则为 0。
 * @param longestStreak  历史最长连续作答天数（基于全部输入日，不受 weeks 窗口裁剪）
 * @param activeDays     窗口内有作答的天数
 * @param totalAnswers   窗口内作答总数
 * @param peakDayCount   窗口内单日作答峰值
 * @param todayCount     今天作答数
 */
data class HabitResult(
    val cells: List<HabitCell>,
    val weeks: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val activeDays: Int,
    val totalAnswers: Int,
    val peakDayCount: Int,
    val todayCount: Int
)

object HabitEngine {

    const val DEFAULT_WEEKS: Int = 12
    const val DAYS_PER_WEEK: Int = 7

    /**
     * 由逐日作答聚合计算习惯台账。
     *
     * @param days          逐日作答；同日重复项会合并求和，count<=0 的项视为无效过滤
     * @param todayEpochDay 本地今日 epochDay，由调用方按设备时区算出
     * @param weeks         热力图周数，<=0 回退 [DEFAULT_WEEKS]
     */
    fun evaluate(
        days: List<HabitDay>,
        todayEpochDay: Long,
        weeks: Int = DEFAULT_WEEKS
    ): HabitResult {
        val span = if (weeks <= 0) DEFAULT_WEEKS else weeks
        val size = span * DAYS_PER_WEEK

        // 同日合并 + 过滤无效；count 累加防溢出用 Long，最终 coerceAtLeast(0)
        val byDay: Map<Long, Int> = days
            .filter { it.count > 0 }
            .groupBy { it.epochDay }
            .mapValues { (_, list) -> list.sumOf { it.count.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }

        val todayCount = byDay[todayEpochDay] ?: 0

        // 当前连续：今天有则从今天回溯；否则昨天有则从昨天回溯（今天未学不算断签）
        val currentStreak = when {
            byDay.containsKey(todayEpochDay) -> countBackward(byDay, todayEpochDay)
            byDay.containsKey(todayEpochDay - 1L) -> countBackward(byDay, todayEpochDay - 1L)
            else -> 0
        }

        // 历史最长：按 epochDay 升序，相邻日（差 1）累加，断开重计；与窗口无关
        val sortedDays = byDay.keys.sorted()
        var longest = 0
        var running = 0
        var prev: Long? = null
        for (day in sortedDays) {
            running = if (prev != null && day == prev!! + 1L) running + 1 else 1
            if (running > longest) longest = running
            prev = day
        }

        // 窗口起点：以「今天所在那一周的周一」为基准往前推 span-1 周
        // epochDay 0 = 1970-01-01 是周四；floorMod(day+3,7) 得距周一的天数（0=周一）
        val daysFromMonday = Math.floorMod(todayEpochDay + 3L, DAYS_PER_WEEK.toLong())
        val monday = todayEpochDay - daysFromMonday
        val start = monday - (span - 1L) * DAYS_PER_WEEK

        val cells = ArrayList<HabitCell>(size)
        var active = 0
        var total = 0
        var peak = 0
        for (i in 0 until size) {
            val day = start + i
            val future = day > todayEpochDay
            val inWindow = day >= start && !future
            val count = if (future) 0 else (byDay[day] ?: 0)
            if (inWindow && count > 0) {
                active++
                total += count
                if (count > peak) peak = count
            }
            cells.add(
                HabitCell(
                    epochDay = day,
                    count = count,
                    inWindow = inWindow,
                    isToday = day == todayEpochDay,
                    inFuture = future
                )
            )
        }

        return HabitResult(
            cells = cells,
            weeks = span,
            currentStreak = currentStreak,
            longestStreak = longest,
            activeDays = active,
            totalAnswers = total,
            peakDayCount = peak,
            todayCount = todayCount
        )
    }

    private fun countBackward(byDay: Map<Long, Int>, anchor: Long): Int {
        var count = 0
        var day = anchor
        while (byDay.containsKey(day)) {
            count++
            day--
        }
        return count
    }
}
