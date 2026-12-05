package com.moyun.academy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.HabitCell
import com.moyun.academy.core.domain.HabitResult

/**
 * P15 研习台账卡（GitHub 贡献图风格热力网格）。
 *
 *  - 12 周 × 7 日，列=周、行=周一至周日；每格按当天作答数分档着色；
 *  - 今日加描边、未来日淡出（不参与统计）；
 *  - 顶部三枚概览：当前连续 / 历史最长 / 窗口活跃天数；
 *  - 纯静态布局，无动画——天然兼容「减少动效」；整卡一个 contentDescription。
 */
@Composable
fun HabitCard(
    result: HabitResult,
    modifier: Modifier = Modifier
) {
    val cells = result.cells
    val summary = buildString {
        append("研习台账。")
        append("当前连续 ${result.currentStreak} 天，历史最长 ${result.longestStreak} 天。")
        append("近 ${result.weeks} 周活跃 ${result.activeDays} 天，累计作答 ${result.totalAnswers} 题，单日最多 ${result.peakDayCount} 题。")
    }

    Card(
        modifier.semantics { contentDescription = summary },
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "研习台账",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "近 ${result.weeks} 周 · 每日作答热力",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HabitStat("当前连续", "${result.currentStreak} 天", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                HabitStat("历史最长", "${result.longestStreak} 天", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                HabitStat("活跃天数", "${result.activeDays} 天", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }

            // 热力网格：列=周（左旧右新），行=周一→周日。cell(r, w)=cells[r + w*7]
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 左侧星期标签（仅odd行标字，减少视觉噪音）
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val labels = listOf("一", "", "三", "", "五", "", "日")
                    labels.forEach { lb ->
                        Text(
                            lb,
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(12.dp).height(13.dp).wrapContentHeight(Alignment.CenterVertically)
                        )
                    }
                }
                for (w in 0 until result.weeks) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (r in 0 until 7) {
                            val idx = r + w * 7
                            if (idx < cells.size) HabitCellBox(cells[idx])
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${result.weeks} 周前",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("少", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // 与 HabitCellBox 同一套色阶（第四档原先是主色原样重复，图例里两格一模一样）
                        listOf(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            MaterialTheme.colorScheme.primary,
                            lerp(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, 0.5f),
                            MaterialTheme.colorScheme.tertiary
                        ).forEach { c ->
                            Box(Modifier.size(10.dp).background(c, RoundedCornerShape(2.dp)))
                        }
                    Text("多", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("今天", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            val hint = when {
                result.currentStreak >= 7 ->
                    "已连续研习 ${result.currentStreak} 天，笔耕不辍。"
                result.todayCount == 0 && result.currentStreak > 0 ->
                    "今日尚未作答；昨天起连续 ${result.currentStreak} 天，别断了。"
                result.totalAnswers == 0 ->
                    "开始答题后，这里会记录你每一天的用功痕迹。"
                else ->
                    "今日作答 ${result.todayCount} 题；坚持每日一练，连续天数自然累积。"
            }
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = if (result.currentStreak >= 7) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 单格：按作答量分档着色；今日描边、未来日淡出。 */
@Composable
private fun HabitCellBox(cell: HabitCell) {
    val base = when {
        cell.inFuture -> MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
        cell.count <= 0 -> MaterialTheme.colorScheme.surfaceVariant
        cell.count <= 2 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
        cell.count <= 5 -> MaterialTheme.colorScheme.primary
        // 6–9 题：主色与第三色的中间色（原先与上一档同色，四档只看得出三种）
        cell.count <= 9 -> lerp(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, 0.5f)
        else -> MaterialTheme.colorScheme.tertiary
    }
    val todayBorder = if (cell.isToday) Modifier.border(1.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(2.dp)) else Modifier
    Box(
        Modifier
            .size(13.dp)
            .then(todayBorder)
            .background(base, RoundedCornerShape(2.dp))
    )
}

@Composable
private fun HabitStat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
