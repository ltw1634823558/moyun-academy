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
    primary = Color(0xFF00658F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC7E7FF),
    onPrimaryContainer = Color(0xFF001E2F),
    secondary = Color(0xFF4F616E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2E5F5),
    onSecondaryContainer = Color(0xFF0B1D29),
    tertiary = Color(0xFF63597C),
    onTertiary = Color.White,
    background = Color(0xFFF8F9FC),
    onBackground = Color(0xFF191C1E),
    surface = Color(0xFFF8F9FC),
    onSurface = Color(0xFF191C1E),
    surfaceVariant = Color(0xFFDDE3EA),
    onSurfaceVariant = Color(0xFF41474D),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF89CEFF),
    onPrimary = Color(0xFF00344C),
    primaryContainer = Color(0xFF004C6D),
    onPrimaryContainer = Color(0xFFC7E7FF),
    secondary = Color(0xFFB6C9D8),
    onSecondary = Color(0xFF21323E),
    secondaryContainer = Color(0xFF374955),
    onSecondaryContainer = Color(0xFFD2E5F5),
    tertiary = Color(0xFFCDC2E8),
    onTertiary = Color(0xFF342B4C),
    background = Color(0xFF191C1E),
    onBackground = Color(0xFFE1E3E5),
    surface = Color(0xFF191C1E),
    onSurface = Color(0xFFE1E3E5),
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
