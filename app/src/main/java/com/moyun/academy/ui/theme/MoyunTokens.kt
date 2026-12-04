package com.moyun.academy.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 设计令牌（吸收自 dsh-Go 的「雾蓝玻璃」体系，docs/design/polish-guide.md + page-design.md）。
 *
 * 三条原则：
 *  - **内容做主角，界面退后一步**：70% 中性面（渐变 + 玻璃）、25% 文字与细线、≤5% 强调色；
 *  - **一屏只有一个视觉重心**：标题 600，其余 400–600，其余信息靠文字层级而不是彩色块；
 *  - **量出来，别目测**：间距 4 的倍数，卡片 20、弹层 28、胶囊全圆。
 *
 * 颜色一律从 [MoyunSurfaces]/MaterialTheme.colorScheme 取；界面代码里不写十六进制。
 */
object MSpace {
    const val xxs = 2
    const val xs = 4
    const val sm = 8
    const val md = 12
    const val lg = 16
    const val xl = 20
    const val xxl = 24
    const val xxxl = 32

    /** 页面左右留白（手机）。 */
    const val gutter = 16

    /** 分组之间。 */
    const val section = 24

    /** 行高：单行 52，两行 64。 */
    const val rowSingle = 52
    const val rowTwoLine = 64
}

/** 圆角阶梯：xs 6 / sm 10 / md 14 / lg 20 / xl 28，胶囊全圆。 */
object MShape {
    val xs = RoundedCornerShape(6.dp)
    val sm = RoundedCornerShape(10.dp)
    val md = RoundedCornerShape(14.dp)
    val lg = RoundedCornerShape(20.dp)
    val xl = RoundedCornerShape(28.dp)
    val pill = RoundedCornerShape(percent = 50)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}

/**
 * 动效 token：安静、短、跟手。
 * 反馈类 ≤160ms；结构类 240–340ms；环境类 2.4s。
 * 系统/用户关闭动效时统一取 0（由 [com.moyun.academy.ui.components.MoyunMotionScale] 折算）。
 */
object MMotion {
    const val pressMs = 90
    const val quickMs = 160
    const val standardMs = 240
    const val collapseMs = 280
    const val emphasizedMs = 340
    const val sheetInMs = 380
}

/**
 * 雾蓝玻璃配色（浅色 = 晨雾纸面，深色 = 深海石板）。
 *
 * 这是 dsh-Go 的默认主题（mist glass）的手工色板：中性色带一点 266° 的蓝，
 * 主色 #4B67B4；深色不是纯黑，是 L≈0.23–0.25 的石板，避免亮字长时间“晕”。
 */
object MoyunPalette {
    // ── 浅色：晨雾 ──
    val mistTop = Color(0xFFEBF1FE)
    val mistBottom = Color(0xFFF6F7FC)
    val mist = Color(0xFFF0F4FD)
    val mistLowest = Color(0xFFFBFCFF)
    val mistLow = Color(0xFFF6F9FE)
    val mistContainer = Color(0xFFEEF1F9)
    val mistHigh = Color(0xFFE7EBF4)
    val mistHighest = Color(0xFFDFE4EE)
    val ink = Color(0xFF1E232E)
    val inkMuted = Color(0xFF4F5562)
    val inkFaint = Color(0xFF646974)
    val inkGhost = Color(0xFFA1A5AC)
    val outlineLight = Color(0xFF7E838D)
    val ruleLight = Color(0xFFDCE0E8)
    val seed = Color(0xFF4B67B4)
    val seedPressed = Color(0xFF435DA6)
    val seedContainer = Color(0xFFDDE5FA)
    val onSeedContainer = Color(0xFF2A3A62)

    // ── 深色：深海石板 ──
    // 2026-12 修正：原石板底与卡片只差 2–3 个色阶，正文虽然够亮，但「层级」糊在一起，
    // 用户反馈「内容看不清」。这一版把底色压暗、卡片提亮、文字提亮，并拉开五档面色差。
    // 2026-12 第四次校正（用户第三次反馈「仍不清晰」后）：彻底离开近黑，
    // 采用「深灰纸面」：底 #2F3540、卡片 #3E4653、正文纯白、次要 #E3E8F1。
    // 配合 LocalContentColor 修正，所有没显式写颜色的 Text 也不会再落到黑色。
    val nightTop = Color(0xFF333947)
    val nightBottom = Color(0xFF2A2F39)
    val night = Color(0xFF2F3540)
    val nightLowest = Color(0xFF262A33)
    val nightLow = Color(0xFF3E4653)
    val nightContainer = Color(0xFF454D5B)
    val nightHigh = Color(0xFF4B5462)
    val nightHighest = Color(0xFF4F5968)
    val paper = Color(0xFFFFFFFF)
    val paperMuted = Color(0xFFE3E8F1)
    val paperFaint = Color(0xFFCBD1DE)
    val paperGhost = Color(0xFF949BAA)
    val outlineDark = Color(0xFFC3C9D6)
    val ruleDark = Color(0xFF5F6879)
    val seedDark = Color(0xFFC3D5FF)
    val seedDarkPressed = Color(0xFFB3C7F7)
    val seedContainerDark = Color(0xFF465C87)
    val onSeedContainerDark = Color(0xFFF0F5FF)

    // ── 语义色（不随主题变） ──
    val success = Color(0xFF2E7D5B)
    val successDark = Color(0xFF6FC9A6)
    val warning = Color(0xFF9A6A1E)
    val warningDark = Color(0xFFE0B95E)
    val danger = Color(0xFFB3261E)
    val dangerDark = Color(0xFFF2B8B5)
    val tertiary = Color(0xFF6B5C8E)
    val tertiaryDark = Color(0xFFC9BCE4)
}

/** 扩展面色（CompositionLocal 提供，见 MoyunTheme）。 */
data class MoyunSurfaces(
    val backdropTop: Color,
    val backdropBottom: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    /** 三级文字：时间、标签、单位。仍可承载信息。 */
    val textTertiary: Color,
    /** 发丝描边（0.5dp）。 */
    val hairline: Color,
    /** 卡片层：躺在静态背景上的玻璃（不模糊）。 */
    val cardFill: Color,
    /** 顶栏 / 输入条等浮在滚动内容上的玻璃。 */
    val chromeFill: Color,
    /** 底部弹层。 */
    val sheetFill: Color,
    val rule: Color,
)

/** 数字用等宽数字，宽度不跳。单位另用小一号、三级色。 */
val TextStyle.tabular: TextStyle
    get() = copy(fontFeatureSettings = "tnum")
