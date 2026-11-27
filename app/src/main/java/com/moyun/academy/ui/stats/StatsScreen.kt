package com.moyun.academy.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * 统计页（G 模块全保留）。
 *
 * G1 掌握度分布 + 领域掌握度 | G2 学习诊断 | G3 研习台账 | G4 学习曲线 | G5 复习负荷预测
 */
@Composable
fun StatsScreen(vm: StatsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsState()

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        item { Text("学习统计", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        item { Spacer(Modifier.height(16.dp)) }

        // 总览
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("学习场次", "${ui.sessionCount}", Modifier.weight(1f))
                StatCard("累计答题", "${ui.totalAnswered}", Modifier.weight(1f))
                StatCard("正确率", "${(ui.accuracy * 100).toInt()}%", Modifier.weight(1f))
            }
        }

        item { Spacer(Modifier.height(16.dp)) }

        // G1 掌握度分布
        item {
            SectionCard("掌握度分布") {
                ui.masteryBuckets.forEach { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(b.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(72.dp))
                        LinearProgressIndicator(
                            progress = {
                                val max = ui.masteryBuckets.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
                                b.count.toFloat() / max
                            },
                            modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("${b.count}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(40.dp))
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }

        // G1 领域掌握度
        item {
            SectionCard("领域掌握度") {
                ui.domainMastery.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("${d.domain.code}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(32.dp))
                        Text("${(d.avgMastery * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(48.dp))
                        LinearProgressIndicator(
                            progress = { d.avgMastery },
                            modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("${d.count}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(40.dp))
                    }
                }
            }
        }

        // G2 学习诊断
        ui.diagnosis?.let { d ->
            item { Spacer(Modifier.height(12.dp)) }
            item {
                SectionCard("学习诊断") {
                    Text(d.headline, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "近 ${d.recentRate.let { (it * 100).toInt() }}% · 样本门槛未达标的领域不列结论",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (d.weakKps.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("薄弱知识点", style = MaterialTheme.typography.labelMedium)
                        d.weakKps.forEach { kp ->
                            Text("· ${kp.title}（掌握 ${(kp.mastery * 100).toInt()}%）", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // G5 复习负荷预测
        ui.forecast?.let { f ->
            item { Spacer(Modifier.height(12.dp)) }
            item {
                SectionCard("复习负荷预测") {
                    Text(
                        "逾期 ${f.overdue} 张（宿敌 ${f.overdueNemesis}）· 后续 ${f.later} 张 · 共 ${f.total} 张",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    f.days.forEach { day ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text("第 ${day.offset} 天", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(72.dp))
                            Text("${day.count} 张", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // G3 研习台账
        ui.habit?.let { h ->
            item { Spacer(Modifier.height(12.dp)) }
            item {
                SectionCard("研习台账") {
                    Text(
                        "当前连续 ${h.currentStreak} 天 · 最长 ${h.longestStreak} 天",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "今日 ${h.todayCount} 题 · 活跃 ${h.activeDays} 天 · 累计 ${h.totalAnswers} 题",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // G4 学习曲线
        ui.curve?.let { c ->
            item { Spacer(Modifier.height(12.dp)) }
            item {
                SectionCard("学习曲线（近 ${c.weeks} 周）") {
                    Text(c.headline, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "窗口内 ${c.totalAnswers} 题 · 整体正确率 ${(c.overallRate * 100).toInt()}% · 达标周 ${c.reliableWeeks}/${c.weeks}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    // 逐周条形：空档（rate=null）不画 0%，留空
                    c.points.forEach { p ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            val weekLabel = run {
                                val d = java.time.LocalDate.ofEpochDay(p.startEpochDay)
                                "%02d/%02d".format(d.monthValue, d.dayOfMonth)
                            }
                            Text(
                                weekLabel + if (p.isCurrent) "*" else "",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.width(64.dp)
                            )
                            val rate = p.rate
                            if (rate == null) {
                                Text("—", style = MaterialTheme.typography.bodySmall)
                            } else {
                                LinearProgressIndicator(
                                    progress = { rate },
                                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "${(rate * 100).toInt()}% (${p.total})",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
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

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
