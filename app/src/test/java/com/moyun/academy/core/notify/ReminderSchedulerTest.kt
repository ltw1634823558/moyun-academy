package com.moyun.academy.core.notify

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Calendar

/** 复习提醒排期计算（P3）：纯函数，不依赖 Android。 */
class ReminderSchedulerTest {

    private fun at(hour: Int, minute: Int = 0): Long {
        val c = Calendar.getInstance()
        c.set(2026, Calendar.NOVEMBER, 20, hour, minute, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    @Test
    fun `提醒时间在未来则当天触发`() {
        val delay = ReminderScheduler.initialDelayMs(20, at(10))
        assertThat(delay).isEqualTo(10 * 3600_000L)
    }

    @Test
    fun `提醒时间已过则顺延到明天`() {
        val delay = ReminderScheduler.initialDelayMs(20, at(21))
        assertThat(delay).isEqualTo(23 * 3600_000L)
    }

    @Test
    fun `恰好等于提醒时刻则顺延到明天`() {
        val delay = ReminderScheduler.initialDelayMs(20, at(20))
        assertThat(delay).isEqualTo(24 * 3600_000L)
    }

    @Test
    fun `小时越界会被夹取而不是抛异常`() {
        assertThat(ReminderScheduler.initialDelayMs(-3, at(10))).isGreaterThan(0L)
        assertThat(ReminderScheduler.initialDelayMs(99, at(10))).isGreaterThan(0L)
    }

    // ---------------- stepHour（P19-D 新增：设置页可改提醒时间） ----------------

    @Test
    fun `步进一小时内正常加减`() {
        assertThat(ReminderScheduler.stepHour(20, 1)).isEqualTo(21)
        assertThat(ReminderScheduler.stepHour(20, -1)).isEqualTo(19)
    }

    @Test
    fun `23 点再加一小时回到 0 点`() {
        assertThat(ReminderScheduler.stepHour(23, 1)).isEqualTo(0)
    }

    @Test
    fun `0 点再减一小时回到 23 点`() {
        assertThat(ReminderScheduler.stepHour(0, -1)).isEqualTo(23)
    }

    @Test
    fun `越界的输入先夹取再步进`() {
        // 25 夹到 23，再 +1 → 0
        assertThat(ReminderScheduler.stepHour(25, 1)).isEqualTo(0)
        // -5 夹到 0，再 -1 → 23
        assertThat(ReminderScheduler.stepHour(-5, -1)).isEqualTo(23)
    }

    @Test
    fun `大步进也落在 0 到 23 的合法区间`() {
        // 覆盖多个周期，结果必须始终合法
        (0 until 24).forEach { h ->
            listOf(-49, -24, -1, 0, 1, 24, 49).forEach { d ->
                val r = ReminderScheduler.stepHour(h, d)
                assertThat(r).isAtLeast(0)
                assertThat(r).isAtMost(23)
            }
        }
    }
}
