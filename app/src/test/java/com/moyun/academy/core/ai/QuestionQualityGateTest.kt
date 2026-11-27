package com.moyun.academy.core.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * P2-8/P2-9 输出解析与质量闸门：坏题必须被拦截（TC-P2-01/02/03 的本地可验证部分）。
 */
class QuestionQualityGateTest {

    private fun q(
        text: String = "冯·诺依曼体系结构的核心思想是存储程序吗？",
        options: List<String> = listOf("存储程序", "并行计算", "量子叠加", "分布式存储"),
        correct: Int = 0,
        explanation: String = "程序与数据统一存放于存储器，按序自动执行。",
        difficulty: Int = 2
    ) = GeneratedQuestion(text, options, correct, explanation, difficulty)

    // ---- 解析 ----

    @Test
    fun `解析被 Markdown 代码块包裹的 JSON`() {
        val reply = """
            好的，下面是题目：
            ```json
            {"questions":[{"question":"TCP 三次握手的首要目的是什么？","options":["同步序列号","加密数据","压缩报文","分配端口"],"correct_index":0,"explanation":"三次握手同步初始序列号并确认双方收发能力。","difficulty":3}]}
            ```
        """.trimIndent()
        val parsed = AiOutputParser.parseQuestions(reply)
        assertThat(parsed.isSuccess).isTrue()
        assertThat(parsed.getOrThrow()).hasSize(1)
        assertThat(parsed.getOrThrow().first().correctIndex).isEqualTo(0)
    }

    // TC-P2-01：非法 JSON 必须失败，不能产生半截题目
    @Test
    fun `非法 JSON 解析失败`() {
        assertThat(AiOutputParser.parseQuestions("这不是 JSON").isSuccess).isFalse()
        assertThat(AiOutputParser.parseQuestions("""{"questions":[{"question":}""").isSuccess).isFalse()
    }

    @Test
    fun `判定结果解析并夹取分数范围`() {
        val v = AiOutputParser.parseVerdict("""{"correct":true,"score":1.7,"reason":"语义等价"}""").getOrThrow()
        assertThat(v.correct).isTrue()
        assertThat(v.score).isEqualTo(1.0)
    }

    // ---- 质量闸门 ----

    @Test
    fun `合规题目通过`() {
        assertThat(QuestionQualityGate.rejectReason(q(), emptyList())).isNull()
    }

    @Test
    fun `选项数不是四被拦截`() {
        val reason = QuestionQualityGate.rejectReason(q(options = listOf("A", "B", "C")), emptyList())
        assertThat(reason).contains("选项数")
    }

    @Test
    fun `选项重复被拦截`() {
        val reason = QuestionQualityGate.rejectReason(
            q(options = listOf("同上", "同上", "不同", "另说")), emptyList()
        )
        assertThat(reason).contains("选项重复")
    }

    @Test
    fun `正确项越界被拦截`() {
        val reason = QuestionQualityGate.rejectReason(q(correct = 7), emptyList())
        assertThat(reason).contains("越界")
    }

    @Test
    fun `解析过短被拦截`() {
        val reason = QuestionQualityGate.rejectReason(q(explanation = "对"), emptyList())
        assertThat(reason).contains("解析过短")
    }

    // TC-P2-02：与已有题目高度相似必须拦截
    @Test
    fun `与已有题目高度相似被拦截`() {
        val existing = listOf("冯·诺依曼体系结构的核心思想是什么？")
        val reason = QuestionQualityGate.rejectReason(
            q(text = "冯·诺依曼体系结构的核心思想是存储程序吗？"), existing
        )
        assertThat(reason).contains("高度相似")
    }

    @Test
    fun `同一批内近似题只保留一条`() {
        val batch = listOf(
            q(text = "TCP 三次握手的首要目的是什么？"),
            q(text = "TCP 三次握手的首要目的是什么"),
            q(text = "HTTPS 中对称密钥是如何协商的？")
        )
        val outcome = QuestionQualityGate.filter(batch, emptyList())
        assertThat(outcome.accepted).hasSize(2)
        assertThat(outcome.rejected).hasSize(1)
    }

    @Test
    fun `相似度对完全无关的文本接近零`() {
        val sim = QuestionQualityGate.similarity("TCP 三次握手", "数据库事务的 ACID 特性")
        assertThat(sim).isLessThan(0.1f)
    }
}
