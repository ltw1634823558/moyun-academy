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
import com.moyun.academy.ui.theme.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.ui.theme.GoldLight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
            IconButton(onClick = { vm.refresh() }) { Icon(MoyunIcons.Refresh, contentDescription = "刷新") }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("总战斗", "${ui.totalBattles}", Modifier.weight(1f))
            StatCard("胜场", "${ui.totalWins}", Modifier.weight(1f))
            StatCard("平均正确率", "${(ui.avgAccuracy * 100).toInt()}%", Modifier.weight(1f))
        }

        // P12：学者境界——把累计学习成果呈现为一个可追逐的国风学衔
        if (ui.realm != null) {
            Text("学者境界", style = MaterialTheme.typography.titleMedium)
            com.moyun.academy.ui.components.RealmDetailCard(realm = ui.realm!!)
        }

        // P13：复习负荷预测——只读投影当前 SRS 排期，与设置页「一键分摊」形成决策闭环
        if (ui.forecast != null) {
            com.moyun.academy.ui.components.ForecastCard(result = ui.forecast!!)
        }

        // P14：学习诊断——真实逐题正确率，一键预填专练配置
        if (ui.diagnosis != null) {
            com.moyun.academy.ui.components.DiagnosisCard(
                result = ui.diagnosis!!,
                onApply = { if (vm.applyRecommendation()) onOpenPractice() }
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

        // 本周挑战（P2-5）：每周一自动开新一组，完成后发花诏令
        if (ui.weeklyAchievements.isNotEmpty()) {
            Text("本周挑战", style = MaterialTheme.typography.titleMedium)
            ui.weeklyAchievements.forEach { a -> AchievementRow(a) }
        }

        // 长期成就
        Text("成就 ${ui.unlockedCount}/${ui.permanentAchievements.size + ui.weeklyAchievements.size}", style = MaterialTheme.typography.titleMedium)
        ui.permanentAchievements.forEach { a -> AchievementRow(a) }

        Text("掌握度分布", style = MaterialTheme.typography.titleMedium)
        ui.masteryBuckets.forEach { (label, count) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("$count KP", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { (count.toFloat() / ui.masteryBuckets.sumOf { it.second }.coerceAtLeast(1)) }, Modifier.fillMaxWidth())
        }

        Text("领域平均掌握度", style = MaterialTheme.typography.titleMedium)
        ui.domainMastery.forEach { (label, avg, count) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${(avg * 100).toInt()}%（$count KP）", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { avg }, Modifier.fillMaxWidth())
        }

        Text("最近战斗", style = MaterialTheme.typography.titleMedium)
        if (ui.recent.isEmpty()) {
            Text("尚无战斗记录，去主页开始一场战斗吧。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ui.recent.forEach { r ->
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (r.win) "胜" else "负", color = if (r.win) GoldLight else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                    Column(Modifier.weight(1f)) {
                        Text("正确 ${r.correct}/${r.total} · 连击 ×${r.maxCombo} · 正确率 ${(r.accuracy * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Text(SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(r.endedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementRow(a: AchievementUi) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (a.unlocked) "✓ ${a.title}" else a.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (a.unlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text("${a.progress}/${a.target}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(
                progress = { if (a.target == 0) 1f else (a.progress.toFloat() / a.target).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Text(a.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = GoldLight, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
