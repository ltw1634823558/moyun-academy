package com.moyun.academy.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.ThemeMode
import org.junit.Test

/**
 * 外观三档的判定与深色可读性守卫。
 *
 * 深色曾被反馈「内容看不清」：底色、卡片、正文只差几个色阶，层级糊在一起。
 * 这里把「文字对卡片 / 卡片对底色」的对比度写成硬约束——以后调色板若再压暗正文，
 * 测试会直接红，而不是等用户在真机上发现。
 */
class ThemeModeTest {

    // ---- 三档判定 ----

    @Test
    fun `浅色深色不随系统变化`() {
        assertThat(resolveDarkTheme(ThemeMode.LIGHT, systemDark = true)).isFalse()
        assertThat(resolveDarkTheme(ThemeMode.LIGHT, systemDark = false)).isFalse()
        assertThat(resolveDarkTheme(ThemeMode.DARK, systemDark = true)).isTrue()
        assertThat(resolveDarkTheme(ThemeMode.DARK, systemDark = false)).isTrue()
    }

    @Test
    fun `跟随系统时与系统一致`() {
        assertThat(resolveDarkTheme(ThemeMode.SYSTEM, systemDark = true)).isTrue()
        assertThat(resolveDarkTheme(ThemeMode.SYSTEM, systemDark = false)).isFalse()
    }

    @Test
    fun `存储值解析容错`() {
        assertThat(ThemeMode.fromStored(null)).isEqualTo(ThemeMode.SYSTEM)
        assertThat(ThemeMode.fromStored("DARK")).isEqualTo(ThemeMode.DARK)
        assertThat(ThemeMode.fromStored("LIGHT")).isEqualTo(ThemeMode.LIGHT)
        assertThat(ThemeMode.fromStored("啥也不是")).isEqualTo(ThemeMode.SYSTEM)
    }

    // ---- 深色对比度守卫（WCAG 相对亮度） ----

    private fun channel(v: Float): Double =
        if (v <= 0.03928f) v / 12.92 else Math.pow(((v + 0.055) / 1.055).toDouble(), 2.4)

    private fun luminance(c: Color): Double =
        0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = if (la >= lb) la else lb
        val lo = if (la >= lb) lb else la
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun `深色正文对各级卡片至少 7 比 1`() {
        listOf(
            MoyunPalette.nightLow,
            MoyunPalette.nightContainer,
            MoyunPalette.nightHigh,
            MoyunPalette.nightHighest
        ).forEach { surface ->
            assertThat(contrast(MoyunPalette.paper, surface)).isAtLeast(7.0)
        }
    }

    @Test
    fun `深色次要与三级文字至少 4_5 比 1`() {
        assertThat(contrast(MoyunPalette.paperMuted, MoyunPalette.nightLow)).isAtLeast(4.5)
        assertThat(contrast(MoyunPalette.paperFaint, MoyunPalette.nightLow)).isAtLeast(4.5)
        assertThat(contrast(MoyunPalette.paperFaint, MoyunPalette.nightContainer)).isAtLeast(4.5)
    }

    @Test
    fun `深色主色与主按钮文字对比度达标`() {
        // 主色对卡片 ≥ 3:1（非文字对比）；主色上的深墨字 ≥ 4.5:1
        assertThat(contrast(MoyunPalette.seedDark, MoyunPalette.nightLow)).isAtLeast(3.0)
        assertThat(contrast(MoyunPalette.ink, MoyunPalette.seedDark)).isAtLeast(4.5)
    }

    @Test
    fun `深色层级之间可区分`() {
        // 卡片对页面底色至少 1.15:1，避免「糊成一片」
        assertThat(contrast(MoyunPalette.nightLow, MoyunPalette.night)).isAtLeast(1.15)
        assertThat(contrast(MoyunPalette.nightHighest, MoyunPalette.nightLow)).isAtLeast(1.15)
    }

    @Test
    fun `浅色正文同样达标`() {
        assertThat(contrast(MoyunPalette.ink, MoyunPalette.mistLowest)).isAtLeast(7.0)
        assertThat(contrast(MoyunPalette.inkMuted, MoyunPalette.mistContainer)).isAtLeast(4.5)
        assertThat(contrast(MoyunPalette.inkFaint, MoyunPalette.mistLow)).isAtLeast(4.5)
    }

    // ---- 高对比度开关：开了必须真的看得出来 ----

    private val plainSurfaces = MoyunSurfaces(
        backdropTop = MoyunPalette.mistTop, backdropBottom = MoyunPalette.mistBottom,
        glowPrimary = Color.Transparent, glowSecondary = Color.Transparent,
        textTertiary = MoyunPalette.inkFaint, hairline = MoyunPalette.ruleLight,
        cardFill = Color.White.copy(alpha = 0.66f), chromeFill = Color.White, sheetFill = Color.White,
        rule = MoyunPalette.ruleLight
    )

    @Test
    fun `高对比度下三级文字与分隔线都比默认更深更重`() {
        val light = plainSurfaces.forHighContrast(dark = false)
        assertThat(contrast(light.textTertiary, light.cardFill)).isGreaterThan(6.5)
        assertThat(contrast(light.hairline, light.cardFill))
            .isGreaterThan(contrast(MoyunPalette.ruleLight, MoyunPalette.mistLowest))
        // 玻璃改成不透明：背景光斑不再从卡片里透出来干扰阅读
        assertThat(light.cardFill.alpha).isEqualTo(1f)
        assertThat(light.chromeFill.alpha).isEqualTo(1f)
        assertThat(light.sheetFill.alpha).isEqualTo(1f)

        val dark = plainSurfaces.copy(
            textTertiary = MoyunPalette.paperFaint, hairline = MoyunPalette.ruleDark,
            cardFill = MoyunPalette.nightLow
        ).forHighContrast(dark = true)
        assertThat(contrast(dark.textTertiary, dark.cardFill)).isAtLeast(7.0)
        assertThat(contrast(dark.hairline, dark.cardFill))
            .isGreaterThan(contrast(MoyunPalette.ruleDark, MoyunPalette.nightLow))
    }

    @Test
    fun `高对比度下正文更深 次级文字不与正文同级`() {
        val light = lightColorScheme(
            onSurface = MoyunPalette.ink, onSurfaceVariant = MoyunPalette.inkMuted
        ).forHighContrast(dark = false)
        assertThat(contrast(light.onSurface, MoyunPalette.mistLowest))
            .isGreaterThan(contrast(MoyunPalette.ink, MoyunPalette.mistLowest))
        assertThat(light.onSurfaceVariant).isNotEqualTo(light.onSurface)
        assertThat(light.outlineVariant).isEqualTo(MoyunPalette.outlineLight)

        val dark = darkColorScheme(onSurface = MoyunPalette.paper).forHighContrast(dark = true)
        assertThat(dark.onSurface).isEqualTo(Color.White)
        assertThat(dark.outlineVariant).isEqualTo(MoyunPalette.outlineDark)
    }
}
