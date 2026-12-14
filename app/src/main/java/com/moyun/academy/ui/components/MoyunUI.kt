package com.moyun.academy.ui.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.ui.theme.LocalMoyunReduceMotion
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MMotion
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular
import kotlinx.coroutines.delay

/** 玻璃层级：card 躺在静态背景上；chrome 浮在滚动内容上；pill 列表小件。 */
enum class GlassTier { card, chrome, sheet, pill }

/** 动效时长折算：用户/系统关闭动画时归零。 */
@Composable
fun motionMs(ms: Int): Int = if (LocalMoyunReduceMotion.current) 0 else ms

/**
 * 玻璃表面：半透明填充 + 0.5 发丝描边（+ chrome/sheet 外投影）。
 *
 * 和 dsh-Go 一样：**只有顶栏/输入条这类浮在滚动内容上的层**用更强的填充，
 * 列表里的卡片保持轻薄，避免“盒子套盒子”。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    tier: GlassTier = GlassTier.card,
    shape: RoundedCornerShape = when (tier) {
        GlassTier.chrome, GlassTier.sheet -> MShape.xl
        GlassTier.pill -> MShape.pill
        GlassTier.card -> MShape.lg
    },
    color: Color? = null,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val s = LocalMoyunSurfaces.current
    val fill = color ?: when (tier) {
        GlassTier.card -> s.cardFill
        GlassTier.chrome -> s.chromeFill
        GlassTier.sheet -> s.sheetFill
        GlassTier.pill -> s.chromeFill
    }
    val inner: @Composable () -> Unit = {
        Column(
            modifier = if (padding != null) Modifier.padding(padding) else Modifier,
            content = content
        )
    }
    // 玻璃填充不是 colorScheme 里的角色色，contentColorFor 会返回 Unspecified；
    // 若直接交给 Surface，它会让文字继承外层颜色（可能是黑色）。这里显式兜底。
    val contentColor = androidx.compose.material3.contentColorFor(fill).let {
        if (it == Color.Unspecified) MaterialTheme.colorScheme.onSurface else it
    }
    if (onClick != null) {
        Pressable(onClick = onClick) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = shape,
                color = fill,
                contentColor = contentColor,
                border = BorderStroke(0.5.dp, s.hairline),
                content = inner
            )
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = fill,
            contentColor = contentColor,
            border = BorderStroke(0.5.dp, s.hairline),
            content = inner
        )
    }
}

/**
 * 点击防抖：[windowMs] 内的第二次点击直接吞掉。
 *
 * 快速双击一张可点的卡片会连着触发两次 onClick——典型表现是同一个页面开了两层，返回要按两次。
 * 纯逻辑、不依赖 Compose，便于单测。
 */
internal class ClickDebounce(private val windowMs: Long = DEFAULT_WINDOW_MS) {
    private var lastAccepted: Long? = null

    /** 返回 true 表示这次点击应该放行。 */
    fun accept(now: Long): Boolean {
        val last = lastAccepted
        if (last != null && now - last < windowMs) return false
        lastAccepted = now
        return true
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 300L
    }
}

/** 可点的卡片/磁贴：按下缩到 0.97，松开回位（不越过 1）。300ms 内的重复点击不响应。 */
@Composable
fun Pressable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val debounce = remember { ClickDebounce() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = tween(durationMillis = motionMs(if (pressed) MMotion.pressMs else MMotion.quickMs)),
        label = "press-scale"
    )
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                onClick = { if (debounce.accept(android.os.SystemClock.uptimeMillis())) onClick() }
            )
    ) { content() }
}

/** 主操作胶囊：一屏至多一个。 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    leadingIcon: ImageVector? = null
) {
    val s = LocalMoyunSurfaces.current
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
        primary -> MaterialTheme.colorScheme.primary
        else -> s.chromeFill
    }
    val fg = when {
        !enabled -> s.textTertiary
        primary -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Pressable(onClick = onClick, enabled = enabled, modifier = modifier) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MShape.pill,
            color = bg,
            border = if (primary) null else BorderStroke(0.5.dp, s.hairline)
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
            }
        }
    }
}

/** 胶囊分段选择（设置分档、筛选）。 */
@Composable
fun SegmentedPill(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalMoyunSurfaces.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MShape.pill,
        color = s.chromeFill,
        border = BorderStroke(0.5.dp, s.hairline)
    ) {
        Row(Modifier.padding(3.dp)) {
            options.forEachIndexed { i, label ->
                val selected = i == selectedIndex
                val bg by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = tween(motionMs(MMotion.quickMs)),
                    label = "segment"
                )
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = MShape.pill,
                    color = bg,
                    tonalElevation = 0.dp
                ) {
                    Box(
                        Modifier
                            .clickable { onSelected(i) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** 搜索胶囊：设置/目录页顶部的唯一入口。 */
@Composable
fun SearchCapsule(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索"
) {
    val s = LocalMoyunSurfaces.current
    val source = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MShape.pill,
        color = s.chromeFill,
        border = BorderStroke(0.5.dp, s.hairline)
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = s.textTertiary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = s.textTertiary)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    interactionSource = source,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "清空",
                    tint = s.textTertiary,
                    modifier = Modifier.size(18.dp).clickable { onQueryChange("") }
                )
            }
        }
    }
}

/** 页头：返回 + 标题（44dp 高，和顶栏同一层）。 */
@Composable
fun MoyunTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = MSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Pressable(onClick = onBack) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = MSpace.sm.dp)
        )
        actions()
    }
}

/** 返回键：44dp 圆钮，全网统一（不再用「返回」文字按钮）。 */
@Composable
fun BackButton(onClick: () -> Unit) {
    Pressable(onClick = onClick) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/** 页头里的安静圆钮（刷新/更多），44dp。 */
@Composable
fun TopBarAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Pressable(onClick = onClick) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = description,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

/** 分组标题：小而淡。 */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier.fillMaxWidth().padding(bottom = MSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = LocalMoyunSurfaces.current.textTertiary,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelSmall, color = LocalMoyunSurfaces.current.textTertiary)
        }
    }
}

/**
 * 设置/列表行：左 32 圆底图标，主标题一行、副标题一行，右侧值或状态。
 * 单行 52 / 两行 64，行间不画线（靠留白分组）。
 */
@Composable
fun MoyunRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    value: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val s = LocalMoyunSurfaces.current
    val two = subtitle != null
    val body: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = (if (two) MSpace.rowTwoLine else MSpace.rowSingle).dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                val tint = iconTint ?: MaterialTheme.colorScheme.primary
                Box(
                    Modifier.size(32.dp).background(tint.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = s.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (value != null) {
                Text(value, style = MaterialTheme.typography.labelMedium, color = s.textTertiary)
            }
            trailing?.invoke()
        }
    }
    if (onClick != null) Pressable(onClick = onClick) { body() } else body()
}

/** 分组卡：一组行，卡片圆角 20，行之间不画线。 */
@Composable
fun SheetGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    GlassSurface(modifier = modifier, tier = GlassTier.card) { content() }
}

/** 空状态：一个图形 + 一句标题 + 至多一句说明/一个按钮。 */
@Composable
fun EmptyView(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val s = LocalMoyunSurfaces.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null) {
            Box(
                Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(16.dp))
        }
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = s.textTertiary)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            PillButton(actionLabel, onAction, modifier = Modifier.width(160.dp))
        }
    }
}

/** 状态点 + 一行状态文字。 */
@Composable
fun StatusDot(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalMoyunSurfaces.current.textTertiary)
    }
}

/** 数值：等宽数字 + 单位小一号/三级色。 */
@Composable
fun MetricValue(value: String, label: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    Column(modifier, horizontalAlignment = Alignment.Start) {
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall.tabular,
            fontWeight = FontWeight.SemiBold,
            color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalMoyunSurfaces.current.textTertiary)
    }
}

/**
 * 列表首次出现：淡入 + 上移 8dp，逐项错开 ≤30ms（最多前 8 项）。
 * 只在第一次出现时播一次。
 */
@Composable
fun FadeSlideIn(index: Int = 0, content: @Composable () -> Unit) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index.coerceIn(0, 8) * 30).toLong())
        appeared = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(motionMs(MMotion.standardMs), easing = LinearOutSlowInEasing),
        label = "fade-in"
    )
    val shift by animateDpAsState(
        targetValue = if (appeared) 0.dp else 8.dp,
        animationSpec = tween(motionMs(MMotion.standardMs), easing = LinearOutSlowInEasing),
        label = "slide-in"
    )
    Box(Modifier.graphicsLayer { this.alpha = alpha }.offset { androidx.compose.ui.unit.IntOffset(0, shift.roundToPx()) }) { content() }
}

/** 页头（详情页）：图形 + 标题 + 一行状态 + 2–3 个数据。 */
@Composable
fun PageHero(
    title: String,
    subtitle: String? = null,
    stats: List<Pair<String, String>> = emptyList(),
    leading: @Composable (() -> Unit)? = null
) {
    val s = LocalMoyunSurfaces.current
    Column(Modifier.fillMaxWidth().padding(horizontal = MSpace.gutter.dp)) {
        if (leading != null) {
            leading()
            Spacer(Modifier.height(12.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = s.textTertiary)
        }
        if (stats.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                stats.forEach { (value, label) ->
                    Column {
                        Text(
                            value,
                            style = MaterialTheme.typography.titleMedium.tabular,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(label, style = MaterialTheme.typography.labelSmall, color = s.textTertiary)
                    }
                }
            }
        }
    }
}
