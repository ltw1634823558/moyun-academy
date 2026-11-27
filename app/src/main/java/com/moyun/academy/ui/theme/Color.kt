package com.moyun.academy.ui.theme

import androidx.compose.ui.graphics.Color
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.Rarity

/**
 * 视觉系统 v2 —— 「墨韵书院」国风精致化（游戏 UI 设计令牌，docs/墨韵算力录-UI规格.md 为唯一权威）：
 *  - 宣纸米白为底，墨色为骨，朱砂点睛，描金显贵；墨分五色 → 文字三级 + 面层三级
 *  - 领域色严格遵循设计方案第 21 节：D1蓝/D2红/D3青/D4紫/D5琥珀/D6绿/D7灰/D8深红
 *  - 领域色同时配文字标签（色盲友好，不单靠颜色区分）
 *  - 令牌分组：品牌色 / 文字层级 / 面层 / 线条 / 语义色 / 渐变 / 领域色 / 稀有度
 */

// ---- 品牌色（墨韵五色）----
val InkBlack = Color(0xFF1F2A37)       // 墨（主文字/深色面板）
val InkSoft = Color(0xFF3A4756)        // 淡墨（次级文字）
val PaperWhite = Color(0xFFF7F3EA)     // 宣纸（页面底）
val PaperCard = Color(0xFFFFFDF8)      // 卡面（比页面更亮一档，卡片浮起）
val Cinnabar = Color(0xFFB03A3A)       // 朱砂（敌方/答错/危险）
val CinnabarLight = Color(0xFFE57373)
val JadeGreen = Color(0xFF2E8B6E)      // 碧（我方/答对/生命）
val JadeLight = Color(0xFF66BB9A)
val Gold = Color(0xFFC9A227)           // 描金（稀有度/奖励/主 CTA）
val GoldLight = Color(0xFFE8C96A)
val RageOrange = Color(0xFFE07B39)     // 怒气
val MistGray = Color(0xFF8C939C)       // 雾灰

// ---- 文字层级（墨分五色：浓/重/淡/清/灰）----
val TextPrimary = InkBlack             // 浓墨：标题与正文
val TextSecondary = InkSoft            // 重墨：辅助说明
val TextTertiary = MistGray            // 淡墨：弱提示/占位
val TextOnDark = PaperWhite            // 深色面上的主文字
val TextOnDarkDim = Color(0xFFB8C0CA)  // 深色面上的次文字

// ---- 黛青（v2.1 新中式奢雅深色系，docs/墨韵算力录-UI规格.md 第十一节）----
// 深色面板从"灰蓝墨"转向"黛青"——更绿一档，与描金互补，是奢雅国风的底色基因
val DaiInk = Color(0xFF22383C)           // 黛青（深色页底：战斗/抽卡/结算）
val DaiInkSoft = Color(0xFF2E4A4E)       // 黛青浅（面板/卡）
val DaiInkLine = Color(0xFF3E5A5E)       // 黛青描边

// ---- 面层（页面 → 卡片 → 凹陷槽）----
val SurfaceSunken = Color(0xFFEDE6D8)  // 凹陷：进度轨道/输入框底
val SurfaceDeep = DaiInk               // 深色面板：敌人区/抽卡场景
val SurfaceDeepSoft = DaiInkSoft       // 深色面板上的卡

// ---- 线条（发丝线/描边，1dp 用）----
val LineSoft = Color(0xFFDDD2BE)       // 卡片描边（宣纸上的一根淡墨线）
val LineDark = DaiInkLine              // 深色面描边

// ---- 语义色（与语义一一对应，禁止混用）----
val SuccessGreen = JadeGreen           // 答对/达成/我方
val DangerRed = Cinnabar               // 答错/败退/敌方/超时
val WarnOrange = RageOrange            // 怒气/即将超时/临界
val InfoBlue = Color(0xFF3D6FB4)       // 信息提示

// ---- 渐变（Brush 由调用方按方向组合，这里只定色标）----
/** 描金渐变：主 CTA / UR 徽章 / 奖励，上亮下深带浮雕感 */
val GoldGradient = listOf(GoldLight, Gold, Color(0xFFA8841C))
/** 墨渐变：英雄卡/深色面板背景（v2.1 黛青底） */
val InkGradient = listOf(DaiInk, DaiInkSoft)
/** 碧渐变：生命/成功/正向进度 */
val JadeGradient = listOf(JadeLight, JadeGreen)
/** 朱砂渐变：失败印章/危险按钮 */
val CinnabarGradient = listOf(CinnabarLight, Cinnabar)

// ---- 领域色（第 21 节 D1–D8）----
val DomainColors: Map<Domain, Color> = mapOf(
    Domain.D1 to Color(0xFF3D6FB4),  // 编程语言 - 蓝
    Domain.D2 to Color(0xFFC0392B),  // 程序设计 - 红
    Domain.D3 to Color(0xFF2E8B96),  // 计算机基础 - 青
    Domain.D4 to Color(0xFF7E57C2),  // 前端开发 - 紫
    Domain.D5 to Color(0xFFC98A1B),  // 后端架构 - 琥珀
    Domain.D6 to Color(0xFF3E9B57),  // 人工智能 - 绿
    Domain.D7 to Color(0xFF6D737A),  // 工程工具 - 灰
    Domain.D8 to Color(0xFF8E2F3C)   // 安全合规 - 深红
)

/** 稀有度视觉：边框/光晕色 + 渐变（徽章/立绘框用）+ 等级名。UR 描金最贵，R 素朴。 */
data class RarityStyle(
    val color: Color,
    val label: String,
    /** 立绘框/徽章的双端渐变（默认单色，Premium 档有浮雕渐变） */
    val gradient: List<Color> = listOf(color, color)
)

val RarityStyles: Map<Rarity, RarityStyle> = mapOf(
    Rarity.R to RarityStyle(MistGray, "R"),
    Rarity.SR to RarityStyle(Color(0xFF4A90D9), "SR", listOf(Color(0xFF7FB3E8), Color(0xFF3A7BC0))),
    Rarity.SSR to RarityStyle(Color(0xFF9B59B6), "SSR", listOf(Color(0xFFBE86D9), Color(0xFF7D3FA3))),
    Rarity.UR to RarityStyle(Gold, "UR", GoldGradient)
)

fun domainColor(domain: Domain): Color = DomainColors[domain] ?: InkSoft
