package com.moyun.academy.core.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moyun.academy.MainActivity
import com.moyun.academy.R
import com.moyun.academy.core.data.PrefsStore
import com.moyun.academy.core.data.room.dao.LearningDao
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * 每日复习提醒（P3 学习闭环）。
 *
 * 设计取舍：
 *  - 只在「有到期卡」时提醒，避免无脑推送把用户推走；
 *  - 默认开、可一键关；关闭同时取消已排队任务（不留后台闹钟）；
 *  - 用 WorkManager 周期任务而非精确闹钟：允许系统延迟几分钟，不需要 SCHEDULE_EXACT_ALARM 权限。
 */
class ReviewReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(applicationContext, ReminderEntryPoint::class.java)
        val prefs = entry.prefsStore().prefs.value
        if (!prefs.reminderEnabled) return Result.success()

        // 与首页「待复习」同口径：学过且所属知识点已解锁的到期卡。
        // 从前的写法把全库新卡都算成到期，首装第二天就会推「今日有一千多张卡片待复习」。
        val due = runCatching {
            entry.learningDao().reviewDueCount(
                System.currentTimeMillis(),
                com.moyun.academy.core.domain.QuestionConfig.Default.unlockMasteryThreshold
            )
        }.getOrDefault(0)
        if (due <= 0) return Result.success()

        showNotification(applicationContext, due)
        return Result.success()
    }

    private fun showNotification(context: Context, due: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    ReminderScheduler.CHANNEL_ID, "每日复习提醒",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "有到期卡片时提醒复习" }
            )
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("今日有 $due 张卡片待复习")
            .setContentText("按遗忘曲线安排：此时复习效率最高，点此开始。")
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        manager.notify(ReminderScheduler.NOTIFICATION_ID, notification)
    }
}

/** Worker 拿依赖的入口（不改造 Application 的 WorkerFactory，降低侵入）。 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderEntryPoint {
    fun prefsStore(): PrefsStore
    fun learningDao(): LearningDao
}
