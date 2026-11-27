package com.moyun.academy.core.domain

import com.moyun.academy.core.usecase.localDayStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** P13：复习负荷预测引擎单测（纯 JVM，无 Android 依赖）。 */
class ForecastEngineTest {

    private val today = 1_700_000_000_000L // 固定「今日零点」，保证可复现

    private fun entry(id: String, offsetDays: Long, lapses: Int = 0) =
        DueEntry(id, today + offsetDays * ForecastEngine.DAY_MS, lapses)

    @Test
    fun `empty input yields all-zero result`() {
        val r = ForecastEngine.evaluate(emptyList(), today)
        assertEquals(7, r.days.size)
        assertTrue(r.days.all { it.count == 0 })
        assertEquals(0, r.overdue)
        assertEquals(0, r.overdueNemesis)
        assertEquals(0, r.later)
        assertEquals(0, r.total)
        assertEquals(-1, r.peakOffset)
        assertEquals(0, r.peakCount)
    }

    @Test
    fun `overdue is counted separately not folded into today`() {
        val r = ForecastEngine.evaluate(
            listOf(entry("a", -1), entry("b", -30)), today
        )
        assertEquals(2, r.overdue)
        assertEquals(0, r.days[0].count)
        assertEquals(0, r.later)
    }

    @Test
    fun `overdue nemesis counted by lapses`() {
        val r = ForecastEngine.evaluate(
            listOf(entry("a", -1, lapses = 3), entry("b", -1, lapses = 0)), today
        )
        assertEquals(2, r.overdue)
        assertEquals(1, r.overdueNemesis)
    }

    @Test
    fun `today tomorrow and later buckets are exact at day boundary`() {
        val r = ForecastEngine.evaluate(
            listOf(
                DueEntry("t0", today),
                DueEntry("t0end", today + ForecastEngine.DAY_MS - 1),
                DueEntry("t1", today + ForecastEngine.DAY_MS),
                DueEntry("t3", today + 3 * ForecastEngine.DAY_MS)
            ), today
        )
        assertEquals(2, r.days[0].count) // 今零点 + 今日最后一毫秒都算今天
        assertEquals(1, r.days[1].count)
        assertEquals(1, r.days[3].count)
        assertEquals(0, r.days[2].count)
    }

    @Test
    fun `entries beyond window go to later`() {
        val r = ForecastEngine.evaluate(
            listOf(entry("edge", 6), entry("out1", 7), entry("out2", 8)), today
        )
        assertEquals(1, r.days[6].count)
        assertEquals(2, r.later)
    }

    @Test
    fun `negative and zero dueAt treated as overdue`() {
        val r = ForecastEngine.evaluate(
            listOf(
                DueEntry("neg", -100),
                DueEntry("zero", 0)
            ), today
        )
        assertEquals(2, r.overdue)
        assertEquals(0, r.days.sumOf { it.count })
    }

    @Test
    fun `non-positive day window falls back to default seven`() {
        assertEquals(7, ForecastEngine.evaluate(listOf(entry("a", 0)), today, 0).days.size)
        assertEquals(7, ForecastEngine.evaluate(listOf(entry("a", 0)), today, -3).days.size)
    }

    @Test
    fun `custom window is honored`() {
        val r = ForecastEngine.evaluate(listOf(entry("a", 5)), today, 3)
        assertEquals(3, r.days.size)
        assertEquals(1, r.later)
    }

    @Test
    fun `peak picks the day with most cards`() {
        val r = ForecastEngine.evaluate(
            listOf(entry("a", 1), entry("b", 4), entry("c", 4), entry("d", 4)), today
        )
        assertEquals(4, r.peakOffset)
        assertEquals(3, r.peakCount)
    }

    @Test
    fun `peak tie picks earliest day deterministically`() {
        val r = ForecastEngine.evaluate(
            listOf(entry("a", 1), entry("b", 1), entry("c", 3), entry("d", 3)), today
        )
        assertEquals(1, r.peakOffset)
        assertEquals(2, r.peakCount)
    }

    @Test
    fun `total is conserved across overdue days and later`() {
        val r = ForecastEngine.evaluate(
            listOf(entry("o", -1), entry("a", 0), entry("b", 2), entry("c", 9)), today
        )
        assertEquals(r.total, r.overdue + r.days.sumOf { it.count } + r.later)
        assertEquals(4, r.total)
    }

    @Test
    fun `same input yields same result`() {
        val entries = listOf(entry("a", 0), entry("b", 2), entry("c", -1))
        assertEquals(ForecastEngine.evaluate(entries, today), ForecastEngine.evaluate(entries, today))
    }

    @Test
    fun `duplicate card ids are counted individually`() {
        val r = ForecastEngine.evaluate(listOf(entry("same", 1), entry("same", 1)), today)
        assertEquals(2, r.days[1].count)
        assertEquals(2, r.total)
    }

    @Test
    fun `localDayStart normalizes to device local midnight`() {
        val cal = Calendar.getInstance().apply {
            timeInMillis = 1_700_000_000_123L
            set(Calendar.HOUR_OF_DAY, 15)
            set(Calendar.MINUTE, 42)
            set(Calendar.SECOND, 17)
            set(Calendar.MILLISECOND, 321)
        }
        val now = cal.timeInMillis
        val start = localDayStart(now)
        val c = Calendar.getInstance().apply { timeInMillis = start }
        assertEquals(0, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, c.get(Calendar.MINUTE))
        assertEquals(0, c.get(Calendar.SECOND))
        assertEquals(0, c.get(Calendar.MILLISECOND))
        assertTrue(start <= now)
        assertEquals(start, localDayStart(start + 60_000L)) // 同日不同时刻归同一桶
    }
}
