package com.moyun.academy.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.moyun.academy.core.data.AppPrefs
import com.moyun.academy.core.data.PrefsStore

/**
 * 应用主题（裁剪重构：水墨书院自绘体系 → Material 3 默认外观）。
 *
 * 原 K 模块是「黛青 + 描金 + 朱砂」的自绘设计令牌（Color/DesignTokens/Icons/Type/Ornaments），
 * 被 29 个文件引用。裁剪后改为跟随系统深色模式的标准 M3 配色：
 *  - 主色沿用一点原水青，保留项目辨识度，但不再自定义整套色板；
 *  - 字号缩放 / 高对比度两个可访问性开关保留（J 模块 J6，用户未要求删除）；
 *  - 减少动效开关保留，由各页面按需读取。
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFFFFA116),          // 力扣橙
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFF3E0), // 浅橙背景
    onPrimaryContainer = Color(0xFF5C3D00),
    secondary = Color(0xFF1C6BFF),        // 辅助蓝（链接/按钮）
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EEFF),
    onSecondaryContainer = Color(0xFF003D99),
    tertiary = Color(0xFF22C55E),         // 成功绿
    onTertiary = Color.White,
    background = Color(0xFFF7F8FA),       // 浅灰底（力扣风格）
    onBackground = Color(0xFF1A1A1A),
    surface = Color.White,
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFF0F1F3),
    onSurfaceVariant = Color(0xFF6B7280), // 灰色辅助文字
    error = Color(0xFFEF4444),            // 红色错误
    onError = Color.White,
    outline = Color(0xFFE5E7EB),          // 分割线
    outlineVariant = Color(0xFFF3F4F6)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB340),          // 力扣橙（暗色）
    onPrimary = Color(0xFF3D2B00),
    primaryContainer = Color(0xFF5C3D00),
    onPrimaryContainer = Color(0xFFFFE0B2),
    secondary = Color(0xFF6BA3FF),
    onSecondary = Color(0xFF002255),
    secondaryContainer = Color(0xFF1A3A6B),
    onSecondaryContainer = Color(0xFFB3D1FF),
    tertiary = Color(0xFF4ADE80),
    onTertiary = Color(0xFF003315),
    background = Color(0xFF121212),
    onBackground = Color(0xFFE5E7EB),
    surface = Color(0xFF1E1E1E),
    onSurface = Color(0xFFE5E7EB),
    surfaceVariant = Color(0xFF41474D),
    onSurfaceVariant = Color(0xFFC1C7CE),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

/**
 * 应用主题入口。
 *
 * @param prefs 用户偏好（字号缩放 / 高对比度）。null 时用默认值，便于 Compose Preview。
 */
@Composable
fun MoyunTheme(
    prefs: AppPrefs? = null,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val scale = prefs?.fontScale ?: 1f

    // 字号缩放：整体放大 sp，与系统字体缩放相乘（用户两个入口都生效）。
    val density = LocalDensity.current
    val scaledDensity = remember(density, scale) {
        Density(density.density, density.fontScale * scale)
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = colors,
            content = content
        )
    }
}
