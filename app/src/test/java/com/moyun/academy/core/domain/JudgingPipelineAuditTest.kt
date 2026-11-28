package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import org.junit.Test

/**
 * 判题链路回归网（GREEN）。
 *
 * 历史：`StudyViewModel.answer()` 曾有一份独立实现的简化 `when (card.type)` 分支，
 * 与 [AnswerEvaluator] 规则并存且结论不同——匹配/排序永远判错、情景题点一下就得分、
 * 填空题不识别斜杠分隔的多写法。现在生产判题统一走 [AnswerEvaluator]，
 * 本测试用**真实内容包的数据形状**（真机库采样）锁住这些行为，防止再次分叉。
 */
class JudgingPipelineAuditTest {

    private fun card(
        type: CardType,
        options: List<String>,
        answerIndexes: List<Int> = listOf(0),
        matchPairs: List<List<Int>> = emptyList(),
        correctOrder: List<Int> = emptyList()
    ) = Card(
        cardId = "T", kpId = "D3.1.1.001", domain = com.moyun.academy.core.model.Domain.D3,
        type = type, question = "q",
        options = options, correctOptionIndexes = answerIndexes,
        matchPairs = matchPairs, correctOrder = correctOrder,
        explanation = "", difficulty = 1, mastery = 0f
    )

    // ---------------- 1. 填空/代码输出：斜杠分隔的多写法 ----------------

    @Test
    fun `填空答出参考写法之一应判对`() {
        // 真机库实测 D3-mixed-v1-C11：「443/HTTPS 端口」表示两种可接受写法
        val c = card(CardType.FILL_BLANK, listOf("443/HTTPS 端口"))
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "443")).correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "HTTPS 端口")).correct).isTrue()
        // 错误写法仍要判错
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "8443")).correct).isFalse()
    }

    @Test
    fun `填空大小写与空格容错`() {
        val c = card(CardType.FILL_BLANK, listOf("O(log n)/O(logn)/对数级"))
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "O(logN)")).correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "o(LOG N)")).correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "对数级")).correct).isTrue()
    }

    @Test
    fun `填空空输入必须判错`() {
        val c = card(CardType.FILL_BLANK, listOf("随机/随机数"))
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "")).correct).isFalse()
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "   ")).correct).isFalse()
    }

    // ---------------- 2. 匹配题：按 matchPairs 逐对校验 ----------------

    @Test
    fun `匹配题全部配对应判对`() {
        // 真机库实测 D3-pairs-v1-C1：options 前一半左项、后一半右项
        val c = card(
            CardType.MATCHING,
            listOf("HTTP", "HTTPS", "SSH", "443", "80", "22"),
            answerIndexes = listOf(0),
            matchPairs = listOf(listOf(0, 4), listOf(1, 3), listOf(2, 5))
        )
        val right = AnswerEvaluator.evaluate(
            c, AnswerEvaluator.Response(pairs = mapOf(0 to 4, 1 to 3, 2 to 5))
        )
        assertThat(right.correct).isTrue()
    }

    @Test
    fun `匹配题有一对配错必须判错`() {
        val c = card(
            CardType.MATCHING,
            listOf("HTTP", "HTTPS", "SSH", "443", "80", "22"),
            answerIndexes = listOf(0),
            matchPairs = listOf(listOf(0, 4), listOf(1, 3), listOf(2, 5))
        )
        // 1↔3 写反成 1↔5
        val wrong = AnswerEvaluator.evaluate(
            c, AnswerEvaluator.Response(pairs = mapOf(0 to 4, 1 to 5, 2 to 3))
        )
        assertThat(wrong.correct).isFalse()
    }

    @Test
    fun `匹配题漏配必须判错`() {
        val c = card(
            CardType.MATCHING,
            listOf("A", "B", "1", "2"),
            matchPairs = listOf(listOf(0, 2), listOf(1, 3))
        )
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(pairs = mapOf(0 to 2))).correct
        ).isFalse()
    }

    // ---------------- 3. 排序题：按 correctOrder 校验 ----------------

    @Test
    fun `排序题排对顺序应判对`() {
        // 真机库实测 D3-pairs-v1-C4：TCP 三次握手
        val c = card(
            CardType.ORDERING,
            listOf("SYN", "ACK", "SYN-ACK"),
            answerIndexes = listOf(0),
            correctOrder = listOf(0, 2, 1)
        )
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(order = listOf(0, 2, 1))).correct
        ).isTrue()
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(order = listOf(0, 1, 2))).correct
        ).isFalse()
        // 未作答（空顺序）不算对
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response()).correct).isFalse()
    }

    // ---------------- 4. 情景题：文本判定，不能靠点选项得分 ----------------

    @Test
    fun `情景题必须文本作答且空输入判错`() {
        // 真机库实测 D3-subjective-v1-C6：参考答案是一段文字
        val c = card(
            CardType.SCENARIO,
            listOf("先看监控定位是哪个环节变慢/先确认最近是否有发布"),
            answerIndexes = listOf(0)
        )
        // 关键回归：点唯一那个选项（selected=[0]）不再算对
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(selected = setOf(0))).correct
        ).isFalse()
        // 空文本判错
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "")).correct).isFalse()
        // 写出参考答案之一才判对
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "先确认最近是否有发布")).correct
        ).isTrue()
        // 题型语义：情景题属于文本输入
        assertThat(AnswerEvaluator.needsTextInput(CardType.SCENARIO)).isTrue()
    }

    // ---------------- 5. 选择题不受影响（回归护栏） ----------------

    @Test
    fun `单选多选判断题行为不变`() {
        val single = card(CardType.SINGLE_CHOICE, listOf("A", "B", "C", "D"), listOf(0))
        assertThat(AnswerEvaluator.evaluate(single, AnswerEvaluator.Response(selected = setOf(0))).correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(single, AnswerEvaluator.Response(selected = setOf(1))).correct).isFalse()

        val multi = card(CardType.MULTIPLE_CHOICE, listOf("A", "B", "C", "D"), listOf(0, 2))
        assertThat(
            AnswerEvaluator.evaluate(multi, AnswerEvaluator.Response(selected = setOf(0, 2))).correct
        ).isTrue()
        // 漏选判错
        assertThat(
            AnswerEvaluator.evaluate(multi, AnswerEvaluator.Response(selected = setOf(0))).correct
        ).isFalse()
        // 多选判错
        assertThat(
            AnswerEvaluator.evaluate(multi, AnswerEvaluator.Response(selected = setOf(0, 1, 2))).correct
        ).isFalse()

        val tf = card(CardType.TRUE_FALSE, listOf("正确", "错误"), listOf(0))
        assertThat(AnswerEvaluator.evaluate(tf, AnswerEvaluator.Response(selected = setOf(0))).correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(tf, AnswerEvaluator.Response(selected = setOf(1))).correct).isFalse()
    }

    // ---------------- 6. C10 代码实现：不由文本/选项判定 ----------------

    @Test
    fun `代码实现题不走文本比对`() {
        val c = Card(
            cardId = "T", kpId = "D2.1.1.001", domain = com.moyun.academy.core.model.Domain.D2,
            type = CardType.CODE_IMPL, question = "写 twoSum",
            options = listOf("function twoSum(){}"), correctOptionIndexes = listOf(0),
            codeTests = listOf(com.moyun.academy.core.model.CodeTestCase("t", "[]", "null")),
            explanation = "", difficulty = 1, mastery = 0f
        )
        // 抄参考答案原文不算对——结论只能由真实运行给出
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(text = "function twoSum(){}")).correct
        ).isFalse()
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(selected = setOf(0))).correct
        ).isFalse()
    }
}