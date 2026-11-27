package com.moyun.academy.ui.home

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
 * 主页（替代原 HomeScreen）。
 *
 * 保留：到期卡数、开始学习、八领域进度、今日作答、入口（练习/错题本/卡组/图鉴）。
 * 移除：书院等级/体力/金币门头、连续天数徽标、学者境界、任务/挑战卡。
 */
@Composable
fun HomeScreen(
    onStartStudy: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenWrongBook: () -> Unit,
    onOpenDecks: () -> Unit,
    onOpenCodex: () -> Unit,
    vm: HomeViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        item { Text("墨韵学习", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item { Spacer(Modifier.height(16.dp)) }

        // 今日概览
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        if (ui.dueCount > 0) "有 ${ui.dueCount} 张卡到期" else "今日已完成复习",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "今日已答 ${ui.todayAnswered} 题 · 正确 ${ui.todayCorrect} 题",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

        // 总体进度
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("知识点", "${ui.masteredKp}/${ui.totalKp}", Modifier.weight(1f))
                StatTile("题库", "${ui.totalCards}", Modifier.weight(1f))
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
        item { Text("入口", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        item { Spacer(Modifier.height(8.dp)) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EntryTile("专项练习", onOpenPractice, Modifier.weight(1f))
                EntryTile("错题本", onOpenWrongBook, Modifier.weight(1f))
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EntryTile("我的卡组", onOpenDecks, Modifier.weight(1f))
                EntryTile("图鉴", onOpenCodex, Modifier.weight(1f))
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
        item { Text("八领域进度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        item { Spacer(Modifier.height(8.dp)) }

        items(ui.domains) { p ->
            DomainRow(p)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(12.dp)) {
        Column(
            Modifier.padding(14.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun EntryTile(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(52.dp)) { Text(label) }
}

@Composable
private fun DomainRow(p: DomainProgress) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text("${p.domain.code} ${p.domain.label}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Text(
                    "${p.mastered}/${p.total}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { p.ratio },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
