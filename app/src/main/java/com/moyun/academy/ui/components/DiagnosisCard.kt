package com.moyun.academy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.DiagnosisEngine

/**
 * P14：学习诊断卡（真实逐题正确率）。
 *
 * 呈现：一句话结论 + 趋势 + 薄弱领域/题型（附题数，样本达标才出现）+ 一键预填专练。
 * 数据全部来自 battle_answers，不用掌握度猜正确率；样本不足时明确说「不足」，不编造结论。
 */
@Composable
fun DiagnosisCard(
    result: DiagnosisEngine.DiagnosisResult,
    onApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = buildString {
        append("学习诊断。").append(result.headline)
        append("最近正确率 ${(result.recentRate * 100).toInt()}%。")
        if (result.recommendation != null) append("可按建议开始专项练习。")
    }

    Card(modifier.semantics { contentDescription = summary }, shape = RoundedCornerShape(12.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "学习诊断",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TrendBadge(result.trend)
            }

            Text(
                result.headline,
                style = MaterialTheme.typography.bodyMedium,
                color = if (result.recommendation != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 两张榜单都是按正确率升序取前两名，里面可能有并不薄弱的项：
            // 榜上没有低于阈值的就别叫「薄弱」，否则 100% 的领域也挂在「薄弱领域」标题下面。
            if (result.domainStats.isNotEmpty()) {
                val anyWeak = result.domainStats.take(2).any { it.rate < DiagnosisEngine.WEAK_RATE }
                Text(
                    if (anyWeak) "薄弱领域（真实正确率）" else "各领域（真实正确率）",
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
                )
                result.domainStats.take(2).forEach { s ->
                    AccuracyRow(s.domain.label, s.rate, s.total, s.rate < DiagnosisEngine.WEAK_RATE)
                }
            }

            if (result.typeStats.isNotEmpty()) {
                val anyWeak = result.typeStats.take(2).any { it.rate < DiagnosisEngine.WEAK_RATE }
                Text(
                    if (anyWeak) "薄弱题型（真实正确率）" else "各题型（真实正确率）",
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
                )
                result.typeStats.take(2).forEach { s ->
                    AccuracyRow(
                        DiagnosisEngine.typeLabel(s.type), s.rate, s.total,
                        s.rate < DiagnosisEngine.WEAK_RATE
                    )
                }
            }

            if (result.weakKps.isNotEmpty()) {
                Text(
                    "掌握度偏低：${result.weakKps.joinToString("、") { it.title }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (result.recommendation != null) {
                Button(
                    onClick = onApply,
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text("按此建议专练", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TrendBadge(trend: DiagnosisEngine.Trend) {
    val (label, color) = when (trend) {
        DiagnosisEngine.Trend.UP -> "↑ 进步" to MaterialTheme.colorScheme.primary
        DiagnosisEngine.Trend.DOWN -> "↓ 退步" to MaterialTheme.colorScheme.error
        DiagnosisEngine.Trend.FLAT -> "→ 持平" to MaterialTheme.colorScheme.onSurfaceVariant
        DiagnosisEngine.Trend.INSUFFICIENT -> "样本不足" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        label,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp)).padding(6.dp)
    )
}

@Composable
private fun AccuracyRow(label: String, rate: Float, total: Int, weak: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                "${(rate * 100).toInt()}%（$total 题）",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (weak) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }
        LinearProgressIndicator(
            progress = { rate.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
