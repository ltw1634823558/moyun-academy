package com.moyun.academy.core.domain

import java.lang.Math.floorMod

/**
 * P37 学习曲线（设计 19 节「统计 = 掌握度分布 + 学习曲线 + 战斗记录」/ P14 遗留）。
 *
 * 回答的是「我最近学得怎么样」，不是「我掌握了多少」：
 *  - 数据只取真实逐题作答 battle_answers(correct, answeredAt)，**不拿掌握度冒充历史正确率**；
 *    P25 之后掌握度只有一个当前值，没有逐日快照，任何「历史掌握度曲线」都只能是编造。
 *  - 按自然周（周一为首日）分桶，跨日/跨周由调用方传入的 [todayEpochDay] 与 epochDay 决定，
 *    本引擎不读系统时钟/时区，输入相同必得相同输出。
 *  - 没作答的周 [WeekPoint.rate] 为 null，UI 画空档而不是 0%——「没学」和「全错」必须区分。
 *  - 样本不足不下结论：只有**相邻两周各达到样本门槛**才判定趋势（P14 对过度解读的顾虑）。
 */
object LearningCurveEngine {

    /** 默认展示周数（含本周）。 */
    const val DEFAULT_WEEKS: Int = 8
    /** 单周判定「有统计意义」的最少作答数；与 P14 诊断门槛一致。 */
    const val MIN_SAMPLES_PER_BUCKET: Int = 3
    /** 趋势变化的最小可感知幅度（10 个百分点）。 */
    const val TREND_EPS: Float = 0.1f
    const val DAYS_PER_WEEK: Int = 7

    /** 一条逐题作答事实；epochDay 由装配层按设备本地时区换算。 */
    data class Answer(
        val epochDay: Long,
        val correct: Boolean
    )

    /** 一个自然周的数据点。 */
    data class WeekPoint(
        val startEpochDay: Long,
        val correct: Int,
        val total: Int,
        /** null = 本周没有作答；不得当作 0% 渲染。 */
        val rate: Float?,
        /** 本周作答数是否达到样本门槛。 */
        val reliable: Boolean,
        val isCurrent: Boolean
    )

    enum class Trend { UP, FLAT, DOWN, INSUFFICIENT }

    data class Result(
        val points: List<WeekPoint>,
        val weeks: Int,
        val minSamples: Int,
        /** 窗口内真实作答数（不含窗口外/未来日）。 */
        val totalAnswers: Int,
        /** 窗口内整体正确率；无作答时为 0f，仅用于展示且必须同时显示分母。 */
        val overallRate: Float,
        val reliableWeeks: Int,
        val trend: Trend,
        /** 相邻两周正确率之差；趋势不成立时为 0f。 */
        val delta: Float,
        val headline: String
    ) {
        /** 最近一个达到样本门槛的点（用于 UI 高亮），无则 null。 */
        val latestReliable: WeekPoint?
            get() = points.lastOrNull { it.reliable }
    }

    /**
     * 由逐题作答计算最近 [weeks] 个自然周的正确率曲线。
     *
     * @param answers       逐题作答；同一天多条会累加，窗口外与晚于今天的数据被忽略
     * @param todayEpochDay 本地今日 epochDay
     * @param weeks         展示周数，<=0 回退 [DEFAULT_WEEKS]
     * @param minSamples    单周样本门槛，<=0 回退 [MIN_SAMPLES_PER_BUCKET]
     */
    fun evaluate(
        answers: List<Answer>,
        todayEpochDay: Long,
        weeks: Int = DEFAULT_WEEKS,
        minSamples: Int = MIN_SAMPLES_PER_BUCKET
    ): Result {
        val span = if (weeks <= 0) DEFAULT_WEEKS else weeks
        val threshold = if (minSamples <= 0) MIN_SAMPLES_PER_BUCKET else minSamples

        // epochDay 0 = 1970-01-01 是周四；floorMod(day + 3, 7) 得距周一的天数（0=周一）
        val monday = todayEpochDay - floorMod(todayEpochDay + 3L, DAYS_PER_WEEK.toLong())
        val start = monday - (span - 1L) * DAYS_PER_WEEK
        val size = span * DAYS_PER_WEEK

        val correctByBucket = IntArray(span)
        val totalByBucket = IntArray(span)
        var windowAnswers = 0
        for (a in answers) {
            if (a.epochDay < start || a.epochDay > todayEpochDay) continue
            val offset = (a.epochDay - start).toInt()
            val idx = offset / DAYS_PER_WEEK
            if (idx !in 0 until span) continue
            totalByBucket[idx]++
            if (a.correct) correctByBucket[idx]++
            windowAnswers++
        }

        val points = ArrayList<WeekPoint>(span)
        for (i in 0 until span) {
            val total = totalByBucket[i]
            val correct = correctByBucket[i]
            points.add(
                WeekPoint(
                    startEpochDay = start + i.toLong() * DAYS_PER_WEEK.toLong(),
                    correct = correct,
                    total = total,
                    rate = if (total == 0) null else correct.toFloat() / total,
                    reliable = total >= threshold,
                    isCurrent = i == span - 1
                )
            )
        }

        // 趋势只用最近两个「相邻且都达标」的周：跳过空档再比较会把隔月的两周当连续进步。
        val reliableIndexes = points.indices.filter { points[it].reliable }
        val recentIdx = reliableIndexes.lastOrNull()
        val previousIdx = reliableIndexes.dropLast(1).lastOrNull()
        val adjacent = recentIdx != null && previousIdx != null && recentIdx == previousIdx + 1
        val trend: Trend
        val delta: Float
        if (adjacent) {
            val recentRate = points[recentIdx!!].rate!!
            val previousRate = points[previousIdx!!].rate!!
            delta = recentRate - previousRate
            trend = when {
                delta >= TREND_EPS -> Trend.UP
                delta <= -TREND_EPS -> Trend.DOWN
                else -> Trend.FLAT
            }
        } else {
            delta = 0f
            trend = Trend.INSUFFICIENT
        }

        val overallRate = if (windowAnswers == 0) 0f else
            points.sumOf { it.correct }.toFloat() / windowAnswers

        return Result(
            points = points,
            weeks = span,
            minSamples = threshold,
            totalAnswers = windowAnswers,
            overallRate = overallRate,
            reliableWeeks = reliableIndexes.size,
            trend = trend,
            delta = delta,
            headline = headline(trend, delta, windowAnswers, reliableIndexes.size, threshold, points, recentIdx)
        )
    }

    private fun headline(
        trend: Trend,
        delta: Float,
        totalAnswers: Int,
        reliableWeeks: Int,
        threshold: Int,
        points: List<WeekPoint>,
        recentIdx: Int?
    ): String = when {
        totalAnswers == 0 ->
            "近 ${points.size} 周还没有作答记录；完成一次复习后，曲线会按真实答题结果绘制。"
        trend == Trend.INSUFFICIENT ->
            "近 ${points.size} 周作答 $totalAnswers 题，达标周 $reliableWeeks 个；" +
                "需相邻两周各答满 $threshold 题才判断趋势。"
        else -> {
            val recent = points[recentIdx!!]
            val rate = pct(recent.rate!!)
            val diff = pct(kotlin.math.abs(delta))
            when (trend) {
                Trend.UP -> "最近一周正确率 $rate，比前一周提升 $diff；保持这个节奏。"
                Trend.DOWN -> "最近一周正确率 $rate，比前一周下降 $diff；可结合学习诊断看短板。"
                else -> "最近一周正确率 $rate，与前一周基本持平（差 $diff）。"
            }
        }
    }

    private fun pct(v: Float): String = "${(v * 100).toInt()}%"
}
