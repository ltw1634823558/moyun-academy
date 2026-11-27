package com.moyun.academy.ui.deck

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.usecase.DeckUseCase
import com.moyun.academy.ui.theme.Gold
import com.moyun.academy.ui.theme.InkBlack
import com.moyun.academy.ui.theme.MoyunIcons

/**
 * 自选卡组列表（P22，设计方案 19 节 DeckEditorScreen / 2.2「专项突破：自选卡组」）。
 *
 * 与「专项练习」的分工：练习是**临时**筛一片（整领域/整题型）就打，
 * 卡组是**攒下来反复用**的知识点集合（如「操作系统-进程调度」「面试高频 40 点」）。
 */
@Composable
fun DeckListScreen(
    onOpenEditor: (String) -> Unit,
    onStartBattle: () -> Unit,
    onBack: () -> Unit,
    vm: DeckListViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<DeckUseCase.DeckItem?>(null) }

    // 从编辑器/战斗返回时必须重拉：ViewModel 跟着返回栈活着，init 不会再跑一次。
    // 少了这一句，新建完卡组回来还是「还没有卡组」（真机第一轮就这么翻车了）。
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(MoyunIcons.Back, contentDescription = "返回") }
            Column(Modifier.weight(1f)) {
                Text("我的卡组", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "把要一起攻的知识点攒成一个组，随时开战。最多 ${ui.maxDecks} 个组。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (ui.loading) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Gold)
            }
        } else if (ui.items.isEmpty()) {
            Card(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("还没有卡组", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "比如「操作系统-进程调度」「面试高频 40 点」：选一批知识点存下来，考前反复刷同一批。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp)
            ) {
                items(ui.items, key = { it.id }) { item ->
                    DeckRow(
                        item = item,
                        onOpen = { onOpenEditor(item.id) },
                        onDelete = { pendingDelete = item },
                        onStart = { practice -> vm.start(item.id, practice, onStartBattle) }
                    )
                }
            }
        }

        // 提示条固定在底部：P20 的教训——反馈写在滚动内容末尾等于没有
        if (ui.message.isNotEmpty()) {
            Card(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ui.message, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.dismiss() }) { Text("知道了") }
                }
            }
        }

        Button(
            onClick = { onOpenEditor("") },
            enabled = ui.canCreate,
            modifier = Modifier.fillMaxWidth().height(50.dp).padding(bottom = 4.dp)
        ) {
            Text(
                if (ui.canCreate) "新建卡组" else "已达上限 ${ui.maxDecks} 个，先删一个不用的",
                fontWeight = FontWeight.Bold
            )
        }
        if (ui.items.isEmpty() && !ui.loading) {
            Spacer(Modifier.height(12.dp))
        }
    }

    pendingDelete?.let { deck ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除卡组「${deck.name}」？") },
            text = { Text("只删这个分组，知识点与复习进度不受影响。删了要重建得重新点一遍。") },
            confirmButton = {
                TextButton(onClick = { vm.delete(deck.id); pendingDelete = null }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun DeckRow(
    item: DeckUseCase.DeckItem,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onStart: (Boolean) -> Unit
) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        buildString {
                            append("${item.kpCount} 个知识点 · ${item.cardCount} 张卡")
                            append(" · 到期 ${item.dueCount}")
                            append(" · 平均掌握 ${(item.avgMastery * 100).toInt()}%")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onOpen) { Text("编辑") }
                TextButton(onClick = onDelete) { Text("删除") }
            }
            if (item.missingKps.isNotEmpty()) {
                Text(
                    "有 ${item.missingKps.size} 个知识点在当前内容包里找不到（换过内容包？），开战时会跳过",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { onStart(true) },
                    enabled = item.startable,
                    modifier = Modifier.weight(1f)
                ) { Text("自测 5 题") }
                Button(
                    onClick = { onStart(false) },
                    enabled = item.startable,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = InkBlack)
                ) { Text("计入复习排期", fontWeight = FontWeight.Bold) }
            }
            Text(
                if (item.startable) "自测不计排期、不动掌握度；计入复习会按真实结算排下一次复习。"
                else "组里还没有可用题目，先编辑补几个知识点。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
