package com.moyun.academy.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.data.AppPrefs
import com.moyun.academy.core.data.PrefsStore
import com.moyun.academy.core.data.ThemeMode

/**
 * 应用主题（2026-12 改版）：从「力扣橙」换成 dsh-Go 的**雾蓝玻璃**（Mist Glass）。
 *
 * 参考其 docs/design/polish-guide.md 与 page-design.md：
 *  - 页面是极淡的竖向渐变 + 两团几乎看不见的光，玻璃才“有东西可透”；
 *  - 70% 中性面、25% 文字与细线、≤5% 强调色；一屏只有一个主色实心元素；
 *  - 标题只用 400 / 600 两档字重 + 字号与颜色分层（国产 ROM 上 500 与 400 看不出差别）；
 *  - 圆角五档 6/10/14/20/28 + 胶囊，卡片用 20、弹层用 28；
 *  - 动效 90–340ms，系统/用户关闭动画时归零。
 *
 * 与 dsh-Go 的差异（本项目是 Compose、单机学习 App）：
 *  - 不打包字体、不启用背景模糊（Compose 的 backdrop blur 需要额外层与 API 31+，
 *    这里用「半透明填充 + 发丝描边 + 顶边高光」的玻璃观感，避免每帧采样）；
 *  - 保留原有的字号缩放/高对比度偏好开关。
 */
private val LightColors = lightColorScheme(
    primary = MoyunPalette.seed,
    onPrimary = Color.White,
    primaryContainer = MoyunPalette.seedContainer,
    onPrimaryContainer = MoyunPalette.onSeedContainer,
    inversePrimary = MoyunPalette.seedDark,
    secondary = MoyunPalette.inkMuted,
    onSecondary = Color.White,
    secondaryContainer = MoyunPalette.mistHigh,
    onSecondaryContainer = MoyunPalette.ink,
    tertiary = MoyunPalette.tertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE8E2F4),
    onTertiaryContainer = Color(0xFF3B2F56),
    background = MoyunPalette.mist,
    onBackground = MoyunPalette.ink,
    surface = MoyunPalette.mistLowest,
    onSurface = MoyunPalette.ink,
    surfaceVariant = MoyunPalette.mistContainer,
    onSurfaceVariant = MoyunPalette.inkMuted,
    surfaceContainerLowest = MoyunPalette.mistLowest,
    surfaceContainerLow = MoyunPalette.mistLow,
    surfaceContainer = MoyunPalette.mistContainer,
    surfaceContainerHigh = MoyunPalette.mistHigh,
    surfaceContainerHighest = MoyunPalette.mistHighest,
    error = MoyunPalette.danger,
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = MoyunPalette.outlineLight,
    outlineVariant = MoyunPalette.ruleLight,
    inverseSurface = MoyunPalette.ink,
    inverseOnSurface = MoyunPalette.mistLowest,
    scrim = Color.Black
)

private val DarkColors = darkColorScheme(
    primary = MoyunPalette.seedDark,
    onPrimary = MoyunPalette.ink,
    primaryContainer = MoyunPalette.seedContainerDark,
    onPrimaryContainer = MoyunPalette.onSeedContainerDark,
    inversePrimary = MoyunPalette.seed,
    secondary = MoyunPalette.paperMuted,
    onSecondary = MoyunPalette.ink,
    secondaryContainer = MoyunPalette.nightHighest,
    onSecondaryContainer = MoyunPalette.paper,
    tertiary = MoyunPalette.tertiaryDark,
    onTertiary = Color(0xFF2A2140),
    tertiaryContainer = Color(0xFF3E3459),
    onTertiaryContainer = Color(0xFFE8E2F4),
    background = MoyunPalette.night,
    onBackground = MoyunPalette.paper,
    surface = MoyunPalette.nightLow,
    onSurface = MoyunPalette.paper,
    surfaceVariant = MoyunPalette.nightContainer,
    onSurfaceVariant = MoyunPalette.paperMuted,
    surfaceContainerLowest = MoyunPalette.nightLowest,
    surfaceContainerLow = MoyunPalette.nightLow,
    surfaceContainer = MoyunPalette.nightContainer,
    surfaceContainerHigh = MoyunPalette.nightHigh,
    surfaceContainerHighest = MoyunPalette.nightHighest,
    error = MoyunPalette.dangerDark,
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = MoyunPalette.outlineDark,
    outlineVariant = MoyunPalette.ruleDark,
    inverseSurface = MoyunPalette.paper,
    inverseOnSurface = MoyunPalette.night,
    scrim = Color.Black
)

/** 浅色：白玻璃带一点蓝；深色：石板玻璃。 */
private val LightSurfaces = MoyunSurfaces(
    backdropTop = MoyunPalette.mistTop,
    backdropBottom = MoyunPalette.mistBottom,
    glowPrimary = MoyunPalette.seed.copy(alpha = 0.30f),
    glowSecondary = MoyunPalette.tertiary.copy(alpha = 0.20f),
    textTertiary = MoyunPalette.inkFaint,
    hairline = MoyunPalette.ruleLight,
    cardFill = Color.White.copy(alpha = 0.66f),
    chromeFill = Color.White.copy(alpha = 0.78f),
    sheetFill = Color.White.copy(alpha = 0.90f),
    rule = MoyunPalette.ruleLight
)

private val DarkSurfaces = MoyunSurfaces(
    backdropTop = MoyunPalette.nightTop,
    backdropBottom = MoyunPalette.nightBottom,
    // 深色下光斑压到很淡：底要均匀，局部发亮会让正文看起来「忽明忽暗」。
    glowPrimary = MoyunPalette.seedDark.copy(alpha = 0.10f),
    glowSecondary = MoyunPalette.tertiaryDark.copy(alpha = 0.08f),
    textTertiary = MoyunPalette.paperFaint,
    hairline = MoyunPalette.ruleDark,
    // 深色下卡片必须足够「实」：透明度过低会和背景糊成一片，正文再亮也读不出层级。
    cardFill = MoyunPalette.nightLow.copy(alpha = 0.97f),
    chromeFill = MoyunPalette.nightLow.copy(alpha = 0.98f),
    sheetFill = MoyunPalette.nightLow.copy(alpha = 0.99f),
    rule = MoyunPalette.ruleDark
)

/**
 * 「高对比度」开关在面色上的落地：三级文字提到次级一档、发丝线加粗一档、玻璃改成不透明填充
 * （背景光斑不再从卡片里透出来干扰阅读）。正文色另由 [ColorScheme.forHighContrast] 加深。
 */
fun MoyunSurfaces.forHighContrast(dark: Boolean): MoyunSurfaces {
    val line = if (dark) MoyunPalette.outlineDark else MoyunPalette.outlineLight
    val fill = if (dark) MoyunPalette.nightLow else MoyunPalette.mistLowest
    return copy(
        textTertiary = if (dark) MoyunPalette.paperMuted else MoyunPalette.inkMuted,
        hairline = line,
        rule = line,
        cardFill = fill,
        chromeFill = fill,
        sheetFill = if (dark) MoyunPalette.nightLowest else Color.White
    )
}

/**
 * 「高对比度」下的文字与描边：正文贴近纯黑 / 纯白，次级文字各提一档，
 * 组件描边（分隔线、输入框边框）从「规则线」提到「轮廓线」。
 */
fun ColorScheme.forHighContrast(dark: Boolean): ColorScheme = if (dark) copy(
    onSurface = Color.White,
    onBackground = Color.White,
    onSurfaceVariant = MoyunPalette.paperMuted,
    outlineVariant = MoyunPalette.outlineDark
) else copy(
    onSurface = Color(0xFF0A0C10),
    onBackground = Color(0xFF0A0C10),
    onSurfaceVariant = Color(0xFF30353F),
    outlineVariant = MoyunPalette.outlineLight
)

/**
 * 字重只有 400 / 600 两档（对齐 dsh-Go typography.dart）：
 * AOSP 只带 Noto Sans CJK Regular 一个真实字重，500 会被就近映射回 400，
 * 层级靠字号 + 颜色 + 少量 600 合成加粗。
 */
private val MoyunTypography = Typography(
    displayLarge = TextStyle(fontSize = 54.sp, lineHeight = 62.sp, fontWeight = FontWeight.Normal),
    displayMedium = TextStyle(fontSize = 44.sp, lineHeight = 52.sp, fontWeight = FontWeight.Normal),
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.2).sp),
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp)
)

/** 圆角阶梯：M3 四档 + 卡片/弹层两档，和 [MShape] 对应。 */
private val MoyunShapes = Shapes(
    extraSmall = RoundedCornerShape(6),
    small = RoundedCornerShape(10),
    medium = RoundedCornerShape(14),
    large = RoundedCornerShape(20),
    extraLarge = RoundedCornerShape(28)
)

/** 页面材质的扩展色；页面/组件一律从它取色。 */
val LocalMoyunSurfaces = staticCompositionLocalOf { LightSurfaces }

/** 用户「减少动效」开关：为 true 时所有过渡直接切换。 */
val LocalMoyunReduceMotion = staticCompositionLocalOf { false }

/**
 * 外观模式 → 是否使用深色。设置页三档（浅色 / 深色 / 跟随系统）都走这里判定，
 * 保证主题与系统栏图标（MainActivity 的 SideEffect）永远同一套口径。
 */
fun resolveDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> systemDark
}

/**
 * 应用主题入口。
 *
 * [darkTheme] 由调用方用 [resolveDarkTheme] 从偏好算出来；默认 false（浅色）。
 */
@Composable
fun MoyunTheme(
    prefs: AppPrefs? = null,
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    // 高对比度：开关以前只落库、不进主题，用户点了「没有任何变化」。
    val highContrast = prefs?.highContrast == true
    val colors = (if (darkTheme) DarkColors else LightColors).let { if (highContrast) it.forHighContrast(darkTheme) else it }
    val surfaces = (if (darkTheme) DarkSurfaces else LightSurfaces).let { if (highContrast) it.forHighContrast(darkTheme) else it }
    val scale = prefs?.fontScale ?: 1f

    // 字号缩放：整体放大 sp，与系统字体缩放相乘（用户两个入口都生效）。
    val density = LocalDensity.current
    val scaledDensity = remember(density, scale) {
        Density(density.density, density.fontScale * scale)
    }

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        // 关键：MaterialTheme 本身不设置 LocalContentColor，默认是黑色。
        // 浅色主题下「忘了写 color 的 Text」看起来没问题；深色主题下那些字会接近黑底黑字，
        // 这正是「深色看不清」的根因之一。这里把它固定成正文色，玻璃卡再显式继承。
        LocalContentColor provides colors.onBackground,
        LocalMoyunSurfaces provides surfaces,
        LocalMoyunReduceMotion provides (prefs?.reduceMotion ?: false)
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = MoyunTypography,
            shapes = MoyunShapes,
            content = content
        )
    }
}
