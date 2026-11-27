package com.moyun.academy.core.domain

import com.moyun.academy.core.usecase.GetHabitUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** P15：研习台账习惯引擎单测（纯 JVM，无 Android 依赖）。 */
class HabitEngineTest {

    // 固定 epochDay：选一个真实周一（2023-08-07），保证网格起点可预测
    private val monday: Long = LocalDate.of(2023, 8, 7).toEpochDay()
    private val today = monday + 3L // 周四

    private fun day(offset: Long, count: Int = 1) = HabitDay(today + offset, count)

    @Test
    fun `empty input yields zero stats but full grid`() {
        val r = HabitEngine.evaluate(emptyList(), today)
        assertEquals(HabitEngine.DEFAULT_WEEKS * 7, r.cells.size)
        assertEquals(0, r.currentStreak)
        assertEquals(0, r.longestStreak)
        assertEquals(0, r.activeDays)
        assertEquals(0, r.totalAnswers)
        assertEquals(0, r.peakDayCount)
        assertEquals(0, r.todayCount)
        assertTrue(r.cells.none { it.isToday == false && it.epochDay == today })
        assertEquals(1, r.cells.count { it.isToday })
    }

    @Test
    fun `single answer today gives streak one`() {
        val r = HabitEngine.evaluate(listOf(day(0)), today)
        assertEquals(1, r.currentStreak)
        assertEquals(1, r.longestStreak)
        assertEquals(1, r.todayCount)
        assertEquals(1, r.activeDays)
        assertEquals(1, r.totalAnswers)
    }

    @Test
    fun `yesterday answered but not today keeps streak alive`() {
        val r = HabitEngine.evaluate(listOf(day(-1)), today)
        assertEquals(1, r.currentStreak) // 今天未作答不算断签
        assertEquals(0, r.todayCount)
        assertEquals(1, r.longestStreak)
    }

    @Test
    fun `two days ago with no yesterday breaks streak`() {
        val r = HabitEngine.evaluate(listOf(day(-2), day(-3)), today)
        assertEquals(0, r.currentStreak)
        assertEquals(2, r.longestStreak)
    }

    @Test
    fun `consecutive five days counts back from today`() {
        val r = HabitEngine.evaluate((0L..4L).map { day(-it) }, today)
        assertEquals(5, r.currentStreak)
        assertEquals(5, r.longestStreak)
        assertEquals(1, r.todayCount)
        assertEquals(5, r.activeDays)
    }

    @Test
    fun `gap resets current but keeps longest of earlier run`() {
        // 今天+昨天 = 2；更早 5 天前有独立 4 连（day -5..-8）
        val days = (0L..1L).map { day(-it) } + (5L..8L).map { day(-it) }
        val r = HabitEngine.evaluate(days, today)
        assertEquals(2, r.currentStreak)
        assertEquals(4, r.longestStreak)
        assertEquals(6, r.activeDays)
    }

    @Test
    fun `duplicate same day merges counts and peak reflects it`() {
        val r = HabitEngine.evaluate(listOf(day(0, 3), day(0, 4), day(-1, 2)), today)
        assertEquals(7, r.todayCount)
        assertEquals(7, r.peakDayCount)
        assertEquals(9, r.totalAnswers)
        assertEquals(2, r.activeDays)
    }

    @Test
    fun `future days are ignored and cells marked inFuture with zero count`() {
        val r = HabitEngine.evaluate(listOf(day(0), day(3, 99)), today)
        assertEquals(1, r.currentStreak)
        assertEquals(1, r.totalAnswers) // 未来那天的 99 题不计
        val futureCells = r.cells.filter { it.inFuture }
        assertTrue(futureCells.isNotEmpty())
        assertTrue(futureCells.all { it.count == 0 })
        assertTrue(futureCells.all { !it.inWindow })
    }

    @Test
    fun `nonpositive counts are filtered as invalid`() {
        val r = HabitEngine.evaluate(
            listOf(day(0, 5), day(-1, 0), day(-2, -3)),
            today
        )
        assertEquals(1, r.currentStreak) // 昨天被过滤 → 从今天回溯一天即止
        assertEquals(5, r.totalAnswers)
        assertEquals(1, r.activeDays)
    }

    @Test
    fun `weeks nonpositive falls back to default`() {
        val r = HabitEngine.evaluate(emptyList(), today, weeks = 0)
        assertEquals(HabitEngine.DEFAULT_WEEKS, r.weeks)
        assertEquals(HabitEngine.DEFAULT_WEEKS * 7, r.cells.size)
        val r2 = HabitEngine.evaluate(emptyList(), today, weeks = -5)
        assertEquals(HabitEngine.DEFAULT_WEEKS, r2.weeks)
    }

    @Test
    fun `custom weeks sets grid size and window`() {
        val r = HabitEngine.evaluate(listOf(day(0), day(-20)), today, weeks = 2)
        assertEquals(2, r.weeks)
        assertEquals(14, r.cells.size)
        // day -20 落在 2 周窗口外，不计入窗口统计，但历史最长仍认
        assertEquals(1, r.activeDays)
        assertEquals(1, r.totalAnswers)
        assertEquals(1, r.longestStreak)
    }

    @Test
    fun `window sums stay conserved across active days`() {
        val days = (0L..10L).map { day(-it, it.toInt() + 1) }
        val r = HabitEngine.evaluate(days, today, weeks = 3)
        assertEquals(r.cells.filter { it.inWindow && it.count > 0 }.sumOf { it.count }, r.totalAnswers)
        assertEquals(r.cells.count { it.inWindow && it.count > 0 }, r.activeDays)
        assertEquals(r.cells.filter { it.inWindow }.maxOf { it.count }, r.peakDayCount)
    }

    @Test
    fun `grid starts on monday of todays week`() {
        // today = monday+3(周四) → 网格首格应为 today-3 = 本周一
        val r = HabitEngine.evaluate(emptyList(), today, weeks = 1)
        assertEquals(today - 3L, r.cells.first().epochDay)
        assertEquals(today + 3L, r.cells.last().epochDay) // 本周日
        assertEquals(7, r.cells.size)
    }

    @Test
    fun `shuffled input is deterministic and identical to sorted`() {
        val days = (0L..6L).map { day(-it, 7 - it.toInt()) }
        val a = HabitEngine.evaluate(days, today)
        val b = HabitEngine.evaluate(days.shuffled(), today)
        assertEquals(a.currentStreak, b.currentStreak)
        assertEquals(a.longestStreak, b.longestStreak)
        assertEquals(a.totalAnswers, b.totalAnswers)
        assertEquals(a.cells, b.cells)
    }

    @Test
    fun `longest streak spans beyond window while current stays local`() {
        // 30 天前有 6 连（窗口外），今天 1 题
        val old = (30L..35L).map { day(-it) }
        val r = HabitEngine.evaluate(old + listOf(day(0)), today, weeks = 2)
        assertEquals(6, r.longestStreak)
        assertEquals(1, r.currentStreak)
        assertEquals(1, r.activeDays)
    }

    @Test
    fun `epochDay conversion is timezone aware at day boundary`() {
        val utc = ZoneId.of("UTC")
        val shanghai = ZoneId.of("Asia/Shanghai")
        // 2023-08-07T16:30Z：UTC 仍是 8-7，上海已是 8-8 00:30
        val instant = Instant.parse("2023-08-07T16:30:00Z")
        val ts = instant.toEpochMilli()
        val dayUtc = GetHabitUseCase.epochDayOf(ts, utc)
        val daySh = GetHabitUseCase.epochDayOf(ts, shanghai)
        assertEquals(1L, daySh - dayUtc)
    }
}
