package com.moyun.academy.core.domain

/**
 * P13：复习负荷预测（只读投影）。
 *
 * 背景（设计方案 17章 / 验收清单五）：到期卡分摊 [ReschedulePlanner] 是「写」——把逾期卡摊到
 * 未来 N 天；但用户在此之前看不到「未来到底哪天要还多少债」。本引擎把当前 SRS 排期
 * 原样投影成一条负荷曲线，作为「先看清负荷 → 再决定是否分摊」的决策依据。
 *
 * 设计约束：
 *  - 纯函数、纯 Kotlin（不依赖 android.* / Room），单测全覆盖；
 *  - 不模拟「复习后重新排期」——只反映**当前排期**的真实投影，绝不编造未来 SRS 行为；
 *  - 逾期（dueAt < todayStart）单独计，不塞进今天，避免把「欠债」伪装成「今日任务」；
 *  - 窗口外（>= todayStart + days*DAY_MS）计入 later，保证总量守恒。
 */
/** 一条到期记录；lapses 仅用于统计逾期里的宿敌卡，不参与分桶。 */
data class DueEntry(
    val cardId: String,
    val dueAt: Long,
    val lapses: Int = 0
)

/** 某一天（相对今天的偏移天数，0=今天）的到期卡数。 */
data class ForecastDay(val offset: Int, val count: Int)

/**
 * 复习负荷预测结果。
 * @param days 未来逐日到期数（offset 0 = 今天）
 * @param overdue 逾期卡数（dueAt < todayStart）
 * @param overdueNemesis 逾期卡中 lapses>0 的宿敌数
 * @param later 超出预测窗口的卡数
 * @param total 输入条目总数（= overdue + days.sum + later）
 * @param peakOffset 峰值日偏移；窗口内无到期时为 -1
 * @param peakCount 峰值日卡数（无到期时为 0）
 */
data class ForecastResult(
    val days: List<ForecastDay>,
    val overdue: Int,
    val overdueNemesis: Int,
    val later: Int,
    val total: Int,
    val peakOffset: Int,
    val peakCount: Int
)

object ForecastEngine {

    const val DAY_MS: Long = 86_400_000L
    const val DEFAULT_DAYS: Int = 7

    fun evaluate(
        entries: List<DueEntry>,
        todayStart: Long,
        days: Int = DEFAULT_DAYS
    ): ForecastResult {
        val window = if (days <= 0) DEFAULT_DAYS else days
        val counts = IntArray(window)
        var overdue = 0
        var overdueNemesis = 0
        var later = 0

        for (e in entries) {
            val delta = e.dueAt - todayStart
            when {
                delta < 0L -> {
                    overdue++
                    if (e.lapses > 0) overdueNemesis++
                }
                else -> {
                    val index = (delta / DAY_MS).toInt().coerceAtLeast(0)
                    if (index < window) counts[index]++ else later++
                }
            }
        }

        // 平手取最早一天：峰值提示稳定可复现，不因遍历顺序抖动
        var peakOffset = -1
        var peakCount = 0
        for (i in counts.indices) {
            if (counts[i] > peakCount) {
                peakCount = counts[i]
                peakOffset = i
            }
        }

        return ForecastResult(
            days = counts.mapIndexed { i, c -> ForecastDay(i, c) },
            overdue = overdue,
            overdueNemesis = overdueNemesis,
            later = later,
            total = entries.size,
            peakOffset = peakOffset,
            peakCount = peakCount
        )
    }
}
