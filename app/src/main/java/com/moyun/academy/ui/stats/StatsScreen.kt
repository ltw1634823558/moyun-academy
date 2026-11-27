package com.moyun.academy.ui.stats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh

/** 统计页（20 节 / P1-14）：战斗记录 + 掌握度分布 + 领域均值。 */
@Composable
fun StatsScreen(
    onOpenPractice: () -> Unit = {},
    vm: StatsViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("统计 · 学习轨迹", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, contentDescription = "刷新") }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("学习场次", "${ui.sessionCount}", Modifier.weight(1f))
            StatCard("累计答题", "${ui.totalAnswered}", Modifier.weight(1f))
            StatCard("平均正确率", "${(ui.accuracy * 100).toInt()}%", Modifier.weight(1f))
        }


        // P13：复习负荷预测——只读投影当前 SRS 排期，与设置页「一键分摊」形成决策闭环
        if (ui.forecast != null) {
            ui.heatmap?.let { hm ->
                com.moyun.academy.ui.components.HeatmapCard(
                    heatmap = hm,
                    dailyGoal = ui.dailyGoal,
                    todayAnswered = ui.todayAnswered
                )
                Spacer(Modifier.height(12.dp))
            }
            com.moyun.academy.ui.components.ForecastCard(result = ui.forecast!!)
        }

        // P14：学习诊断——真实逐题正确率，一键预填专练配置
        if (ui.diagnosis != null) {
            com.moyun.academy.ui.components.DiagnosisCard(
                result = ui.diagnosis!!,
                // 诊断卡的「按此建议专练」直达练习页；具体预填由练习页自己决定
                onApply = { onOpenPractice() }
            )
        }

        // P15：研习台账——真实作答聚合成的连续天数与每日热力（设计方案承诺的「连续复习」底层能力）
        if (ui.habit != null) {
            com.moyun.academy.ui.components.HabitCard(result = ui.habit!!)
        }

        // P37：学习曲线——设计 19 ④ 承诺的统计页第三块，按周真实正确率而非掌握度快照
        if (ui.curve != null) {
            com.moyun.academy.ui.components.LearningCurveCard(result = ui.curve!!)
        }



        Text("掌握度分布", style = MaterialTheme.typography.titleMedium)
        val bucketTotal = ui.masteryBuckets.sumOf { it.count }.coerceAtLeast(1)
        ui.masteryBuckets.forEach { b ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(b.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${b.count} KP", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { b.count.toFloat() / bucketTotal }, Modifier.fillMaxWidth())
        }

        Text("领域平均掌握度", style = MaterialTheme.typography.titleMedium)
        ui.domainMastery.forEach { d ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${d.domain.code} ${d.domain.label}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${(d.avgMastery * 100).toInt()}%（${d.count} KP）", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { d.avgMastery }, Modifier.fillMaxWidth())
        }

    }
}


@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
