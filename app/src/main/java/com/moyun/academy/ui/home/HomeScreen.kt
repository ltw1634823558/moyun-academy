package com.moyun.academy.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import com.moyun.academy.ui.components.EmptyHint
import com.moyun.academy.ui.components.MetricTile

/**
 * 主页（布局优化版）。
 *
 * 信息层级：今日主行动 → 总体指标 → 快捷入口（横滑）→ 八领域进度（可点击直接按领域出题）。
 * 相比上一版：指标与卡片改用共享组件统一圆角/间距；入口由三行大按钮改为横滑胶囊，
 * 首屏即可看到领域进度；领域卡片给出百分比并可点击开练。
 */
@Composable
fun HomeScreen(
    onStartStudy: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenWrongBook: () -> Unit,
    onOpenDecks: () -> Unit,
    onOpenCodex: () -> Unit,
    onOpenGraph: () -> Unit = {},
    onOpenDomain: (com.moyun.academy.core.model.Domain) -> Unit = {},
    vm: HomeViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)
    ) {
        item {
            Text("墨韵学习", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "答题即复习，掌握度决定下次出现的时间",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
        }

        // 今日主行动
        item {
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        if (ui.dueCount > 0) "有 ${ui.dueCount} 张卡到期" else "今日复习已完成",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "今日已答 ${ui.todayAnswered} 题 · 正确 ${ui.todayCorrect} 题",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onStartStudy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (ui.dueCount > 0) "开始复习" else "继续学习") }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }

        // 总体指标
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile("${ui.masteredKp}/${ui.totalKp}", "已点亮知识点", Modifier.weight(1f))
                MetricTile("${ui.totalCards}", "题库总量", Modifier.weight(1f))
                MetricTile("${ui.todayAnswered}", "今日答题", Modifier.weight(1f))
            }
        }

        item { Spacer(Modifier.height(18.dp)) }

        // 快捷入口
        item {
            Text("快捷入口", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            // 图谱放在最前：它是最需要「一眼能看到入口」的功能；其余按使用频率排序。
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { AssistChip(onClick = onOpenGraph, label = { Text("知识图谱") }) }
                item { AssistChip(onClick = onOpenPractice, label = { Text("专项练习") }) }
                item { AssistChip(onClick = onOpenWrongBook, label = { Text("错题本") }) }
                item { AssistChip(onClick = onOpenDecks, label = { Text("我的卡组") }) }
                item { AssistChip(onClick = onOpenCodex, label = { Text("图鉴") }) }
            }
        }

        item { Spacer(Modifier.height(18.dp)) }

        item {
            Text("八领域进度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "点任一领域可直接按该领域出题",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
        }

        if (ui.domains.isEmpty()) {
            item { EmptyHint(if (ui.loading) "加载中…" else "暂无内容，请先在设置页导入内容包") }
        } else {
            items(ui.domains) { p ->
                DomainCard(p) { onOpenDomain(p.domain) }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DomainCard(p: DomainProgress, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${p.domain.code} ${p.domain.label}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${(p.ratio * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (p.ratio >= 0.8f) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { p.ratio },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "已点亮 ${p.mastered} / ${p.total} 个知识点",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
