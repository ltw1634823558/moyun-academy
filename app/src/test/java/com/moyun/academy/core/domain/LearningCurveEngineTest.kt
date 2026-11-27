package com.moyun.academy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** P37 学习曲线：按周分桶、空档、样本门槛与趋势判定（纯 JVM）。 */
class LearningCurveEngineTest {

    // 真实周一，保证「周一起算」的边界可预测
    private val monday = LocalDate.of(2023, 8, 7).toEpochDay()
    private val today = monday + 3L // 周四

    private fun a(day: Long, correct: Boolean) = LearningCurveEngine.Answer(day, correct)

    @Test
    fun `empty input yields full grid of gaps without fake zeros`() {
        val r = LearningCurveEngine.evaluate(emptyList(), today)
        assertEquals(LearningCurveEngine.DEFAULT_WEEKS, r.points.size)
        assertTrue(r.points.all { it.rate == null && it.total == 0 && !it.reliable })
        assertEquals(0, r.totalAnswers)
        assertEquals(0f, r.overallRate, 0f)
        assertEquals(LearningCurveEngine.Trend.INSUFFICIENT, r.trend)
        assertTrue(r.headline.contains("还没有作答记录"))
        assertTrue(r.points.last().isCurrent)
        assertEquals(monday, r.points.last().startEpochDay)
    }

    @Test
    fun `answers are bucketed by Monday-start calendar weeks`() {
        // span=3 → 起点 monday-14；三周分别为 [-14,-8] / [-7,-1] / [0,+6]
        val r = LearningCurveEngine.evaluate(
            listOf(a(monday - 14, true), a(monday - 7, false), a(monday - 1, true), a(monday, true)),
            today,
            weeks = 3
        )
        assertEquals(3, r.points.size)
        assertEquals(monday - 14, r.points[0].startEpochDay)
        assertEquals(1, r.points[0].correct)
        assertEquals(1, r.points[0].total)
        assertEquals(2, r.points[1].total)
        assertEquals(1, r.points[1].correct)
        assertEquals(1, r.points[2].total)
        assertEquals(1, r.points[2].correct)
        assertEquals(4, r.totalAnswers)
    }

    @Test
    fun `no answer week stays null instead of becoming zero percent`() {
        val r = LearningCurveEngine.evaluate(
            listOf(a(monday, true), a(monday - 8, true)),
            today,
            weeks = 3
        )
        assertNull(r.points[1].rate)
        assertEquals(0, r.points[1].total)
        assertFalse(r.points[1].reliable)
        assertEquals(1f, r.points[0].rate!!, 0f)
        assertEquals(1f, r.points[2].rate!!, 0f)
    }

    @Test
    fun `below-threshold week is drawn but never drives trend`() {
        val r = LearningCurveEngine.evaluate(
            listOf(a(monday - 7, true), a(monday, true), a(monday, false)),
            today,
            weeks = 2
        )
        assertEquals(1, r.points[0].total)
        assertFalse(r.points[0].reliable)
        assertEquals(2, r.points[1].total)
        assertFalse(r.points[1].reliable)
        assertEquals(LearningCurveEngine.Trend.INSUFFICIENT, r.trend)
        assertTrue(r.headline.contains("相邻两周"))
    }

    @Test
    fun `two adjacent reliable weeks rising produces UP with delta`() {
        val r = LearningCurveEngine.evaluate(
            listOf(
                a(monday - 7, true), a(monday - 6, false), a(monday - 5, false),
                a(monday, true), a(monday + 1, true), a(monday + 2, true)
            ),
            today,
            weeks = 2
        )
        assertTrue(r.points[0].reliable)
        assertTrue(r.points[1].reliable)
        assertEquals(LearningCurveEngine.Trend.UP, r.trend)
        assertEquals(2f / 3f, r.delta, 0.0001f)
        assertTrue(r.headline.contains("提升"))
    }

    @Test
    fun `two adjacent reliable weeks falling produces DOWN`() {
        val r = LearningCurveEngine.evaluate(
            listOf(
                a(monday - 7, true), a(monday - 6, true), a(monday - 5, true),
                a(monday, true), a(monday + 1, false), a(monday + 2, false)
            ),
            today,
            weeks = 2
        )
        assertEquals(LearningCurveEngine.Trend.DOWN, r.trend)
        assertEquals(-2f / 3f, r.delta, 0.0001f)
        assertTrue(r.headline.contains("下降"))
    }

    @Test
    fun `difference within epsilon is FLAT`() {
        val r = LearningCurveEngine.evaluate(
            listOf(
                a(monday - 7, true), a(monday - 6, false), a(monday - 5, false), a(monday - 4, false),
                a(monday, true), a(monday + 1, false), a(monday + 2, false), a(monday + 3, false)
            ),
            today,
            weeks = 2
        )
        assertEquals(0.25f, r.points[0].rate!!, 0f)
        assertEquals(0.25f, r.points[1].rate!!, 0f)
        assertEquals(LearningCurveEngine.Trend.FLAT, r.trend)
        assertTrue(r.headline.contains("持平"))
    }

    @Test
    fun `gap between reliable weeks does not fake continuity`() {
        val r = LearningCurveEngine.evaluate(
            listOf(
                a(monday - 14, true), a(monday - 13, true), a(monday - 12, true),
                // 中间整周空白
                a(monday, false), a(monday + 1, false), a(monday + 2, false)
            ),
            today,
            weeks = 3
        )
        assertEquals(2, r.reliableWeeks)
        assertEquals(LearningCurveEngine.Trend.INSUFFICIENT, r.trend)
        assertEquals(0f, r.delta, 0f)
    }

    @Test
    fun `out of window and future answers are ignored in both points and overall`() {
        val r = LearningCurveEngine.evaluate(
            listOf(
                a(monday - 21, true),   // 早于窗口
                a(monday + 4, true),    // 未来日（今天周四）
                a(monday - 1, true), a(monday, false)
            ),
            today,
            weeks = 2
        )
        assertEquals(2, r.points.size)
        assertEquals(1, r.points[0].total) // 上周日
        assertEquals(1, r.points[1].total) // 本周一；monday+4 是未来日，被忽略
        assertEquals(2, r.totalAnswers)
        assertEquals(0.5f, r.overallRate, 0f)
    }

    @Test
    fun `invalid weeks and minSamples fall back to constants`() {
        val r = LearningCurveEngine.evaluate(listOf(a(monday, true)), today, weeks = 0, minSamples = -1)
        assertEquals(LearningCurveEngine.DEFAULT_WEEKS, r.weeks)
        assertEquals(LearningCurveEngine.MIN_SAMPLES_PER_BUCKET, r.minSamples)
    }

    @Test
    fun `latestReliable skips empty recent weeks`() {
        val r = LearningCurveEngine.evaluate(
            listOf(
                a(monday - 7, true), a(monday - 6, true), a(monday - 5, true),
                a(monday - 14, false), a(monday - 13, false), a(monday - 12, false)
            ),
            today,
            weeks = 3
        )
        assertEquals(monday - 7, r.latestReliable?.startEpochDay)
    }
}
