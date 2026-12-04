package com.moyun.academy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular

/**
 * 共享组件（旧页面的兼容层）。
 *
 * 2026-12 改版后，新页面用 [MoyunUI] 里的 GlassSurface / MoyunRow / PillButton；
 * 这里保留 SectionCard / MetricTile / ProgressRow / PageHeader 的**原签名**，
 * 内部换成雾蓝玻璃令牌，避免一次改完所有页面。新代码不要再用这些旧组件。
 */

/** 内容块卡片：统一圆角与内边距。 */
@Composable
fun SectionCard(
    title: String? = null,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassSurface(tier = GlassTier.card, modifier = modifier) {
        Column(Modifier.padding(MSpace.lg.dp)) {
            if (title != null || trailing != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (title != null) {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (subtitle != null) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalMoyunSurfaces.current.textTertiary
                            )
                        }
                    }
                    trailing?.invoke()
                }
                Spacer(Modifier.height(MSpace.md.dp))
            }
            content()
        }
    }
}

/** 指标块：数值在上、标签在下的紧凑统计格。 */
@Composable
fun MetricTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    val s = LocalMoyunSurfaces.current
    androidx.compose.material3.Surface(
        modifier = modifier,
        shape = MShape.lg,
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else s.cardFill,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, s.hairline)
    ) {
        Column(
            Modifier.padding(vertical = 12.dp, horizontal = 8.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.tabular,
                fontWeight = FontWeight.SemiBold,
                color = if (accent) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = s.textTertiary)
        }
    }
}

/** 一行「标签 + 进度条 + 计数」，用于领域/掌握度分布等。 */
@Composable
fun ProgressRow(
    label: String,
    value: Float,
    detail: String,
    modifier: Modifier = Modifier,
    labelWidth: Int = 84,
    barColor: Color? = null,
    crossAxisAlignment: Alignment.Vertical = Alignment.CenterVertically
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = crossAxisAlignment
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(labelWidth.dp)
        )
        LinearProgressIndicator(
            progress = { value.coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f).height(4.dp),
            color = barColor ?: MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
        Spacer(Modifier.width(10.dp))
        Text(
            detail,
            style = MaterialTheme.typography.labelSmall.tabular,
            color = LocalMoyunSurfaces.current.textTertiary,
            modifier = Modifier.width(64.dp)
        )
    }
}

/** 页面头：返回 + 标题 + 可选右侧动作。 */
@Composable
fun PageHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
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
            Spacer(Modifier.width(4.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(horizontal = MSpace.sm.dp)
        )
        actions()
    }
}

/** 空状态提示。 */
@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.fillMaxWidth().padding(vertical = 24.dp),
        style = MaterialTheme.typography.bodySmall,
        color = LocalMoyunSurfaces.current.textTertiary
    )
}

/** 状态点：三态/进度的小圆点，配一行说明。 */
@Composable
fun StatusDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.size(6.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalMoyunSurfaces.current.textTertiary)
    }
}
