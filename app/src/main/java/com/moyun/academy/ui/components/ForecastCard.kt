package com.moyun.academy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.ForecastResult

/**
 * P13：复习负荷预测卡。
 *
 * 把 [ForecastResult] 的未来 N 日到期曲线画成柱状图：
 *  - 峰值日描金、其余碧色，逾期单独用朱砂数字呈现（不混进「今天」）；
 *  - 纯静态布局，无动画——天然兼容「减少动效」开关；
 *  - 整卡一个 contentDescription，TalkBack 可一次读完负荷摘要。
 */
@Composable
fun ForecastCard(
    result: ForecastResult,
    modifier: Modifier = Modifier
) {
    val peak = result.peakOffset
    val maxCount = maxOf(1, result.peakCount)
    val todayText = "逾期 ${result.overdue}" +
        if (result.overdueNemesis > 0) "（宿敌 ${result.overdueNemesis}）" else ""
    val summary = buildString {
        append("复习负荷预测。")
        append(todayText).append("张。")
        if (peak >= 0) append("峰值 ${dayLabel(peak)} ${result.peakCount} 张。")
        append("未来七日共 ${result.days.sumOf { it.count }} 张到期。")
        if (result.later > 0) append("另有 ${result.later} 张排在七日之后。")
    }

    Card(
        modifier.semantics { contentDescription = summary },
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "复习负荷预测",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "未来 7 日排期投影",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ForecastStat("逾期", "${result.overdue}", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                ForecastStat(
                    "今日", "${result.days.firstOrNull()?.count ?: 0}",
                    MaterialTheme.colorScheme.primary, Modifier.weight(1f)
                )
                ForecastStat(
                    "峰值", if (peak >= 0) "${result.peakCount}" else "—",
                    MaterialTheme.colorScheme.tertiary, Modifier.weight(1f)
                )
            }

            // 柱状图：高度按峰值归一化；零到期保留一根矮基线，避免「消失」造成误读
            Row(
                Modifier.fillMaxWidth().height(120.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom
            ) {
                result.days.forEach { day ->
                    val ratio = day.count.toFloat() / maxCount
                    val barHeight = (18f + 84f * ratio).dp
                    val isPeak = day.offset == peak && peak >= 0
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (day.count > 0) {
                            Text(
                                "${day.count}",
                                fontSize = 11.sp,
                                fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Normal,
                                color = if (isPeak) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Box(
                            Modifier
                                .width(22.dp)
                                .height(barHeight)
                                .background(
                                    brush = Brush.verticalGradient(
                                        if (isPeak) listOf(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f))
                                        else listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                    ),
                                    shape = RoundedCornerShape(
                                        topStart = 5.dp, topEnd = 5.dp,
                                        bottomStart = 2.dp, bottomEnd = 2.dp
                                    )
                                )
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                result.days.forEach { day ->
                    Text(
                        dayLabel(day.offset),
                        fontSize = 11.sp,
                        color = if (day.offset == 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            val hint = when {
                result.overdue > 0 ->
                    "$todayText 张已逾期；可在设置页「复习排期」一键分摊到未来 7 天。"
                peak >= 0 && result.peakCount > 0 ->
                    "${dayLabel(peak)}有 ${result.peakCount} 张到期，可提前留些时间。"
                else -> "未来 7 日暂无排期，保持节奏。"
            }
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = if (result.overdue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ForecastStat(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 相对天数标签，零时区依赖（与 ForecastDay.offset 一一对应）。 */
internal fun dayLabel(offset: Int): String = when (offset) {
    0 -> "今天"
    1 -> "明天"
    2 -> "后天"
    else -> "+${offset}日"
}
