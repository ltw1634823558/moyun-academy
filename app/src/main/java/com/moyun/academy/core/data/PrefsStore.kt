package com.moyun.academy.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** 外观模式：浅色 / 深色 / 跟随系统。 */
enum class ThemeMode {
    LIGHT, DARK, SYSTEM;

    companion object {
        /** 脏数据不崩：认不出就跟随系统。 */
        fun fromStored(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

/** 阅读与画面偏好（P2-1 / P2-14）。 */
data class AppPrefs(
    val fontScale: Float = 1f,        // 0.9 / 1.0 / 1.15 / 1.3
    val reduceMotion: Boolean = false, // 关动效：飘字、过渡直接切换
    val highContrast: Boolean = false, // 高对比：正文更黑、描边更重
    val reminderEnabled: Boolean = true, // 每日复习提醒（默认开，可关）
    val reminderHour: Int = 20,         // 提醒时间（24 小时制）
    val dailyGoal: Int = 20,            // 每日答题目标（0=不限）
    val themeMode: ThemeMode = ThemeMode.SYSTEM // 外观：浅色 / 深色 / 跟随系统
) {
    companion object {
        val FONT_SCALES = listOf(0.9f, 1.0f, 1.15f, 1.3f)
    }
}

/**
 * 本地偏好存储（SharedPreferences + StateFlow）。
 * 用 StateFlow 而非 DataStore：设置项少、要求同步读取即可生效，避免额外依赖与迁移。
 */
@Singleton
class PrefsStore @Inject constructor(@ApplicationContext context: Context) {

    private val sp = context.getSharedPreferences("moyun_prefs", Context.MODE_PRIVATE)

    private val _prefs = MutableStateFlow(
        AppPrefs(
            fontScale = sp.getFloat(KEY_FONT_SCALE, 1f).coerceIn(0.8f, 1.5f),
            reduceMotion = sp.getBoolean(KEY_REDUCE_MOTION, false),
            highContrast = sp.getBoolean(KEY_HIGH_CONTRAST, false),
            reminderEnabled = sp.getBoolean(KEY_REMINDER, true),
            reminderHour = sp.getInt(KEY_REMINDER_HOUR, 20),
            dailyGoal = sp.getInt(KEY_DAILY_GOAL, 20),
            themeMode = ThemeMode.fromStored(sp.getString(KEY_THEME_MODE, null))
        )
    )
    val prefs: StateFlow<AppPrefs> = _prefs.asStateFlow()

    fun setFontScale(scale: Float) {
        val v = scale.coerceIn(0.8f, 1.5f)
        sp.edit().putFloat(KEY_FONT_SCALE, v).apply()
        _prefs.value = _prefs.value.copy(fontScale = v)
    }

    fun setReduceMotion(enabled: Boolean) {
        sp.edit().putBoolean(KEY_REDUCE_MOTION, enabled).apply()
        _prefs.value = _prefs.value.copy(reduceMotion = enabled)
    }

    fun setHighContrast(enabled: Boolean) {
        sp.edit().putBoolean(KEY_HIGH_CONTRAST, enabled).apply()
        _prefs.value = _prefs.value.copy(highContrast = enabled)
    }

    fun setThemeMode(mode: ThemeMode) {
        sp.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _prefs.value = _prefs.value.copy(themeMode = mode)
    }

    fun setReminderEnabled(enabled: Boolean) {
        sp.edit().putBoolean(KEY_REMINDER, enabled).apply()
        _prefs.value = _prefs.value.copy(reminderEnabled = enabled)
    }

    fun setReminderHour(hour: Int) {
        val h = hour.coerceIn(0, 23)
        sp.edit().putInt(KEY_REMINDER_HOUR, h).apply()
        _prefs.value = _prefs.value.copy(reminderHour = h)
    }

    fun setDailyGoal(goal: Int) {
        val g = goal.coerceIn(0, 500)
        sp.edit().putInt(KEY_DAILY_GOAL, g).apply()
        _prefs.value = _prefs.value.copy(dailyGoal = g)
    }

    private companion object {
        const val KEY_FONT_SCALE = "font_scale"
        const val KEY_REDUCE_MOTION = "reduce_motion"
        const val KEY_HIGH_CONTRAST = "high_contrast"
        const val KEY_REMINDER = "reminder_enabled"
        const val KEY_REMINDER_HOUR = "reminder_hour"
        const val KEY_DAILY_GOAL = "daily_goal"
        const val KEY_THEME_MODE = "theme_mode"
    }
}
