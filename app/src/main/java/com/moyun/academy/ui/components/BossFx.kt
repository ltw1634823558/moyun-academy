package com.moyun.academy.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.model.FloatingText
import com.moyun.academy.ui.theme.CinnabarGradient
import com.moyun.academy.ui.theme.Gold
import com.moyun.academy.ui.theme.GoldLight
import com.moyun.academy.ui.theme.LocalReduceMotion
import com.moyun.academy.ui.theme.MoyunShapes
import com.moyun.academy.ui.theme.Strokes

/**
 * P9：守关 BOSS 立绘 + 命中演出。
 *  - 立绘走 drawable-nodpi/{artKey}.jpg（artKey 为空或查无资源 → 回退首字 + 朱砂渐变，不崩）；
 *  - [hitSeed] 取引擎 lastFx.seq（每次出招 +1，含绝技），变化时若本次为伤害（答对）则触发左右抖动 + 金色迸光；
 *    答错（HURT）不演出——保持「只有答对才出招」的学习底线；
 *  - 全部读 [LocalReduceMotion]，减少动效下无位移/无迸光，静态可读。
 */
@Composable
fun BossPortrait(
    artKey: String,
    bossName: String,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    hitSeed: Int = 0,
    lastKind: FloatingText.Kind? = null,
    reduceMotion: Boolean = LocalReduceMotion.current
) {
    val context = LocalContext.current
    val resId = remember(artKey) {
        if (artKey.isBlank()) 0 else context.resources.getIdentifier(artKey, "drawable", context.packageName)
    }
    val shake = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    val isDamageHit = lastKind == FloatingText.Kind.DAMAGE || lastKind == FloatingText.Kind.CRIT

    LaunchedEffect(hitSeed) {
        if (hitSeed > 0 && isDamageHit && !reduceMotion) {
            shake.animateTo(9f, tween(70))
            shake.animateTo(-7f, tween(95))
            shake.animateTo(0f, tween(130))
            flash.animateTo(0.85f, tween(90))
            flash.animateTo(0f, tween(420))
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { translationX = shake.value }
            .clip(MoyunShapes.Lg)
            .background(Brush.verticalGradient(CinnabarGradient))
            .border(Strokes.Accent, Gold, MoyunShapes.Lg),
        contentAlignment = Alignment.Center
    ) {
        if (resId != 0) {
            Image(
                painter = painterResource(resId),
                contentDescription = "守关首领 $bossName",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = bossName.take(1).ifBlank { "守" },
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 40.sp
            )
        }
        // 出招金色迸光：始终渲染，靠 alpha 控制（Animatable 读数不会触发重组）
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = flash.value }
                .background(
                    Brush.radialGradient(
                        listOf(GoldLight.copy(alpha = 0.9f), Gold.copy(alpha = 0.3f), Color.Transparent)
                    )
                )
        )
    }
}

/**
 * P9：关卡列表用的静态 BOSS 缩略图。有立绘显示图，无图/锁定回退符号；
 * [dimmed]=true 时压暗（未解锁的守关者呈剪影，象征尚未征服）。无动画、零演出开销。
 */
@Composable
fun BossThumbnail(
    artKey: String,
    fallback: String,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false
) {
    val context = LocalContext.current
    val resId = remember(artKey) {
        if (artKey.isBlank()) 0 else context.resources.getIdentifier(artKey, "drawable", context.packageName)
    }
    Box(modifier.clip(MoyunShapes.Sm)) {
        if (resId != 0) {
            Image(
                painter = painterResource(resId),
                contentDescription = "守关首领 $fallback",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(CinnabarGradient)),
                contentAlignment = Alignment.Center
            ) {
                Text(fallback.take(1).ifBlank { "守" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            }
        }
        if (dimmed) {
            Box(Modifier.fillMaxSize().background(Color(0xAA142224)))
        }
    }
}

/**
 * P10：BOSS 台词气泡。朱砂描边 + 深色底，署名「守关者 · XX」，用于登场/受击/出招台词。
 * 纯静态（出现/消失由调用方的 AnimatedVisibility 控制），减少动效无额外处理。
 */
@Composable
fun BossSpeechBubble(
    speaker: String,
    line: String,
    modifier: Modifier = Modifier,
    skillName: String = ""
) {
    if (line.isBlank()) return
    Column(
        modifier
            .widthIn(min = 160.dp)
            .clip(MoyunShapes.Sm)
            .background(Color(0xDD1A2B2E))
            .border(Strokes.Hair, Gold.copy(alpha = 0.7f), MoyunShapes.Sm)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)
    ) {
        Text(
            if (skillName.isNotBlank()) "守关者 · $speaker ｜ 绝技「$skillName」" else "守关者 · $speaker",
            color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 11.sp
        )
        Text(line, color = Color.White, fontSize = 13.sp)
    }
}
