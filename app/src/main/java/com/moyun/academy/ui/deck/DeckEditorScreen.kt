package com.moyun.academy.ui.deck

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.ui.theme.Gold
import com.moyun.academy.ui.theme.InkBlack
import com.moyun.academy.ui.theme.MoyunIcons

/**
 * 卡组编辑器（P22）：起名 + 按知识点勾选。
 *
 * 为什么按知识点而不是按卡片：634 张卡逐张点不现实，而「进程调度」这类目标天然是知识点粒度；
 * 卡片在开战时按 KP 动态展开，内容包补卡后卡组自动包含新卡，不需要重编。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeckEditorScreen(
    onBack: () -> Unit,
    vm: DeckEditorViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()

    // 保存成功即返回列表：列表会重新拉统计
    LaunchedEffect(ui.done) { if (ui.done) onBack() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(MoyunIcons.Back, contentDescription = "返回") }
            Text(
                if (ui.isNew) "新建卡组" else "编辑卡组",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                "已选 ${ui.selectedCount}/${ui.kpCap}",
                style = MaterialTheme.typography.labelLarge,
                color = if (ui.selectedCount >= ui.kpCap) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = ui.name,
                onValueChange = vm::setName,
                label = { Text("卡组名（最多 16 字）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = ui.query,
                onValueChange = vm::setQuery,
                label = { Text("搜索知识点（标题或编号）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::selectAllVisible) { Text("选中可见") }
                TextButton(onClick = vm::clearSelection) { Text("清空") }
                Spacer(Modifier.weight(1f))
                Text(
                    "共 ${ui.groups.sumOf { it.rows.size }} 条",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (ui.loading) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Gold)
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                ui.groups.forEach { group ->
                    stickyHeader(key = "h-${group.domain.code}") {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${group.domain.code} ${group.domain.label}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Gold
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${group.rows.count { it.kpId in ui.selected }}/${group.rows.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(group.rows, key = { it.kpId }) { row ->
                        KpPickItem(
                            row = row,
                            checked = row.kpId in ui.selected,
                            onToggle = { vm.toggle(row.kpId) }
                        )
                    }
                }
            }
        }

        if (ui.message.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .background(
                        MaterialTheme.colorScheme.secondaryContainer,
                        RoundedCornerShape(10.dp)
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    ui.message,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
                )
                TextButton(onClick = { vm.dismiss() }) { Text("知道了") }
            }
        }

        Surface(tonalElevation = 3.dp) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f).height(50.dp)) {
                    Text("取消")
                }
                Button(
                    onClick = { vm.save() },
                    enabled = ui.canSave,
                    modifier = Modifier.weight(1f).height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = InkBlack)
                ) {
                    Text(if (ui.saving) "保存中…" else "保存", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun KpPickItem(row: KpPickRow, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(
                row.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    append(row.kpId)
                    append(" · 掌握 ${(row.mastery * 100).toInt()}%")
                    append(" · ${row.cardCount} 张卡")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (row.dueCount > 0) {
            Text(
                "到期 ${row.dueCount}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 6.dp)
            )
        } else if (row.cardCount == 0) {
            Text(
                "无卡片",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}
