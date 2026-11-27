package com.moyun.academy.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Material 3 主题：浅色（宣纸书院）为主，深色适配（第 21 节支持深色模式）。
 * P2-14：支持字号缩放与高对比度；P2-1：通过 [LocalReduceMotion] 下发「减少动效」。
 */
private val LightColors = lightColorScheme(
    primary = InkBlack,
    onPrimary = PaperWhite,
    primaryContainer = InkSoft,
    onPrimaryContainer = PaperWhite,
    secondary = JadeGreen,
    onSecondary = PaperWhite,
    secondaryContainer = JadeLight,
    tertiary = Cinnabar,
    onTertiary = PaperWhite,
    background = PaperWhite,
    onBackground = InkBlack,
    surface = PaperCard,
    onSurface = InkBlack,
    surfaceVariant = Color(0xFFEDE6D8),
    onSurfaceVariant = InkSoft,
    outline = MistGray,
    error = Cinnabar,
    onError = PaperWhite
)

private val DarkColors = darkColorScheme(
    primary = GoldLight,
    onPrimary = InkBlack,
    primaryContainer = InkSoft,
    onPrimaryContainer = PaperWhite,
    secondary = JadeLight,
    onSecondary = InkBlack,
    tertiary = CinnabarLight,
    onTertiary = InkBlack,
    background = Color(0xFF141B24),
    onBackground = PaperWhite,
    surface = Color(0xFF1F2A37),
    onSurface = PaperWhite,
    surfaceVariant = Color(0xFF2A3543),
    onSurfaceVariant = Color(0xFFC7CDD4),
    outline = Color(0xFF5A626C),
    error = CinnabarLight,
    onError = InkBlack
)

/** 高对比（P2-14）：正文纯黑、描边加深、弱化文字不再发灰。浅色模式生效最明显。 */
private val LightHighContrast = LightColors.copy(
    onBackground = Color(0xFF000000),
    onSurface = Color(0xFF000000),
    onSurfaceVariant = Color(0xFF2B2B2B),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF2ECDe),
    outline = Color(0xFF3A3A3A),
    secondary = Color(0xFF2F6B4F)
)

private val DarkHighContrast = DarkColors.copy(
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFEDEFF2),
    outline = Color(0xFF9AA3AD)
)

/** 全局形状：与 DesignTokens.MoyunShapes 同源，M3 组件（Button/Snackbar/Dialog）默认圆角随之。 */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = MoyunShapes.Sm,
    medium = MoyunShapes.Md,
    large = MoyunShapes.Lg,
    extraLarge = RoundedCornerShape(28.dp)
)

/** 减少动效开关：各页面据此跳过动画/飘字（P2-1 要求「低端机可关」）。 */
val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
fun MoyunTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontScale: Float = 1f,
    highContrast: Boolean = false,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = when {
        highContrast && darkTheme -> DarkHighContrast
        highContrast -> LightHighContrast
        darkTheme -> DarkColors
        else -> LightColors
    }
    val typography = remember(fontScale) { MoyunTypography.scaledBy(fontScale) }
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = colors,
            typography = typography,
            shapes = AppShapes,
            content = content
        )
    }
}
