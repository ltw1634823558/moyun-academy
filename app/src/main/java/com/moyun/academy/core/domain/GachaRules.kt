package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Rarity
import kotlin.math.roundToInt

/**
 * 抽卡规则公示（P32 / 设计 20.2A + 11A.5 + 11A.7）。
 *
 * 关键约束：**展示值必须来自 [BalanceConfig] 这一份单一数据源**。
 * 之前抽卡页写死「UR 4% · SSR 16% …」「连续 20 抽」，一旦设置页重载了
 * 外部 balance.json，公示就会和真实抽取规则脱节——透明性承诺变成谎言。
 * 本对象只做「配置 → 展示文本」的纯函数转换，不持有状态、不读磁盘。
 */
object GachaRules {

    data class Rate(val name: String, val percent: Int)
    data class Fragment(val name: String, val count: Int)

    data class Ui(
        val rates: List<Rate>,
        val ssrPity: Int,              // 连续 N 抽未出 SSR，第 N+1 抽必出
        val tenPullGuarantee: Int,     // 十连保底抽奖数（至少 1 名 SSR+）
        val newbieSsr: Int,            // 新手池前 N 抽必得 SSR
        val newbieUr: Int,             // 新手池前 M 抽必得 UR
        val fragments: List<Fragment>
    ) {
        /** 页面顶部一行式公示（与详情规则同源，杜绝两处数字打架）。 */
        val rateLine: String get() = rates.joinToString(" · ") { "${it.name} ${it.percent}%" }

        val guaranteeLine: String
            get() = "十连保底 SSR+ · 连续 $ssrPity 抽必出 SSR · 重复转碎片"

        /** 11A.5 全部规则的可读文本，按「概率 → 保底 → 计数 → 学习底线」顺序。 */
        fun fullText(): String = buildString {
            appendLine("【基础概率】")
            appendLine(rateLine + "（合计 100%，集中在配置可调）")
            appendLine()
            appendLine("【保底规则】")
            appendLine("· 十连：至少 1 名 SSR 及以上。")
            appendLine("· SSR：连续 $ssrPity 抽未出 SSR，第 ${ssrPity + 1} 抽必出 SSR。")
            appendLine("· 新手池：前 $newbieSsr 抽必得 1 名 SSR、前 $newbieUr 抽必得 1 名 UR。")
            appendLine()
            appendLine("【重复与计数】")
            appendLine("· 重复抽取转化为该名士碎片，不产生废卡：")
            appendLine("  " + fragments.joinToString(" / ") { "${it.name} +${it.count}" })
            appendLine("· 保底计数每池独立，持久化保存，抽取在同一事务内更新。")
            appendLine()
            appendLine("【学习底线】")
            append("提高稀有度概率只改善收集体验；UR/SSR 名士战力仍受掌握度系数约束，抽到高稀有度不等于跳过学习。")
        }
    }

    /** 配置 → 展示模型。百分比用四舍五入，避免 0.16f 的浮点尾数变成 16.000001%。 */
    fun from(config: BalanceConfig): Ui = Ui(
        rates = listOf(
            Rate("UR", (config.rateUr * 100).roundToInt()),
            Rate("SSR", (config.rateSsr * 100).roundToInt()),
            Rate("SR", (config.rateSr * 100).roundToInt()),
            Rate("R", (config.rateR * 100).roundToInt())
        ),
        ssrPity = config.ssrPityThreshold,
        tenPullGuarantee = config.tenPullGuaranteeCount,
        newbieSsr = config.newbieSsrGuarantee,
        newbieUr = config.newbieUrGuarantee,
        fragments = listOf(
            Fragment("R", config.fragmentByRarity[Rarity.R] ?: 0),
            Fragment("SR", config.fragmentByRarity[Rarity.SR] ?: 0),
            Fragment("SSR", config.fragmentByRarity[Rarity.SSR] ?: 0),
            Fragment("UR", config.fragmentByRarity[Rarity.UR] ?: 0)
        )
    )
}
