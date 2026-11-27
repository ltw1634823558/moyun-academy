package com.moyun.academy.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 设计令牌 v2 —— 形状 / 间距 / 描边 / 投影（docs/墨韵算力录-UI规格.md）。
 * 全部为 4 的倍数或半值，对齐像素栅格，杜绝各页面随手写 11.dp / 13.dp。
 */

/** 圆角阶梯：Xs 标签 → Sm 按钮/输入 → Md 卡片 → Lg 英雄卡 → Pill 胶囊 */
object MoyunShapes {
    val Xs = RoundedCornerShape(6.dp)
    val Sm = RoundedCornerShape(10.dp)
    val Md = RoundedCornerShape(14.dp)
    val Lg = RoundedCornerShape(20.dp)
    val Pill = RoundedCornerShape(50)
}

/** 间距阶梯（4pt 栅格）。页面水平内边距用 Lg(16)，卡片内边距用 Lg 或 Xl(20)。 */
object Spacing {
    val Xxs = 2.dp
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 20.dp
    val Xxl = 24.dp
    val Xxxl = 32.dp
}

/** 描边：Hair 发丝线（卡片/分隔）/ Accent 强调框 / Strong 选中态 */
object Strokes {
    val Hair = 1.dp
    val Accent = 2.dp
    val Strong = 3.dp
}

/** 投影：Card 常规卡 / Raised 浮层 / Hero 英雄卡。减少动效场景用 Hairline 描边代替阴影。 */
object Elevation {
    val Card = 2.dp
    val Raised = 4.dp
    val Hero = 8.dp
}
