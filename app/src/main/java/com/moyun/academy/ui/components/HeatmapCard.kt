package com.moyun.academy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.moyun.academy.core.domain.StudyHeatmap

/**
 * 学习热力图卡片：GitHub 风格年度日历 + 连续打卡 streak + 今日进度。
 *
 * 网格按卡片**实际宽度**决定显示几周（每格 10dp、间距 2dp），优先保留最近的几周。
 * 旧实现固定 53 周 ≈ 634dp，手机上一行放不下：Row 会把靠后的格子压成 0 宽，
 * 而靠后的正好是最近二十几周（含今天）——于是卡片写着「共 1 天有学习」，网格里却看不到任何着色格。
 */
@Composable
fun HeatmapCard(
    heatmap: StudyHeatmap.HeatmapResult,
    dailyGoal: Int,
    todayAnswered: Int,
    modifier: Modifier = Modifier
) {
    // 热力图配色原先写死浅色（空位是近白方块）：深色下会变成一块刺眼的白色网格，
    // 反倒把旁边的正文压得看不清。这里按主题底色亮度切换两套色阶。
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val cellSize = 10.dp
    val cellGap = 2.dp

    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
            // 一行放得下的周数；至少留 20 周（约半年），最宽 53 周（整年）
            val weeks = ((maxWidth + cellGap) / (cellSize + cellGap)).toInt().coerceIn(20, 53)
            Column {
                // 顶部：streak + 今日进度
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("学习热力图", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "🔥 连续打卡 ${heatmap.streak} 天 · 最长 ${heatmap.bestStreak} 天",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (dailyGoal > 0) {
                        val progress = (todayAnswered.toFloat() / dailyGoal).coerceIn(0f, 1f)
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "$todayAnswered / $dailyGoal",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (todayAnswered >= dailyGoal) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.width(80.dp).height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                // 热力图网格：只取放得下的最近 weeks*7 天（从旧到新），列 = 周、行 = 周内第几天
                val visible = heatmap.cells.takeLast(weeks * 7)
                Column {
                    for (row in 0 until 7) {
                        Row(horizontalArrangement = Arrangement.spacedBy(cellGap)) {
                            for (week in 0 until weeks) {
                                val cell = visible.getOrNull(week * 7 + row)
                                HeatCell(cell?.level ?: 0, cellSize, dark)
                            }
                        }
                        if (row < 6) Spacer(Modifier.height(cellGap))
                    }
                }
                Spacer(Modifier.height(8.dp))

                // 图例
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("少", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    for (level in 0..4) {
                        Box(Modifier.size(cellSize).clip(RoundedCornerShape(2.dp)).background(heatColor(level, dark)))
                        Spacer(Modifier.width(2.dp))
                    }
                    Spacer(Modifier.width(2.dp))
                    Text("多", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "近 $weeks 周 · 共 ${heatmap.cells.count { it.count > 0 }} 天有学习",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun HeatCell(level: Int, size: Dp, dark: Boolean) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(2.dp))
            .background(heatColor(level, dark))
    )
}

private fun heatColor(level: Int, dark: Boolean): Color = if (dark) {
    // 深色：空位用比卡片略深的灰，等级用低饱和的青绿，避免白色方块抢视觉。
    when (level) {
        0 -> Color(0xFF39404D)
        1 -> Color(0xFF356247)
        2 -> Color(0xFF47855C)
        3 -> Color(0xFF5CA873)
        else -> Color(0xFF7ED197)
    }
} else {
    when (level) {
        0 -> Color(0xFFEBEDF0)
        1 -> Color(0xFF9BE9A8)
        2 -> Color(0xFF40C463)
        3 -> Color(0xFF30A14E)
        else -> Color(0xFF216E39)
    }
}
