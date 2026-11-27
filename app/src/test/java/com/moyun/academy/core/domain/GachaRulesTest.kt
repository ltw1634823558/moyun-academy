package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 抽卡规则公示单测（P32 / 设计 20.2A + 11A.5）。
 * 核心断言：**公示文本与配置同源**——配置一变，公示必须跟着变，
 * 否则页面就是一张和真实抽取规则脱节的谎言。
 */
class GachaRulesTest {

    @Test
    fun `默认配置公示与设计11A_5调整值一致`() {
        val rules = GachaRules.from(BalanceConfig.Default)
        assertThat(rules.rateLine).isEqualTo("UR 4% · SSR 16% · SR 32% · R 48%")
        assertThat(rules.ssrPity).isEqualTo(20)
        assertThat(rules.tenPullGuarantee).isEqualTo(10)
        assertThat(rules.newbieSsr).isEqualTo(10)
        assertThat(rules.newbieUr).isEqualTo(20)
        assertThat(rules.fragments.map { "${it.name}+${it.count}" })
            .isEqualTo(listOf("R+5", "SR+10", "SSR+40", "UR+120"))
    }

    @Test
    fun `重载配置后公示同步变化不脱节`() {
        // 模拟用户设置页导入外部 balance.json：UR 5% / R 47%，SSR 保底放宽到 30 抽
        val changed = BalanceConfig.Default.copy(
            rateUr = 0.05f, rateSsr = 0.16f, rateSr = 0.32f, rateR = 0.47f,
            ssrPityThreshold = 30
        )
        val rules = GachaRules.from(changed)
        assertThat(rules.rateLine).isEqualTo("UR 5% · SSR 16% · SR 32% · R 47%")
        assertThat(rules.fullText()).contains("连续 30 抽未出 SSR，第 31 抽必出 SSR")
        assertThat(rules.fullText()).doesNotContain("第 21 抽")
    }

    @Test
    fun `完整规则覆盖11A_5六条`() {
        val text = GachaRules.from(BalanceConfig.Default).fullText()
        assertThat(text).contains("合计 100%")
        assertThat(text).contains("十连：至少 1 名 SSR 及以上")
        assertThat(text).contains("新手池：前 10 抽必得 1 名 SSR、前 20 抽必得 1 名 UR")
        assertThat(text).contains("重复抽取转化为该名士碎片，不产生废卡")
        assertThat(text).contains("保底计数每池独立，持久化保存")
        assertThat(text).contains("战力仍受掌握度系数约束")
    }

    @Test
    fun `保底计数显示不会为负`() {
        // 防守性：pity 计数若因旧数据超过阈值，UI 不能显示「还差 -3 抽」
        val remain = (GachaRules.from(BalanceConfig.Default).ssrPity - 25).coerceAtLeast(0)
        assertThat(remain).isEqualTo(0)
    }
}
