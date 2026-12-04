package com.moyun.academy.core.domain

import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P14：学习诊断引擎单测（纯 JVM，全部基于真实逐题作答事实）。 */
class DiagnosisEngineTest {

    private fun fact(
        correct: Boolean,
        domain: Domain = Domain.D3,
        type: CardType = CardType.SINGLE_CHOICE,
        at: Long = 0L,
        id: String = "c$at"
    ) = DiagnosisEngine.AnswerFact(id, correct, domain, type, at)

    /** 生成 count 题，其中前 correct 题答对；时间戳从 startAt 递增（越大越新）。 */
    private fun block(
        count: Int, correct: Int,
        domain: Domain = Domain.D3,
        type: CardType = CardType.SINGLE_CHOICE,
        startAt: Long = 0L
    ) = (0 until count).map { i -> fact(i < correct, domain, type, startAt + i) }

    @Test
    fun `empty answers yield no stats and no recommendation`() {
        val r = DiagnosisEngine.evaluate(emptyList(), emptyList())
        assertTrue(r.domainStats.isEmpty())
        assertTrue(r.typeStats.isEmpty())
        assertEquals(DiagnosisEngine.Trend.INSUFFICIENT, r.trend)
        assertNull(r.recommendation)
        assertEquals(0f, r.overallRate, 0.001f)
        assertTrue(r.headline.contains("还没有作答记录"))
    }

    @Test
    fun `domain accuracy uses real answers sorted weakest first`() {
        val answers = block(3, 2, Domain.D3) + block(3, 1, Domain.D6, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(2, r.domainStats.size)
        assertEquals(Domain.D6, r.domainStats[0].domain)
        assertEquals(1, r.domainStats[0].correct)
        assertEquals(3, r.domainStats[0].total)
        assertEquals(Domain.D3, r.domainStats[1].domain)
        assertEquals(2, r.domainStats[1].correct)
    }

    @Test
    fun `type accuracy uses real answers`() {
        val answers = block(3, 1, type = CardType.SINGLE_CHOICE) +
            block(3, 3, type = CardType.TRUE_FALSE, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(2, r.typeStats.size)
        assertEquals(CardType.SINGLE_CHOICE, r.typeStats[0].type)
        assertEquals(1, r.typeStats[0].correct)
        assertEquals(CardType.TRUE_FALSE, r.typeStats[1].type)
        assertEquals(3, r.typeStats[1].correct)
    }

    @Test
    fun `groups below minimum samples are excluded`() {
        val answers = block(2, 0, Domain.D3) + block(4, 4, Domain.D6, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(1, r.domainStats.size)
        assertEquals(Domain.D6, r.domainStats[0].domain)
    }

    @Test
    fun `weak domain outranks weak type in recommendation`() {
        val answers = block(4, 1, Domain.D3, CardType.SINGLE_CHOICE)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(DiagnosisEngine.Action.WEAK_KP, r.recommendation?.action)
        assertEquals(Domain.D3, r.recommendation?.domain)
        assertNull(r.recommendation?.type)
        assertTrue(r.headline.contains("计算机基础"))
    }

    @Test
    fun `weak type recommended when no domain is below threshold`() {
        // 领域整体 5/8=62.5% 达标，但排序题型 1/4=25% 薄弱 → 应推荐题型专练
        val answers = block(4, 4, Domain.D3, CardType.SINGLE_CHOICE) +
            block(4, 1, Domain.D3, CardType.ORDERING, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(DiagnosisEngine.Action.BY_TYPE, r.recommendation?.action)
        assertEquals(CardType.ORDERING, r.recommendation?.type)
        assertNull(r.recommendation?.domain)
        assertTrue(r.headline.contains("排序"))
    }

    @Test
    fun `weak kp mastery is the fallback recommendation`() {
        val answers = block(4, 4, Domain.D3, CardType.SINGLE_CHOICE)
        val kps = listOf(DiagnosisEngine.KpFact("k1", Domain.D3, 0.2f, "操作系统"))
        val r = DiagnosisEngine.evaluate(answers, kps)
        assertEquals(DiagnosisEngine.Action.WEAK_KP, r.recommendation?.action)
        assertNull(r.recommendation?.domain)
        assertEquals(1, r.weakKps.size)
        assertTrue(r.headline.contains("掌握度"))
    }

    @Test
    fun `healthy learner gets no recommendation`() {
        val answers = block(4, 4, Domain.D3, CardType.SINGLE_CHOICE) +
            block(4, 4, Domain.D6, CardType.TRUE_FALSE, startAt = 100)
        val kps = listOf(DiagnosisEngine.KpFact("k1", Domain.D3, 0.9f))
        val r = DiagnosisEngine.evaluate(answers, kps)
        assertNull(r.recommendation)
        assertTrue(r.headline.contains("暂无明显短板"))
    }

    @Test
    fun `trend up when recent ten beat previous ten`() {
        val answers = block(10, 0, startAt = 0) + block(10, 10, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(DiagnosisEngine.Trend.UP, r.trend)
        assertEquals(1f, r.recentRate, 0.001f)
        assertEquals(0f, r.baselineRate, 0.001f)
        assertEquals(1f, r.delta, 0.001f)
    }

    @Test
    fun `trend down when recent ten worse than previous ten`() {
        val answers = block(10, 10, startAt = 0) + block(10, 0, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(DiagnosisEngine.Trend.DOWN, r.trend)
        assertEquals(0f, r.recentRate, 0.001f)
        assertEquals(-1f, r.delta, 0.001f)
    }

    @Test
    fun `trend flat within epsilon`() {
        val answers = block(10, 8, startAt = 0) + block(10, 8, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(DiagnosisEngine.Trend.FLAT, r.trend)
        assertEquals(0f, r.delta, 0.001f)
    }

    @Test
    fun `trend insufficient when baseline window empty`() {
        val r = DiagnosisEngine.evaluate(block(5, 5), emptyList())
        assertEquals(DiagnosisEngine.Trend.INSUFFICIENT, r.trend)
    }

    @Test
    fun `trend uses answeredAt not input order`() {
        val recent = block(10, 10, startAt = 1000)
        val old = block(10, 0, startAt = 0)
        val r = DiagnosisEngine.evaluate(recent + old, emptyList()) // 新题在前、旧题在后
        assertEquals(DiagnosisEngine.Trend.UP, r.trend)
        assertEquals(1f, r.recentRate, 0.001f)
    }

    @Test
    fun `equal rates sort stably by domain code`() {
        val answers = block(3, 2, Domain.D6, startAt = 0) + block(3, 2, Domain.D3, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(Domain.D3, r.domainStats[0].domain)
        assertEquals(Domain.D6, r.domainStats[1].domain)
    }

    @Test
    fun `trend down headline 不显示负号`() {
        // 旧实现把带符号的 delta 直接塞进「下降」句子，显示成「下降 -40%」
        val answers = block(10, 10, startAt = 0) + block(10, 6, startAt = 100)
        val r = DiagnosisEngine.evaluate(answers, emptyList())
        assertEquals(DiagnosisEngine.Trend.DOWN, r.trend)
        assertFalse(r.headline.contains("下降 -"))
    }

    @Test
    fun `type label maps all ten card types`() {
        assertEquals("单选", DiagnosisEngine.typeLabel(CardType.SINGLE_CHOICE))
        assertEquals("多选", DiagnosisEngine.typeLabel(CardType.MULTIPLE_CHOICE))
        assertEquals("判断", DiagnosisEngine.typeLabel(CardType.TRUE_FALSE))
        assertEquals("填空", DiagnosisEngine.typeLabel(CardType.FILL_BLANK))
        assertEquals("匹配", DiagnosisEngine.typeLabel(CardType.MATCHING))
        assertEquals("排序", DiagnosisEngine.typeLabel(CardType.ORDERING))
        assertEquals("代码填空", DiagnosisEngine.typeLabel(CardType.CODE_FILL))
        assertEquals("代码输出", DiagnosisEngine.typeLabel(CardType.CODE_OUTPUT))
        assertEquals("情景分析", DiagnosisEngine.typeLabel(CardType.SCENARIO))
        assertEquals("代码实现", DiagnosisEngine.typeLabel(CardType.CODE_IMPL))
    }
}
