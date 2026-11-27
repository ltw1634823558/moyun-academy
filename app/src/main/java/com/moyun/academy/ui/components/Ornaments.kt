package com.moyun.academy.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.ui.theme.*

/**
 * 装饰组件 v2.1（新中式奢雅，docs/墨韵算力录-UI规格.md 第十一节）：
 *  - GoldCornerFrame：L 形描金角饰（四角），英雄卡/题干卡/统计卡的"奢雅"签名
 *  - SealStamp：印章式徽标（朱砂/描金），结算标题、门头可用
 *  - GoldHairline：描金细分割线（区块之间）
 * 角饰只做装饰不拦截点击（无 pointerInput）。
 */

/**
 * L 形描金角饰：包在任意 Box 内容外层，四角画 16dp 长、2dp 宽的金角线。
 * [onDark] 时用亮金（深底），否则用深金（宣纸底）。
 */
@Composable
fun GoldCornerFrame(
    modifier: Modifier = Modifier,
    onDark: Boolean = true,
    cornerLen: Dp = 14.dp,
    stroke: Dp = 2.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val gold = if (onDark) GoldLight else Gold
    Box(modifier) {
        content()
        Canvas(Modifier.matchParentSize()) {
            val len = cornerLen.toPx()
            val w = stroke.toPx()
            val strokeStyle = Stroke(width = w, cap = StrokeCap.Square)
            val m = w / 2 // 内缩半个线宽，线不越界
            // 四角 L 形：上左、上右、下左、下右
            val corners = listOf(
                Path().apply {
                    moveTo(m, m + len); lineTo(m, m); lineTo(m + len, m)
                },
                Path().apply {
                    moveTo(size.width - m - len, m); lineTo(size.width - m, m); lineTo(size.width - m, m + len)
                },
                Path().apply {
                    moveTo(m, size.height - m - len); lineTo(m, size.height - m); lineTo(m + len, size.height - m)
                },
                Path().apply {
                    moveTo(size.width - m - len, size.height - m)
                    lineTo(size.width - m, size.height - m)
                    lineTo(size.width - m, size.height - m - len)
                }
            )
            corners.forEach { drawPath(it, color = gold, style = strokeStyle) }
        }
    }
}

/**
 * 印章式徽标：圆角方框 + 单字/短词，描金或朱砂。适合"胜/败/印"级别的情绪标记。
 */
@Composable
fun SealStamp(
    text: String,
    modifier: Modifier = Modifier,
    gold: Boolean = true
) {
    val c = if (gold) Gold else Cinnabar
    Box(
        modifier
            .clip(MoyunShapes.Xs)
            .border(Strokes.Accent, c, MoyunShapes.Xs)
            .background(c.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = c, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

/** 描金细分割线：区块之间用，替代生硬的灰色 Divider。 */
@Composable
fun GoldHairline(modifier: Modifier = Modifier, onDark: Boolean = false) {
    val colors = if (onDark) listOf(Color.Transparent, GoldLight.copy(alpha = 0.6f), Color.Transparent)
    else listOf(Color.Transparent, Gold.copy(alpha = 0.45f), Color.Transparent)
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Brush.horizontalGradient(colors))
    )
}

/** 深色面板底座（战斗/抽卡/结算的卡片容器）：黛青 + 黛青描边 + 四角金饰。 */
@Composable
fun DaiPanel(
    modifier: Modifier = Modifier,
    corners: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val inner: Modifier = modifier
        .clip(MoyunShapes.Md)
        .background(DaiInkSoft)
        .border(Strokes.Hair, DaiInkLine, MoyunShapes.Md)
    if (corners) {
        GoldCornerFrame(inner, onDark = true, cornerLen = 12.dp) { content() }
    } else {
        Box(inner) { content() }
    }
}

/**
 * 场景背景层（v2.2 通用化）：[imageRes] 竖图 + 底部压暗渐变（UI 可读性）。
 * 图缺失时回退黛青渐变，永远可用。战斗/结算/抽卡共用一个组件三张图。
 */
@Composable
fun SceneBackdrop(
    imageRes: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.background(Brush.verticalGradient(InkGradient))) {
        val ctx = LocalContext.current
        val resId = remember(imageRes) { ctx.resources.getIdentifier(imageRes, "drawable", ctx.packageName) }
        if (resId != 0) {
            Image(
                painter = painterResource(resId),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.92f,
                modifier = Modifier.fillMaxSize()
            )
        }
        // 下 35% 压暗：场景在上、UI 在下，互不打架
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.35f to Color.Transparent,
                        0.62f to Color(0xCC182624),
                        1f to Color(0xF2182624)
                    )
                )
        )
        content()
    }
}

/**
 * 战斗背景层：水墨山水图（`bg_battle_daiin`）。[SceneBackdrop] 的特化，保留原名兼容调用方。
 */
@Composable
fun BattleBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    SceneBackdrop("bg_battle_daiin", modifier, content)
}

/**
 * 金光揭示特效（抽卡）：`fx_gold_burst` 发光贴图（亮度键控转的真透明 PNG），
 * 脉冲缩放 + 缓转。减少动效时只显示静态光晕。[playing] 由调用方控制触发窗口。
 */
@Composable
fun GoldBurstReveal(
    playing: Boolean,
    modifier: Modifier = Modifier
) {
    if (!playing) return
    val reduceMotion = LocalReduceMotion.current
    val ctx = LocalContext.current
    val resId = remember { ctx.resources.getIdentifier("fx_gold_burst", "drawable", ctx.packageName) }
    if (resId == 0) return
    val scale by animateFloatAsState(
        targetValue = if (reduceMotion) 1f else 1.12f,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "burstScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (reduceMotion) 0.9f else 0.75f,
        animationSpec = tween(900),
        label = "burstAlpha"
    )
    val rotation by rememberInfiniteTransition(label = "burstRot").animateFloat(
        initialValue = 0f,
        targetValue = if (reduceMotion) 0f else 8f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "burstRot"
    )
    Image(
        painter = painterResource(resId),
        contentDescription = null,
        alpha = alpha,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                rotationZ = rotation
            }
    )
}
