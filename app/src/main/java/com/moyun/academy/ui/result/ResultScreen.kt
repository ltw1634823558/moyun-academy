package com.moyun.academy.ui.result

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moyun.academy.ui.study.SettleUi

/**
 * 结算页（替代原 ResultScreen）。
 *
 * 保留：本场正确率、最高连击、逐题统计、回炉补漏说明、练习局提示。
 * 移除：书院经验/金币、名士经验、金叶子、好感、检定结论、BOSS 台词。
 */
@Composable
fun ResultScreen(settle: SettleUi, onContinue: () -> Unit) {
    val r = settle.result
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(
            if (r.accuracy >= 0.6f) "本场表现不错" else "继续加油",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        if (settle.practice) {
            Text(
                "练习模式：本场不计入复习排期与掌握度",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(20.dp))

        // 三项指标
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard("正确率", "${(r.accuracy * 100).toInt()}%", Modifier.weight(1f))
            MetricCard("答对", "${r.correct}/${r.total}", Modifier.weight(1f))
            MetricCard("最高连击", "${r.maxCombo}", Modifier.weight(1f))
        }

        Spacer(Modifier.height(20.dp))

        // 逐题明细
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("逐题结果", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                r.logs.forEachIndexed { i, log ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text("第 ${i + 1} 题", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.weight(1f))
                        Text(
                            if (log.correct) "正确" else "错误",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (log.correct) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // 回炉补漏
        if (settle.remediatedTitles.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("已回炉补漏", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "检测到这些前置知识点较薄弱，已提前加入复习：${settle.remediatedTitles.joinToString("、")}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("继续") }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(12.dp)) {
        Column(
            Modifier.padding(12.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}
