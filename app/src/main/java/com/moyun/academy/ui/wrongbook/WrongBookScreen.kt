package com.moyun.academy.ui.wrongbook

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.ui.components.DomainTag

/**
 * 错题本（P6）：宿敌卡清单（lapses>0，按答错次数降序）。
 *
 * 与专项练习的区别：这里的「重练」是**定向复习**——走完整 SRS 结算，
 * 答对才能真正修复一张卡的排期；专项练习只是自测，不动任何数据。
 */
@Composable
fun WrongBookScreen(
    onStartPractice: () -> Unit,
    vm: WrongBookViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("错题本 · 宿敌卡", style = MaterialTheme.typography.titleLarge)
        Text(
            "答错过的卡都会记在这里（答错次数越多排越前）。重练走真实复习结算：答对即可修复排期。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (ui.cards.isEmpty()) {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("暂无宿敌卡", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "答错的题会自动记录在这里。先去完成日常复习吧。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        } else {
            Button(
                onClick = { if (vm.startNemesis()) onStartPractice() },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("重练前 ${minOf(5, ui.cards.size)} 张（计复习排期）", fontWeight = FontWeight.Bold)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(ui.cards, key = { it.cardId }) { item ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DomainTag(item.domain)
                                Spacer(Modifier.width(8.dp))
                                Text(item.typeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "答错 ×${item.lapses}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Text(
                                item.question,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "知识点：${item.kpTitle}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
