package com.moyun.academy.core.notify

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** 复习提醒的排期/取消（P3）。 */
@Singleton
class ReminderScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    /**
     * 排一次每日提醒。
     *
     * 用 CANCEL_AND_REENQUEUE 而不是 UPDATE：UPDATE 会保留上一版的排期起点，
     * 用户把提醒从 20 点改到 9 点之后，当天 20 点照样响、9 点要到第二天才生效。
     * 重排后首触时间始终按 [initialDelayMs] 重算。
     */
    fun schedule(hour: Int, now: Long = System.currentTimeMillis()) {
        val request = PeriodicWorkRequestBuilder<ReviewReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(initialDelayMs(hour, now), TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder().setRequiresBatteryNotLow(true).build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request
        )
    }

    fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    /** 同步开关状态：开启则排期，关闭则取消。 */
    fun apply(enabled: Boolean, hour: Int) {
        if (enabled) schedule(hour) else cancel()
    }

    /**
     * 队列里没有活的提醒任务时才排期（冷启动对账用）。
     *
     * 重装 / 换机恢复后偏好还在、WorkManager 的队列却是空的；补上这一个缺口就够了。
     * 已有任务时什么都不做——每次冷启动都重排会把正在执行的提醒任务取消掉。
     * 改提醒时间不走这里，走 [schedule]。
     */
    suspend fun scheduleIfMissing(hour: Int) {
        val alive = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow(WORK_NAME)
            .first()
            .any { !it.state.isFinished }
        if (!alive) schedule(hour)
    }

    companion object {
        const val WORK_NAME = "review_reminder_daily"
        const val CHANNEL_ID = "review_reminder"
        const val NOTIFICATION_ID = 1001

        /** 距离下一个 hour:00 的毫秒数（纯函数，便于单测）。 */
        fun initialDelayMs(hour: Int, now: Long): Long {
            val c = Calendar.getInstance()
            c.timeInMillis = now
            c.set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_YEAR, 1)
            return c.timeInMillis - now
        }

        /**
         * 提醒时间步进（P19-D，纯函数便于单测）。
         * 在 0..23 内**循环**移动：23 点再加 1 回到 0 点，0 点再减 1 回到 23 点。
         * 用循环而非夹取，是因为「时间」的心理模型是环形的；夹取会让用户在 23 点按 + 时毫无反应。
         */
        fun stepHour(hour: Int, delta: Int): Int {
            val base = hour.coerceIn(0, 23)
            return ((base + delta) % 24 + 24) % 24
        }
    }
}
