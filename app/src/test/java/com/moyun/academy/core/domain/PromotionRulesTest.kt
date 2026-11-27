package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 升级检定规则（P25）。
 *
 * 这套规则同时服务两条链路：知识点 L1→L5 与名士掌握度进化（星级）。
 * 测试关注三件事：
 *  1. 「连续答对」必须是**末尾连续**，断续的零散答对不能凑数；
 *  2. 阻断原因有固定顺序（已满级 > 掌握度 > 连对 > 题目不足），UI 才能给出唯一解释；
 *  3. 只有「≥2 题且全对」才算通过——避免 1 题蒙对就升星。
 */
class PromotionRulesTest {

    @Test
    fun `末尾连续答对遇到错题即停`() {
        assertThat(PromotionRules.trailingStreak(listOf(true, true, true))).isEqualTo(3)
        assertThat(PromotionRules.trailingStreak(listOf(true, false, true))).isEqualTo(1)
        assertThat(PromotionRules.trailingStreak(listOf(false, true, true))).isEqualTo(0)
        assertThat(PromotionRules.trailingStreak(emptyList())).isEqualTo(0)
    }

    @Test
    fun `连对不足三次不能检定`() {
        val r = PromotionRules.readiness(level = 1, targetLevel = 4, mastery = 0.9f, streak = 2, questionCount = 5)
        assertThat(r.canExam).isFalse()
        assertThat(r.blocker).isEqualTo(PromotionRules.Blocker.STREAK)
        assertThat(r.hint()).contains("2/3")
    }

    @Test
    fun `掌握度不足优先于连对不足报出`() {
        val r = PromotionRules.readiness(level = 1, targetLevel = 4, mastery = 0.5f, streak = 0, questionCount = 5)
        assertThat(r.blocker).isEqualTo(PromotionRules.Blocker.MASTERY)
    }

    @Test
    fun `已满级优先于其它原因`() {
        val r = PromotionRules.readiness(level = 4, targetLevel = 4, mastery = 0.1f, streak = 0, questionCount = 0)
        assertThat(r.blocker).isEqualTo(PromotionRules.Blocker.MAX_LEVEL)
        assertThat(r.canExam).isFalse()
    }

    @Test
    fun `题目不足两道不能检定`() {
        val r = PromotionRules.readiness(level = 1, targetLevel = 4, mastery = 1f, streak = 5, questionCount = 1)
        assertThat(r.blocker).isEqualTo(PromotionRules.Blocker.NO_QUESTIONS)
    }

    @Test
    fun `条件齐备时可以检定`() {
        val r = PromotionRules.readiness(
            level = 1, targetLevel = 4, mastery = PromotionRules.MASTERY_THRESHOLD,
            streak = PromotionRules.REQUIRED_STREAK, questionCount = 2
        )
        assertThat(r.canExam).isTrue()
        assertThat(r.blocker).isNull()
        // P26：hint 现在区分「本级题够」和「需要补位」两种情况
        assertThat(r.hint()).contains("可以开始")
    }

    @Test
    fun `检定至少两题且必须全对`() {
        assertThat(PromotionRules.passed(correct = 2, total = 2)).isTrue()
        assertThat(PromotionRules.passed(correct = 3, total = 3)).isTrue()
        assertThat(PromotionRules.passed(correct = 1, total = 1)).isFalse()  // 一题蒙对不算
        assertThat(PromotionRules.passed(correct = 2, total = 3)).isFalse()
        assertThat(PromotionRules.passed(correct = 0, total = 0)).isFalse()
    }

    // ---------------- 好感：只能来自答题 ----------------

    @Test
    fun `答对主领域的题才给好感`() {
        val gains = AffinityRules.gains(
            deployed = mapOf("sch_net" to "D3", "sch_ai" to "D6"),
            answers = listOf("D3" to true, "D6" to false, "D2" to true)
        )
        assertThat(gains).containsExactly("sch_net", AffinityRules.PER_CORRECT)
    }

    @Test
    fun `单场好感有上限防止刷穿传记门槛`() {
        val answers = List(20) { "D3" to true }
        val gains = AffinityRules.gains(mapOf("sch_net" to "D3"), answers)
        assertThat(gains["sch_net"]).isEqualTo(AffinityRules.PER_BATTLE_CAP)
    }

    @Test
    fun `全错或没有出战名士时不产好感`() {
        assertThat(AffinityRules.gains(mapOf("a" to "D3"), listOf("D3" to false))).isEmpty()
        assertThat(AffinityRules.gains(emptyMap(), listOf("D3" to true))).isEmpty()
    }
}
