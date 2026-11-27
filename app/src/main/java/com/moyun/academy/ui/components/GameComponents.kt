package com.moyun.academy.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.data.PlaceholderArt
import com.moyun.academy.core.model.*
import com.moyun.academy.ui.theme.*

/**
 * 通用游戏 UI 组件 v2（docs/墨韵算力录-UI规格.md）。
 * 设计要点（游戏 UI 设计师视角）：
 *  - 信息分层：稀有度边框 → 领域色 → 名称 → 状态条；深色面板与宣纸面两套对比度都校过
 *  - 双编码：颜色 + 文字，色盲友好（第 21 节）
 *  - 状态矩阵：交互组件覆盖 常态/按下/禁用/选中（按下由 M3 ripple 承担，选中/禁用显式描边）
 *  - 全部动效可被系统「减少动画」降级（LocalReduceMotion）
 */

// ============================ 基础容器 ============================

/**
 * 纸卡容器：宣纸卡面 + 发丝线描边 + 柔和投影。全 App 卡片的统一底座。
 * [selected] 时描金加粗（选中态）；[dim] 时降饱和（禁用/败退态）。
 */
@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    dim: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val border = when {
        selected -> Gold
        dim -> LineSoft.copy(alpha = 0.5f)
        else -> LineSoft
    }
    Column(
        modifier = modifier
            .shadow(Elevation.Card, MoyunShapes.Md)
            .clip(MoyunShapes.Md)
            .background(if (dim) PaperCard.copy(alpha = 0.85f) else PaperCard)
            .border(if (selected) Strokes.Accent else Strokes.Hair, border, MoyunShapes.Md)
            .padding(Spacing.Lg),
        content = content
    )
}

/**
 * 区块标题：标题 + 描金短轴（4×16dp 渐变小条）+ 可选尾注。
 * 描金短轴是「墨韵」体系的签名元素，用于所有区块级标题。
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 4.dp, height = 16.dp)
                .background(Brush.verticalGradient(GoldGradient), RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(Spacing.Sm))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = TextTertiary)
        }
    }
}

// ============================ 按钮（状态矩阵） ============================

/** 按钮视觉档位。 */
enum class BtnKind { PRIMARY, SECONDARY, DANGER, GOLD }

/**
 * 统一按钮，覆盖状态矩阵：
 *  - 常态：PRIMARY 墨底 / GOLD 描金渐变 / SECONDARY 描边 / DANGER 朱砂
 *  - 按下：M3 ripple 承担
 *  - 禁用：降透明 + 不可点（enabled=false）
 *  - 选中：[selected] 描金粗框（如匹配题左项）
 */
@Composable
fun MoyunButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: BtnKind = BtnKind.PRIMARY,
    enabled: Boolean = true,
    selected: Boolean = false,
    leading: (@Composable () -> Unit)? = null
) {
    val shape = MoyunShapes.Sm
    val contentColor = when (kind) {
        BtnKind.GOLD -> InkBlack
        BtnKind.DANGER -> PaperWhite
        BtnKind.SECONDARY -> if (enabled) InkBlack else TextTertiary
        BtnKind.PRIMARY -> PaperWhite
    }
    val container: Modifier = when {
        !enabled -> Modifier
            .clip(shape)
            .background(
                when (kind) {
                    BtnKind.SECONDARY -> Color.Transparent
                    else -> MistGray.copy(alpha = 0.35f)
                }
            )
            .then(
                if (kind == BtnKind.SECONDARY) Modifier.border(Strokes.Hair, LineSoft, shape)
                else Modifier
            )
        kind == BtnKind.GOLD -> Modifier
            .shadow(Elevation.Card, shape)
            .clip(shape)
            .background(Brush.verticalGradient(GoldGradient))
            .then(if (selected) Modifier.border(Strokes.Strong, InkBlack, shape) else Modifier)
        kind == BtnKind.DANGER -> Modifier
            .clip(shape)
            .background(Cinnabar)
            .then(if (selected) Modifier.border(Strokes.Strong, GoldLight, shape) else Modifier)
        kind == BtnKind.SECONDARY -> Modifier
            .clip(shape)
            .background(if (selected) Gold.copy(alpha = 0.14f) else Color.Transparent)
            .border(
                if (selected) Strokes.Accent else Strokes.Hair,
                if (selected) Gold else MistGray,
                shape
            )
        else -> Modifier
            .clip(shape)
            .background(InkBlack)
            .then(if (selected) Modifier.border(Strokes.Strong, GoldLight, shape) else Modifier)
    }
    androidx.compose.material3.TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)   // 触控下限 48dp
            .then(container),
        contentPadding = PaddingValues(horizontal = Spacing.Lg, vertical = Spacing.Sm)
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(Spacing.Sm))
        }
        Text(
            text,
            color = if (enabled) contentColor else TextTertiary,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

// ============================ 状态条 ============================

/**
 * 血量条：绿(我方)/红(敌方) 由 tint 决定。
 * v2 视觉：胶囊轨道 + 双端渐变填充 + 内侧高光线，低血量自动变朱砂。
 */
@Composable
fun HpBar(
    current: Int,
    max: Int,
    tint: Color,
    modifier: Modifier = Modifier,
    label: String? = null,
    // 深色底（如敌人区）上需传浅色，否则 onSurface 在暗背景上看不清、与血条叠在一起。
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    showValue: Boolean = true,
    // 已经在外层合并语义时（如名士卡）就不要再单独播报，避免同一信息念两遍
    announce: Boolean = true
) {
    val ratio = if (max <= 0) 0f else (current.toFloat() / max).coerceIn(0f, 1f)
    // 减少动效时直接切换，避免血条追赶动画在低端机上抖动
    val hpSpec = if (LocalReduceMotion.current) snap<Float>() else tween(300)
    val animated by animateFloatAsState(targetValue = ratio, animationSpec = hpSpec, label = "hp")
    // ≤30% 转危色，双编码靠数值与标签兜底
    val fillStart = if (ratio <= 0.3f) CinnabarLight else tint
    val fillEnd = if (ratio <= 0.3f) Cinnabar else tint.copy(alpha = 0.82f)
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            // 血条是纯绘制元素：不补语义，TalkBack 只会念「0%」或干脆跳过
            if (announce) {
                contentDescription = "${label ?: "血量"}：$current / $max"
                progressBarRangeInfo = ProgressBarRangeInfo(ratio, 0f..1f)
            }
        }
    ) {
        // 标签与数值同一行，避免数值独立成行与血条在紧凑布局下重叠。
        if (label != null || showValue) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (label != null) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = contentColor)
                }
                if (showValue) {
                    Text("$current / $max", style = MaterialTheme.typography.labelMedium, color = valueColor)
                }
            }
            Spacer(Modifier.height(Spacing.Xs))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(SurfaceSunken)
                .border(Strokes.Hair, LineSoft, RoundedCornerShape(5.dp))
        ) {
            if (animated > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(animated)
                        .fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(fillStart, fillEnd)), RoundedCornerShape(5.dp))
                )
            }
        }
    }
}

/**
 * 怒气槽：满 100 高亮描金（描金渐变 + 描金框）。
 */
@Composable
fun RageBar(current: Int, max: Int = 150, modifier: Modifier = Modifier, announce: Boolean = true) {
    val ratio = (current.toFloat() / max).coerceIn(0f, 1f)
    val ready = current >= 100
    val animated by animateFloatAsState(targetValue = ratio, animationSpec = tween(250), label = "rage")
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(SurfaceSunken)
            .then(
                if (ready) Modifier.border(Strokes.Hair, Gold, RoundedCornerShape(3.dp)) else Modifier
            )
            .semantics(mergeDescendants = true) {
                if (announce) {
                    contentDescription = "怒气：$current / $max" + if (ready) "，可释放怒气技" else ""
                    progressBarRangeInfo = ProgressBarRangeInfo(ratio, 0f..1f)
                }
            }
    ) {
        if (animated > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .background(
                        if (ready) Brush.horizontalGradient(GoldGradient)
                        else Brush.horizontalGradient(listOf(RageOrange, RageOrange.copy(alpha = 0.8f))),
                        RoundedCornerShape(3.dp)
                    )
            )
        }
    }
}

// ============================ 徽章与标签 ============================

/**
 * 稀有度徽章：v2 渐变底（R 单色、UR 描金浮雕）+ 留白率 4/2。
 */
@Composable
fun RarityBadge(rarity: Rarity, modifier: Modifier = Modifier) {
    val style = RarityStyles[rarity] ?: RarityStyle(MistGray, "?")
    Text(
        text = style.label,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(MoyunShapes.Xs)
            .background(Brush.verticalGradient(style.gradient))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/**
 * 领域标签：领域色 + 文字双编码。v2 胶囊形 + 染色底（色块减淡，文字可读性优先）。
 */
@Composable
fun DomainTag(domain: Domain, modifier: Modifier = Modifier) {
    val color = domainColor(domain)
    Text(
        text = "${domain.code} ${domain.label}",
        color = color,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        modifier = modifier
            .clip(MoyunShapes.Pill)
            .background(color.copy(alpha = 0.13f))
            .border(Strokes.Hair, color.copy(alpha = 0.35f), MoyunShapes.Pill)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

// ============================ 立绘与头像 ============================

/**
 * 按 [artKey] 加载名士立绘（`drawable-nodpi/{artKey}.jpg`，见墨韵算力录-名士素材规格.md）。
 * 未出图返回 null → 走山水剪影占位（v2）。查表失败不崩、不报错。
 */
@Composable
private fun rememberScholarArt(artKey: String): Painter? {
    if (artKey.isBlank()) return null
    val context = LocalContext.current
    val resId = remember(artKey) {
        context.resources.getIdentifier(artKey, "drawable", context.packageName)
    }
    return if (resId != 0) painterResource(resId) else null
}

/**
 * 程序化占位立绘 v2（21A.4 / 素材规格第五节）：渐变底 + 双层墨山剪影 + 描金月轮。
 * 山形用 seed 确定性偏移，6 位名士形态各异；AI 图到位后只换底图，框/文字不重做。
 */
@Composable
private fun MountainPlaceholder(
    title: String,
    paletteSeed: Int,
    showName: Boolean
) {
    val palette = PlaceholderArt.paletteFor(paletteSeed)
    val base = Color(palette.light)
    val mid = Color(palette.mid)
    val dark = Color(palette.dark)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(dark, mid, base)))
        // 远山（浅、高）与近山（深、低）：峰值随 seed 平移，保证每个名士剪影不同
        val shift = ((paletteSeed % 5) - 2) * w * 0.06f
        val farH = h * 0.58f
        val far = Path().apply {
            moveTo(0f, h); lineTo(0f, farH)
            quadraticBezierTo(w * 0.28f + shift, farH - h * 0.16f, w * 0.55f + shift * 0.5f, farH)
            quadraticBezierTo(w * 0.8f, farH + h * 0.06f, w, farH - h * 0.04f)
            lineTo(w, h); close()
        }
        drawPath(far, dark.copy(alpha = 0.45f))
        val nearH = h * 0.72f
        val near = Path().apply {
            moveTo(0f, h); lineTo(0f, nearH)
            quadraticBezierTo(w * 0.35f - shift, nearH - h * 0.14f, w * 0.7f - shift * 0.3f, nearH + h * 0.02f)
            quadraticBezierTo(w * 0.88f, nearH + h * 0.06f, w, nearH)
            lineTo(w, h); close()
        }
        drawPath(near, dark.copy(alpha = 0.75f))
        // 描金月轮（右上）
        drawCircle(GoldLight.copy(alpha = 0.55f), radius = w * 0.09f, center = Offset(w * 0.76f, h * 0.22f))
        drawCircle(Gold.copy(alpha = 0.25f), radius = w * 0.14f, center = Offset(w * 0.76f, h * 0.22f))
    }
    if (showName) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = title.take(4),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

/**
 * 名士立绘（卡面）：AI 图优先（artKey），山水剪影占位兜底。
 * v2.1：底部暗角保证姓名可读；UR/SSR 对角高光条；稀有度描边 2dp。
 */
@Composable
fun ScholarPortrait(
    title: String,
    rarity: Rarity,
    paletteSeed: Int,
    modifier: Modifier = Modifier,
    showName: Boolean = true,
    artKey: String = ""
) {
    val art = rememberScholarArt(artKey)
    val style = RarityStyles[rarity] ?: RarityStyle(MistGray, "?")
    Box(
        modifier = modifier
            .clip(MoyunShapes.Md)
            .background(Color(PlaceholderArt.paletteFor(paletteSeed).dark))
            .border(Strokes.Accent, style.color, MoyunShapes.Md)
    ) {
        if (art != null) {
            Image(
                painter = art,
                contentDescription = null,   // 名称语义由外层卡片合并播报，图不单独念
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            MountainPlaceholder(title, paletteSeed, showName = false)
        }
        // 对角高光条：稀有度越高越亮（UR/SSR 才可见）
        if (rarity == Rarity.UR || rarity == Rarity.SSR) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color.Transparent)
                        )
                    )
            )
        }
        // 内侧暗角：贴底渐变，让名字压得住（AI 图与占位同规则）
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)),
                        startY = Float.POSITIVE_INFINITY,
                        endY = 0f
                    )
                )
        )
        if (showName) {
            // 姓名压底（不是压中央）：AI 立绘脸部在画幅上 1/3，中央压字会挡脸
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Text(
                    text = title.take(4),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
        }
    }
}

/** 圆形小头像（编队/列表用）。v2：立绘裁圆 + 稀有度渐变描边环；无图回退渐变。 */
@Composable
fun ScholarAvatar(
    title: String,
    rarity: Rarity,
    paletteSeed: Int,
    modifier: Modifier = Modifier,
    artKey: String = ""
) {
    val art = rememberScholarArt(artKey)
    val palette = PlaceholderArt.paletteFor(paletteSeed)
    val style = RarityStyles[rarity] ?: RarityStyle(MistGray, "?")
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(palette.light), Color(palette.dark))))
            .border(Strokes.Accent, style.color, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (art != null) {
            Image(
                painter = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(title.take(1), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

// ============================ 战斗卡 ============================

/**
 * 名士战斗横条卡片：头像(占位) + 名称 + 血条 + 怒气槽。
 * v2：稀有度渐变细边（UR 金）、可释放怒气技时金框、败退态降饱和。
 */
@Composable
fun ScholarBattleCard(
    state: BattleScholarState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val down = state.isDown
    val style = RarityStyles[state.rarity] ?: RarityStyle(MistGray, "?")
    val accent = if (state.canUltimate) Gold else style.color
    Column(
        modifier = modifier
            .shadow(Elevation.Card, MoyunShapes.Md)
            .clip(MoyunShapes.Md)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                if (state.canUltimate) Strokes.Accent else Strokes.Hair,
                accent,
                MoyunShapes.Md
            )
            .padding(Spacing.Sm + 2.dp)
            // 一张卡里同时有头像、名称、血条、怒气：合并成一个语义节点，
            // 否则 TalkBack 要滑 4 次才读完一名名士
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append("${state.name}，血量 ${state.hp} / ${state.maxHp}")
                    if (down) append("，已败退")
                    if (state.canUltimate) append("，怒气已满")
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            ScholarPortrait(
                title = state.name,
                rarity = state.rarity,
                paletteSeed = state.paletteSeed,
                modifier = Modifier.size(52.dp),
                artKey = state.artKey
            )
            if (down) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.55f), MoyunShapes.Md),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "败退",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.Xs))
        Text(
            state.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            color = if (down) TextTertiary else MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(Spacing.Xxs))
        HpBar(state.hp, state.maxHp, if (down) MistGray else JadeGreen, announce = false)
        Spacer(Modifier.height(3.dp))
        RageBar(state.rage, 150, announce = false)
    }
}

// ============================ 战斗反馈 ============================

/**
 * 伤害飘字（带出现动画；P2-1 减少动效时改为静止显示）。
 * v2：文字描边（深浅底都读得清），暴击加大。
 */
@Composable
fun FloatingDamage(
    text: String,
    kind: FloatingText.Kind,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = LocalReduceMotion.current
) {
    val color = when (kind) {
        FloatingText.Kind.DAMAGE -> Gold
        FloatingText.Kind.CRIT -> CinnabarLight
        FloatingText.Kind.HEAL -> JadeLight
        FloatingText.Kind.HURT -> CinnabarLight
        FloatingText.Kind.RAGE -> RageOrange
        FloatingText.Kind.MISS -> MistGray
    }
    val offset = if (reduceMotion) 0.dp else {
        val animated by animateDpAsState(targetValue = (-40).dp, animationSpec = tween(700), label = "float")
        animated
    }
    Text(
        text = text,
        color = color,
        fontWeight = FontWeight.Bold,
        fontSize = if (kind == FloatingText.Kind.CRIT) 26.sp else 22.sp,
        style = MaterialTheme.typography.titleLarge.copy(
            shadow = androidx.compose.ui.graphics.Shadow(
                color = Color.Black.copy(alpha = 0.55f),
                offset = androidx.compose.ui.geometry.Offset(1f, 1f),
                blurRadius = 3f
            )
        ),
        modifier = modifier.offset(y = offset)
    )
}

// ============================ 倒计时 ============================

/**
 * 倒计时环（题干卡右上角）。v2：双层环（轨道 + 进度弧 + 圆头端点），紧迫转朱砂。
 */
@Composable
fun CountdownRing(progress: Float, modifier: Modifier = Modifier) {
    val p = progress.coerceIn(0f, 1f)
    val color = if (p > 0.3f) JadeGreen else Cinnabar
    Box(
        modifier
            .size(36.dp)
            .semantics(mergeDescendants = true) {
                // 环本身没有文字语义，只说「剩余 62%」；倒计时紧迫时补一句提醒
                contentDescription = "本题剩余时间 ${(p * 100).toInt()}%" +
                    if (p <= 0.3f) "，即将超时" else ""
            },
        contentAlignment = Alignment.Center
    ) {
        CircularGauge(progress = p, color = color)
        Text(
            "${(p * 100).toInt()}",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun CircularGauge(progress: Float, color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension / 2f * 0.8f
        drawCircle(color = SurfaceSunken, radius = r)
        drawCircle(color = color.copy(alpha = 0.16f), radius = r)
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 360f * progress,
            useCenter = false,
            style = Stroke(width = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        )
    }
}
