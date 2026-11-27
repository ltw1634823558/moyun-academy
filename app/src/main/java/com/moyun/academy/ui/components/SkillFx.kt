package com.moyun.academy.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.SkillFxMotif
import com.moyun.academy.core.model.BattleFx
import com.moyun.academy.core.model.FloatingText
import com.moyun.academy.ui.theme.CinnabarLight
import com.moyun.academy.ui.theme.Gold
import com.moyun.academy.ui.theme.GoldLight
import com.moyun.academy.ui.theme.InkBlack
import com.moyun.academy.ui.theme.JadeGreen
import com.moyun.academy.ui.theme.JadeLight
import com.moyun.academy.ui.theme.LocalReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * P11：名士绝技的 5 种独立粒子演出（逐 SkillType）。
 *  - [fx] 来自引擎 lastFx；只有「答对 / 绝技」写出的 kind（DAMAGE/CRIT/HEAL）且有 skillType 才演出，
 *    答错(HURT)领域层不写 skillType，这里不播放——守住「答对才出招」的学习底线。
 *  - 以 [BattleFx.seq] 为触发源：每次出招 +1，LaunchedEffect 重放（与 P10 演出修复同一机制）。
 *  - 全部读 [LocalReduceMotion]：减少动效时改为静态母题字章，直观但不闪烁。
 *  - 纯表现层：粒子数/时长来自 [SkillFxMotif]（领域层数据），不参与任何伤害公式。
 */
@Composable
fun SkillFxOverlay(
    fx: BattleFx?,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = LocalReduceMotion.current
) {
    val motif = SkillFxMotif.of(fx?.skillType)
    val seq = fx?.seq ?: 0
    val playable = fx != null && seq > 0 && fx.skillType != null &&
        fx.kind in setOf(FloatingText.Kind.DAMAGE, FloatingText.Kind.CRIT, FloatingText.Kind.HEAL)

    val progress = remember { Animatable(0f) }
    LaunchedEffect(seq, playable) {
        if (playable && !reduceMotion) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(motif.durationMs, easing = FastOutSlowInEasing))
        }
    }

    if (!playable) return
    // 读 Animatable.value 触发重组 → Canvas 用新的 p 每帧重绘（Animatable 读数本身不触发重组，
    // 必须在 composable body 里读一次赋给局部变量，与 P9「graphicsLayer 读数不重组」同坑）。
    val p = progress.value

    Box(modifier.clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (reduceMotion) {
            // 静态降级：金色母题字章（斩/荡/生/守/益），可辨识、不闪烁
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension.coerceAtMost(58.dp.toPx()) * 0.62f
                drawCircle(Gold.copy(alpha = 0.85f), radius = r, center = center)
                drawCircle(GoldLight, radius = r * 0.86f, center = center, style = Stroke(width = 2.dp.toPx()))
            }
            Text(motif.label.last().toString(), color = InkBlack, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        } else {
            Canvas(Modifier.fillMaxSize()) {
                when (motif) {
                    SkillFxMotif.SLASH -> drawSlash(p)
                    SkillFxMotif.SHOCKWAVE -> drawShockwave(p)
                    SkillFxMotif.BLOOM -> drawBloom(p)
                    SkillFxMotif.WARD -> drawWard(p)
                    SkillFxMotif.AURA -> drawAura(p)
                }
            }
        }
    }
}

private fun DrawScope.wave(p: Float): Float = sin(p * PI).toFloat().coerceAtLeast(0f)

/** 单体·斩：一道斜向光刃贯穿，两侧飞散碎光。 */
private fun DrawScope.drawSlash(p: Float) {
    val alpha = wave(p)
    val len = size.minDimension * (0.15f + 0.85f * p)
    rotate(-42f, center) {
        drawLine(
            Gold.copy(alpha = alpha * 0.35f), Offset(center.x - len / 2, center.y),
            Offset(center.x + len / 2, center.y), strokeWidth = 16.dp.toPx(), cap = StrokeCap.Round
        )
        drawLine(
            Color.White.copy(alpha = alpha), Offset(center.x - len / 2, center.y),
            Offset(center.x + len / 2, center.y), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round
        )
        repeat(6) { i ->
            val f = (i + 1) / 7f
            val x = center.x + (f - 0.5f) * len
            val y = center.y + sin(f * 6.28f + p * 6.28f) * 9.dp.toPx()
            drawCircle(GoldLight.copy(alpha = alpha * (1 - f)), radius = (2 + (1 - f) * 2).dp.toPx(), center = Offset(x, y))
        }
    }
}

/** 群攻·荡：多重朱砂同心环扩散。 */
private fun DrawScope.drawShockwave(p: Float) {
    repeat(3) { i ->
        val local = p * 1.28f - i * 0.17f
        if (local <= 0f || local > 1f) return@repeat
        val a = (1 - local).coerceIn(0f, 1f)
        val radius = size.minDimension * (0.1f + local * 0.42f)
        drawCircle(CinnabarLight.copy(alpha = a * 0.7f), radius = radius, center = center, style = Stroke(width = (5 - i).dp.toPx()))
        drawCircle(GoldLight.copy(alpha = a * 0.3f), radius = radius * 0.9f, center = center, style = Stroke(width = 1.5f.dp.toPx()))
    }
}

/** 治疗·生：碧色光点自下升起 + 中心柔光绽放。 */
private fun DrawScope.drawBloom(p: Float) {
    val alpha = wave(p)
    drawCircle(JadeGreen.copy(alpha = alpha * 0.22f), radius = size.minDimension * 0.36f * p, center = center)
    repeat(10) { i ->
        val phase = i / 10f
        val rise = ((p * 1.2f + phase) % 1f)
        val x = center.x + cos(phase * 6.28f).toFloat() * size.minDimension * 0.18f + sin(rise * 6.28f) * 4.dp.toPx()
        val y = center.y + size.minDimension * 0.3f - rise * size.minDimension * 0.6f
        val a = alpha * wave(rise)
        drawCircle(
            if (i % 2 == 0) JadeLight else Color.White,
            radius = (2.5f + (1 - rise) * 2f).dp.toPx(), center = Offset(x, y), alpha = a
        )
    }
}

/** 护盾·守：六边形金罩收束再张开，中心淡金填充。 */
private fun DrawScope.drawWard(p: Float) {
    val alpha = wave(p)
    val r = size.minDimension * 0.2f * (0.62f + 0.62f * wave(p))
    val hex = Path().apply {
        repeat(6) { i ->
            val a = (i / 6f) * 6.28f - PI / 2
            val x = center.x + cos(a).toFloat() * r
            val y = center.y + sin(a).toFloat() * r
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    drawPath(hex, Gold.copy(alpha = alpha * 0.12f), style = Fill)
    drawPath(hex, Gold.copy(alpha = alpha * 0.6f), style = Stroke(width = 8.dp.toPx()))
    drawPath(hex, GoldLight.copy(alpha = alpha * 0.9f), style = Stroke(width = 2.dp.toPx()))
    repeat(6) { i ->
        val a = (i / 6f) * 6.28f - PI / 2
        drawCircle(
            GoldLight.copy(alpha = alpha), radius = 2.5.dp.toPx(),
            center = Offset(center.x + cos(a).toFloat() * r, center.y + sin(a).toFloat() * r)
        )
    }
}

/** 辅助·增益：三重金色符环旋转上升。 */
private fun DrawScope.drawAura(p: Float) {
    val alpha = wave(p)
    val rot = p * 6.28f
    val r = size.minDimension * 0.16f
    drawCircle(Gold.copy(alpha = alpha * 0.14f), radius = r * 1.3f, center = center)
    repeat(3) { k ->
        val base = rot + k * 6.28f / 3
        repeat(5) { i ->
            val a = base + i * 0.12f
            val rr = r + i * 2.dp.toPx()
            val x = center.x + cos(a).toFloat() * rr
            val y = center.y + sin(a).toFloat() * rr - p * 8.dp.toPx()
            drawCircle(GoldLight.copy(alpha = alpha * (1 - i / 6f)), radius = (3 - i * 0.3f).dp.toPx(), center = Offset(x, y))
        }
    }
}
