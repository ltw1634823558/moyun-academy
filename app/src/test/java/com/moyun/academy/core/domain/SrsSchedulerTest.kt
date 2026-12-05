package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.SrsState
import org.junit.Test

/** SRS 调度器单测（17.1）：grade 边界、ease 上下限、interval 单调性、due_date 计算。 */
class SrsSchedulerTest {

    private val scheduler = SrsScheduler(SrsConfig.Default)
    private val now = 1_700_000_000_000L

    @Test
    fun `grade小于3重置重复与间隔并增加lapses`() {
        val state = SrsState("c1", repetitions = 3, intervalDays = 10, easeFactor = 2.5f, lapses = 1)
        val next = scheduler.schedule(state, 0, now)
        assertThat(next.repetitions).isEqualTo(0)
        assertThat(next.intervalDays).isEqualTo(1)
        assertThat(next.easeFactor).isEqualTo(2.3f)
        assertThat(next.lapses).isEqualTo(2)
        assertThat(next.dueAt).isEqualTo(now + SrsScheduler.DAY_MS)
    }

    @Test
    fun `grade大于等于3按重复次数递增间隔`() {
        var s = SrsState("c1")
        s = scheduler.schedule(s, 5, now)          // rep=1 → 1天
        assertThat(s.intervalDays).isEqualTo(1)
        s = scheduler.schedule(s, 4, now)          // rep=2 → 6天
        assertThat(s.intervalDays).isEqualTo(6)
        val prev = s.intervalDays
        s = scheduler.schedule(s, 3, now)          // rep=3 → 6*ease > 6
        assertThat(s.intervalDays).isGreaterThan(prev)
        assertThat(s.repetitions).isEqualTo(3)
    }

    @Test
    fun `ease有上下限`() {
        var low = SrsState("c1", easeFactor = 1.35f)
        repeat(5) { low = scheduler.schedule(low, 0, now) }
        assertThat(low.easeFactor).isEqualTo(1.3f) // 下限

        var high = SrsState("c1", easeFactor = 2.95f)
        repeat(5) { high = scheduler.schedule(high, 5, now) }
        assertThat(high.easeFactor).isEqualTo(3.0f) // 上限
    }

    @Test
    fun `interval单调性`() {
        var s = SrsState("c1")
        var last = 0
        repeat(6) {
            s = scheduler.schedule(s, 5, now)
            assertThat(s.intervalDays).isAtLeast(last)
            last = s.intervalDays
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `grade越界抛异常`() {
        scheduler.schedule(SrsState("c1"), 6, now)
    }

    // ---- lapses 清零：错题本自动项靠它移出 ----

    @Test
    fun `答错后连续答对两次 lapses 清零`() {
        var s = SrsState("c1", repetitions = 3, intervalDays = 10)
        s = scheduler.schedule(s, 1, now)              // 答错：lapses +1
        assertThat(s.lapses).isEqualTo(1)
        s = scheduler.schedule(s, 4, now + SrsScheduler.DAY_MS)   // 第一次答对：仍留在错题本里
        assertThat(s.repetitions).isEqualTo(1)
        assertThat(s.lapses).isEqualTo(1)
        s = scheduler.schedule(s, 4, now + 2 * SrsScheduler.DAY_MS) // 第二次答对：移出
        assertThat(s.repetitions).isEqualTo(2)
        assertThat(s.lapses).isEqualTo(0)
    }

    @Test
    fun `清零途中又答错则重新计数`() {
        var s = SrsState("c1")
        s = scheduler.schedule(s, 1, now)
        s = scheduler.schedule(s, 4, now)
        s = scheduler.schedule(s, 1, now)              // 又答错：lapses 累加、repetitions 归零
        assertThat(s.lapses).isEqualTo(2)
        assertThat(s.repetitions).isEqualTo(0)
        s = scheduler.schedule(s, 4, now)
        assertThat(s.lapses).isEqualTo(2)
        s = scheduler.schedule(s, 4, now)
        assertThat(s.lapses).isEqualTo(0)
    }

    @Test
    fun `从没答错过的卡 lapses 始终为 0`() {
        var s = SrsState("c1")
        repeat(5) { s = scheduler.schedule(s, 5, now) }
        assertThat(s.lapses).isEqualTo(0)
    }
}
