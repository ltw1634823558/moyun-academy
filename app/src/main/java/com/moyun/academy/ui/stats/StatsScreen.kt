package com.moyun.academy.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.domain.DiagnosisEngine
import com.moyun.academy.ui.components.FadeSlideIn
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.PageHero
import com.moyun.academy.ui.components.SectionHeader
import com.moyun.academy.ui.components.TopBarAction
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular

/**
 * 统计页（详情页骨架）：页头（总量 + 三格数据）→ 现在（负荷/热力/诊断）→ 台账/曲线 → 分布。
 * 旧版一上来就是三张指标卡 + 一堆散块；这里先把「过去 / 现在 / 未来」的结论提到最前。
 */
@Composable
fun StatsScreen(
    /** 「按此建议专练」：带上诊断给出的建议，练习页据此预填（null = 只打开练习页）。 */
    onOpenPractice: (DiagnosisEngine.Recommendation?) -> Unit = {},
    vm: StatsViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val s = LocalMoyunSurfaces.current

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = MSpace.gutter.dp, end = MSpace.gutter.dp,
            top = MSpace.xs.dp, bottom = MSpace.xxl.dp
        ),
        verticalArrangement = Arrangement.spacedBy(MSpace.md.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "统计",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(horizontal = MSpace.sm.dp)
                )
                TopBarAction(Icons.Rounded.Refresh, "刷新") { vm.refresh() }
            }
        }
        ui.error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
        item {
            PageHero(
                title = "学习轨迹",
                subtitle = "过去 · 现在 · 未来，都从真实作答里算",
                stats = listOf(
                    "${ui.sessionCount}" to "学习场次",
                    "${ui.totalAnswered}" to "累计答题",
                    "${(ui.accuracy * 100).toInt()}%" to "平均正确率"
                )
            )
            Spacer(Modifier.height(MSpace.lg.dp))
        }

        // ── 现在 ──
        item {
            SectionHeader("现在的负荷")
            if (ui.forecast != null) {
                FadeSlideIn {
                    com.moyun.academy.ui.components.ForecastCard(result = ui.forecast!!)
                }
            } else {
                GlassSurface(tier = GlassTier.card) {
                    Text(
                        "还没有排期数据",
                        style = MaterialTheme.typography.bodySmall,
                        color = s.textTertiary,
                        modifier = Modifier.padding(MSpace.lg.dp)
                    )
                }
            }
        }

        // ── 台账 ──
        item {
            SectionHeader("研习台账")
            ui.heatmap?.let { hm ->
                FadeSlideIn {
                    com.moyun.academy.ui.components.HeatmapCard(
                        heatmap = hm,
                        dailyGoal = ui.dailyGoal,
                        todayAnswered = ui.todayAnswered
                    )
                }
            }
            if (ui.habit != null) {
                Spacer(Modifier.height(MSpace.md.dp))
                FadeSlideIn {
                    com.moyun.academy.ui.components.HabitCard(result = ui.habit!!)
                }
            }
        }

        // ── 诊断 ──
        if (ui.diagnosis != null) {
            item {
                SectionHeader("学习诊断")
                FadeSlideIn {
                    com.moyun.academy.ui.components.DiagnosisCard(
                        result = ui.diagnosis!!,
                        // 把诊断的建议原样带过去，而不是打开一张空白练习表单
                        onApply = { onOpenPractice(ui.diagnosis?.recommendation) }
                    )
                }
            }
        }

        // ── 曲线 ──
        if (ui.curve != null) {
            item {
                SectionHeader("学习曲线")
                FadeSlideIn {
                    com.moyun.academy.ui.components.LearningCurveCard(result = ui.curve!!)
                }
            }
        }

        // ── 掌握度分布 ──
        item {
            SectionHeader("掌握度分布")
            GlassSurface(tier = GlassTier.card) {
                val bucketTotal = ui.masteryBuckets.sumOf { it.count }.coerceAtLeast(1)
                Column(Modifier.padding(MSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ui.masteryBuckets.forEach { b ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                b.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = s.textTertiary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${b.count} KP",
                                style = MaterialTheme.typography.labelMedium.tabular,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        LinearProgressIndicator(
                            progress = { b.count.toFloat() / bucketTotal },
                            modifier = Modifier.fillMaxWidth().height(4.dp),
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    }
                }
            }
        }

        // ── 领域均值 ──
        item {
            SectionHeader("领域平均掌握度")
            GlassSurface(tier = GlassTier.card) {
                Column(Modifier.padding(MSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ui.domainMastery.forEach { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                d.domain.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${(d.avgMastery * 100).toInt()}% · ${d.count} KP",
                                style = MaterialTheme.typography.labelMedium.tabular,
                                color = s.textTertiary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { d.avgMastery },
                            modifier = Modifier.fillMaxWidth().height(4.dp),
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    }
                }
            }
        }
    }
}
