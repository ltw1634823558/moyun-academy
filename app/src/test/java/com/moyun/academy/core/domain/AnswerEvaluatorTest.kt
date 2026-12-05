package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import org.junit.Test

/** 多题型判分（P3）：单选/多选/判断/填空，含边界与容错。 */
class AnswerEvaluatorTest {

    private fun card(
        type: CardType,
        options: List<String> = listOf("A 选项", "B 选项", "C 选项", "D 选项"),
        correct: List<Int> = listOf(0)
    ) = Card(
        cardId = "c1", kpId = "D3.1.1.001", domain = Domain.D3, type = type,
        question = "题干", options = options, correctOptionIndexes = correct,
        explanation = "解析", difficulty = 2, mastery = 0.5f
    )

    // ---- 单选 ----

    @Test
    fun `单选选对与选错`() {
        val c = card(CardType.SINGLE_CHOICE, correct = listOf(1))
        assertThat(AnswerEvaluator.evaluate(c, setOf(1)).correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, setOf(0)).correct).isFalse()
        assertThat(AnswerEvaluator.evaluate(c, emptySet()).correct).isFalse()
    }

    // ---- 多选 ----

    @Test
    fun `多选必须完全一致才算对`() {
        val c = card(CardType.MULTIPLE_CHOICE, correct = listOf(0, 2))
        assertThat(AnswerEvaluator.evaluate(c, setOf(0, 2)).correct).isTrue()
        // 漏选
        assertThat(AnswerEvaluator.evaluate(c, setOf(0)).correct).isFalse()
        // 多选
        assertThat(AnswerEvaluator.evaluate(c, setOf(0, 1, 2)).correct).isFalse()
    }

    @Test
    fun `多选正确答案文本用斜杠拼接`() {
        val c = card(CardType.MULTIPLE_CHOICE, correct = listOf(0, 2))
        assertThat(AnswerEvaluator.correctTextOf(c)).isEqualTo("A 选项 / C 选项")
    }

    // ---- 判断 ----

    @Test
    fun `判断题按选项下标判定`() {
        val c = card(
            CardType.TRUE_FALSE,
            options = listOf("正确", "错误"),
            correct = listOf(1)
        )
        assertThat(AnswerEvaluator.evaluate(c, setOf(1)).correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, setOf(0)).correct).isFalse()
        assertThat(AnswerEvaluator.correctTextOf(c)).isEqualTo("错误")
    }

    // ---- 填空 ----

    @Test
    fun `填空忽略大小写空格与标点`() {
        val c = card(CardType.FILL_BLANK, options = listOf("O(log n)"), correct = listOf(0))
        assertThat(AnswerEvaluator.evaluate(c, text = "o(log n)").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = " O(log  n) ").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "Ｏ(log n)").correct).isTrue() // 全角
        assertThat(AnswerEvaluator.evaluate(c, text = "O(n)").correct).isFalse()
    }

    @Test
    fun `填空支持多个可接受答案`() {
        val c = card(CardType.FILL_BLANK, options = listOf("443/HTTPS 端口"), correct = listOf(0))
        assertThat(AnswerEvaluator.evaluate(c, text = "443").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "https端口").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "80").correct).isFalse()
    }

    @Test
    fun `空输入永远判错`() {
        val c = card(CardType.FILL_BLANK, options = listOf("443"), correct = listOf(0))
        assertThat(AnswerEvaluator.evaluate(c, text = "").correct).isFalse()
        assertThat(AnswerEvaluator.evaluate(c, text = "   ").correct).isFalse()
    }

    @Test
    fun `题型标签与是否需要文本输入`() {
        assertThat(AnswerEvaluator.typeLabel(CardType.MULTIPLE_CHOICE)).isEqualTo("多选")
        assertThat(AnswerEvaluator.needsTextInput(CardType.FILL_BLANK)).isTrue()
        assertThat(AnswerEvaluator.needsTextInput(CardType.SINGLE_CHOICE)).isFalse()
    }

    // ---- 代码/情景题（文本类） ----

    @Test
    fun `代码输出题按键名标准化比对`() {
        val c = card(CardType.CODE_OUTPUT, options = listOf("[2,4,6]"), correct = listOf(0))
        assertThat(AnswerEvaluator.evaluate(c, text = "[2, 4, 6]").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "[2,4,6]").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "[1,2,3]").correct).isFalse()
    }

    @Test
    fun `情景题支持多个要点写法`() {
        val c = card(
            CardType.SCENARIO,
            options = listOf("先看监控定位环节/先确认最近发布"),
            correct = listOf(0)
        )
        assertThat(AnswerEvaluator.evaluate(c, text = "先看监控定位环节").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "先确认最近发布").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "先重启服务").correct).isFalse()
    }

    @Test
    fun `括号内的斜杠不是分隔符 切出的片段不能是半截答案`() {
        // 内容库里真实出现过（D3-subjective-v1-C6）：见「/」就切会得到
        // 「…（应用」「数据库」「下游）」——完整首句判错、片段「数据库」反而判对。
        val reference = "先看监控定位是哪个环节变慢（应用/数据库/下游）/先确认最近是否有发布或配置变更"
        val c = card(CardType.SCENARIO, options = listOf(reference), correct = listOf(0))
        assertThat(AnswerEvaluator.splitAccepted(reference)).containsExactly(
            "先看监控定位是哪个环节变慢（应用/数据库/下游）", "先确认最近是否有发布或配置变更"
        ).inOrder()
        assertThat(AnswerEvaluator.evaluate(c, text = "先看监控定位是哪个环节变慢（应用/数据库/下游）").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "先确认最近是否有发布或配置变更").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "数据库").correct).isFalse()
    }

    @Test
    fun `参考答案整体也算一种写法`() {
        // 答案本身带斜杠时（如 TCP/IP），照抄整个参考答案必须判对
        val c = card(CardType.FILL_BLANK, options = listOf("TCP/IP"), correct = listOf(0))
        assertThat(AnswerEvaluator.evaluate(c, text = "TCP/IP").correct).isTrue()
        assertThat(AnswerEvaluator.acceptedAnswersOf("看监控/查监控"))
            .containsExactly("看监控/查监控", "看监控", "查监控")
    }

    @Test
    fun `文本类题型都允许自评`() {
        listOf(CardType.FILL_BLANK, CardType.CODE_FILL, CardType.CODE_OUTPUT, CardType.SCENARIO)
            .forEach { assertThat(AnswerEvaluator.supportsSelfAssessment(it)).isTrue() }
        listOf(CardType.SINGLE_CHOICE, CardType.MULTIPLE_CHOICE, CardType.TRUE_FALSE)
            .forEach { assertThat(AnswerEvaluator.supportsSelfAssessment(it)).isFalse() }
    }

    // ---- 作答决策优先级（P3） ----

    @Test
    fun `本地判对直接落库不调 AI`() {
        val d = AnswerFlow.decide(CardType.SCENARIO, localCorrect = true, aiEnabled = true, aiVerdict = false)
        assertThat(d).isEqualTo(AnswerFlow.Decision.Commit(true))
    }

    @Test
    fun `本地判错但有 AI 结论则以 AI 为准`() {
        val ok = AnswerFlow.decide(CardType.SCENARIO, localCorrect = false, aiEnabled = true, aiVerdict = true)
        assertThat(ok).isEqualTo(AnswerFlow.Decision.Commit(true, viaAi = true))

        val bad = AnswerFlow.decide(CardType.SCENARIO, localCorrect = false, aiEnabled = true, aiVerdict = false)
        assertThat(bad).isEqualTo(AnswerFlow.Decision.Commit(false, viaAi = true))
    }

    @Test
    fun `文本题 AI 不可用时降级自评`() {
        val off = AnswerFlow.decide(CardType.SCENARIO, localCorrect = false, aiEnabled = false)
        assertThat(off).isInstanceOf(AnswerFlow.Decision.AskSelfAssess::class.java)
        assertThat((off as AnswerFlow.Decision.AskSelfAssess).reason).contains("未开启")

        // AI 开启但调用失败（aiVerdict 为空）
        val failed = AnswerFlow.decide(CardType.SCENARIO, localCorrect = false, aiEnabled = true, aiVerdict = null)
        assertThat(failed).isInstanceOf(AnswerFlow.Decision.AskSelfAssess::class.java)
    }

    @Test
    fun `客观题永远不走自评`() {
        listOf(CardType.SINGLE_CHOICE, CardType.MULTIPLE_CHOICE, CardType.TRUE_FALSE).forEach { type ->
            val d = AnswerFlow.decide(type, localCorrect = false, aiEnabled = false)
            assertThat(d).isEqualTo(AnswerFlow.Decision.Commit(false))
        }
    }

    // ---- C5 匹配 / C6 排序（P3） ----

    private fun matchCard(pairs: List<List<Int>>, optionCount: Int = 6) = Card(
        cardId = "m1", kpId = "D3.8.1.001", domain = Domain.D3, type = CardType.MATCHING,
        question = "配对", options = (0 until optionCount).map { "选项$it" },
        correctOptionIndexes = listOf(0), explanation = "解析", difficulty = 2, mastery = 0.5f,
        matchPairs = pairs
    )

    @Test
    fun `匹配全部配对应判对`() {
        val c = matchCard(listOf(listOf(0, 3), listOf(1, 4), listOf(2, 5)))
        val ok = AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(pairs = mapOf(0 to 3, 1 to 4, 2 to 5)))
        assertThat(ok.correct).isTrue()
    }

    @Test
    fun `匹配有错配或未配完判错`() {
        val c = matchCard(listOf(listOf(0, 3), listOf(1, 4), listOf(2, 5)))
        // 错配
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(pairs = mapOf(0 to 4, 1 to 3, 2 to 5))).correct
        ).isFalse()
        // 未配完
        assertThat(
            AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(pairs = mapOf(0 to 3))).correct
        ).isFalse()
    }

    @Test
    fun `排序完全一致判对否则判错`() {
        val c = Card(
            cardId = "o1", kpId = "D3.8.4.001", domain = Domain.D3, type = CardType.ORDERING,
            question = "排序", options = listOf("SYN", "ACK", "SYN-ACK"),
            correctOptionIndexes = listOf(0), explanation = "解析", difficulty = 2, mastery = 0.5f,
            correctOrder = listOf(0, 2, 1)
        )
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(order = listOf(0, 2, 1))).correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(order = listOf(0, 1, 2))).correct).isFalse()
        // 空顺序（未操作）不算对
        assertThat(AnswerEvaluator.evaluate(c, AnswerEvaluator.Response(order = emptyList())).correct).isFalse()
    }

    @Test
    fun `匹配与排序都不允许自评`() {
        assertThat(AnswerEvaluator.supportsSelfAssessment(CardType.MATCHING)).isFalse()
        assertThat(AnswerEvaluator.supportsSelfAssessment(CardType.ORDERING)).isFalse()
    }

    @Test
    fun `标准答案文本可读`() {
        val m = matchCard(listOf(listOf(0, 3), listOf(1, 4)))
        assertThat(AnswerEvaluator.matchingTextOf(m)).contains("→")
        val o = Card(
            cardId = "o2", kpId = "k", domain = Domain.D3, type = CardType.ORDERING,
            question = "q", options = listOf("一", "二", "三"), correctOptionIndexes = listOf(0),
            explanation = "", difficulty = 1, mastery = 0f, correctOrder = listOf(2, 0, 1)
        )
        assertThat(AnswerEvaluator.orderingTextOf(o)).isEqualTo("三 → 一 → 二")
    }

    // ---- 回归：normalizeText 曾把运算符一起删掉 ----

    @Test
    fun `运算符参与判分 不同运算符不算同一个答案`() {
        val c = card(CardType.FILL_BLANK, options = listOf("O(V + E)"), correct = listOf(0))
        assertThat(AnswerEvaluator.evaluate(c, text = "O(V + E)").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = "O(V+E)").correct).isTrue() // 空白不影响
        // 旧实现会把 + 和 - 一起删掉，"O(V - E)" 也会被判对
        assertThat(AnswerEvaluator.evaluate(c, text = "O(V - E)").correct).isFalse()
    }

    @Test
    fun `参考答案是纯符号也能判分`() {
        val c = card(CardType.CODE_OUTPUT, options = listOf("<="), correct = listOf(0))
        assertThat(AnswerEvaluator.evaluate(c, text = "<=").correct).isTrue()
        assertThat(AnswerEvaluator.evaluate(c, text = ">=").correct).isFalse()
    }
}
