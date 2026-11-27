package com.moyun.academy.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.LearningCurveEngine
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * P37 学习曲线卡（自然周正确率）。
 *
 * 绘制约定（把「没学」和「全错」彻底分开）：
 *  - 空白周没有点、也不连线，绝不当作 0% 画到横轴上；
 *  - 实心点 = 当周作答数达到样本门槛，空心点 = 有作答但样本不足；
 *  - 只在相邻两周都有点时连线，跨空档不补线（不暗示连续进步/退步）；
 *  - 纯静态 Canvas，无动画，天然兼容「减少动效」。
 */
@Composable
fun LearningCurveCard(
    result: LearningCurveEngine.Result,
    modifier: Modifier = Modifier
) {
    val points = result.points
    val summary = buildString {
        append("学习曲线。").append(result.headline)
        append("近 ${result.weeks} 周真实作答 ${result.totalAnswers} 题，")
        append("整体正确率 ${(result.overallRate * 100).toInt()}%，达标周 ${result.reliableWeeks} 个。")
        points.forEach {
            append("${labelOf(it.startEpochDay)} ")
            append(if (it.total == 0) "无作答；" else "${(it.rate!! * 100).toInt()}%（${it.total} 题）；")
        }
    }

    Card(modifier.semantics { contentDescription = summary }, shape = RoundedCornerShape(12.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "学习曲线",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    trendLabel(result.trend),
                    color = trendColor(result.trend),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                result.headline,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CurveStat("窗口作答", "${result.totalAnswers} 题", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                CurveStat("达标周", "${result.reliableWeeks}/${result.weeks}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                CurveStat(
                    "整体正确率",
                    "${(result.overallRate * 100).toInt()}%",
                    MaterialTheme.colorScheme.onSurface,
                    Modifier.weight(1f)
                )
            }

            val lineColor = trendColor(result.trend)
            // Canvas 绘制 lambda 不是 @Composable 上下文，颜色必须先在作用域内取好
            val gridColor = MaterialTheme.colorScheme.outlineVariant
            Canvas(Modifier.fillMaxWidth().height(118.dp)) {
                val inset = 10.dp.toPx()
                val usableW = (size.width - inset * 2).coerceAtLeast(1f)
                val top = 10.dp.toPx()
                val bottom = size.height - 10.dp.toPx()
                val usableH = (bottom - top).coerceAtLeast(1f)

                // 0 / 50 / 100% 三条参考线：只标刻度，不代替真实数据点
                for (tick in floatArrayOf(0f, 0.5f, 1f)) {
                    val y = bottom - usableH * tick
                    drawLine(
                        color = gridColor,
                        start = Offset(inset, y),
                        end = Offset(size.width - inset, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val n = points.size
                val step = if (n > 1) usableW / (n - 1) else 0f
                val xOf: (Int) -> Float = { i -> inset + if (n > 1) step * i else usableW / 2f }
                val yOf: (Float) -> Float = { rate -> bottom - usableH * rate.coerceIn(0f, 1f) }

                // 折线只连接相邻且都有数据的两周；跨空档断线，避免把「没学」读成「退步」
                for (i in 0 until n - 1) {
                    val a = points[i].rate
                    val b = points[i + 1].rate
                    if (a != null && b != null) {
                        drawLine(
                            color = lineColor,
                            start = Offset(xOf(i), yOf(a)),
                            end = Offset(xOf(i + 1), yOf(b)),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }

                points.forEachIndexed { i, point ->
                    val rate = point.rate ?: return@forEachIndexed
                    val center = Offset(xOf(i), yOf(rate))
                    if (point.reliable) {
                        drawCircle(color = lineColor, radius = 5.dp.toPx(), center = center)
                    } else {
                        drawCircle(
                            color = lineColor,
                            radius = 5.dp.toPx(),
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                points.forEach {
                    Text(
                        labelOf(it.startEpochDay),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (it.isCurrent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text(
                "来源：真实逐题作答（battle_answers）。实心＝样本达标，空心＝样本不足，空白＝该周未作答；" +
                    "没有历史掌握度快照，因此不画「掌握度曲线」。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CurveStat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun trendLabel(trend: LearningCurveEngine.Trend): String = when (trend) {
    LearningCurveEngine.Trend.UP -> "上升"
    LearningCurveEngine.Trend.DOWN -> "回落"
    LearningCurveEngine.Trend.FLAT -> "持平"
    LearningCurveEngine.Trend.INSUFFICIENT -> "样本不足"
}

@Composable
private fun trendColor(trend: LearningCurveEngine.Trend): Color = when (trend) {
    LearningCurveEngine.Trend.UP -> MaterialTheme.colorScheme.primary
    LearningCurveEngine.Trend.DOWN -> MaterialTheme.colorScheme.error
    LearningCurveEngine.Trend.FLAT -> MaterialTheme.colorScheme.tertiary
    LearningCurveEngine.Trend.INSUFFICIENT -> MaterialTheme.colorScheme.outline
}

private fun labelOf(startEpochDay: Long): String =
    LocalDate.ofEpochDay(startEpochDay).format(DateTimeFormatter.ofPattern("MM/dd"))
