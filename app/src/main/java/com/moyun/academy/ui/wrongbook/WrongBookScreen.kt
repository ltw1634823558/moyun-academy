package com.moyun.academy.ui.wrongbook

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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.ManualWrongEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 错题本条目。
 *
 * [manual] 区分来源：自动项（答错过）不能手动删，手动项（用户自己钉的）可以。
 * 两条路径共享同一个列表，因为用户眼里它们都是「我要盯着的题」。
 */
data class WrongItem(
    val cardId: String,
    val kpTitle: String,
    val question: String,
    val lapses: Int,
    val manual: Boolean = false
)

data class WrongBookUiState(
    val loading: Boolean = true,
    val items: List<WrongItem> = emptyList(),
    val message: String? = null
)

/**
 * 错题本。
 *
 * 两个来源取并集：
 *  ① 自动收集（`srs_states.lapses > 0`）——答错过的卡，只能靠重练答对移出，
 *     不提供手动删除：删一行 SRS 会让排期与真实答题历史脱节。
 *  ② 手动加入（`manual_wrong` 表，v10）——用户显式钉进来的题，答对了也留在本子里
 *     （「我现在会做但容易忘」是真实需求），可随时移出。
 *
 * 一键重练仍走**真实复习结算**，答对修复排期。
 */
@HiltViewModel
class WrongBookViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val refresh: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(WrongBookUiState())
    val ui: StateFlow<WrongBookUiState> = _ui.asStateFlow()

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            runCatching {
                val auto = learningDao.nemesisCards()
                val manual = learningDao.manualWrongCards()
                val srs = learningDao.allSrs().associateBy { it.cardId }
                val kps = learningDao.allKps().associateBy { it.kpId }
                val manualIds = manual.map { it.cardId }.toSet()

                fun row(cardId: String, kpId: String, question: String, isManual: Boolean) = WrongItem(
                    cardId = cardId,
                    kpTitle = kps[kpId]?.title ?: kpId,
                    question = question,
                    lapses = srs[cardId]?.lapses ?: 0,
                    manual = isManual
                )

                // 同一张卡两边都有时只显示一次，标成手动——可删除的那个语义更贴近用户意图。
                val merged = buildList {
                    manual.forEach { add(row(it.cardId, it.kpId, it.question, true)) }
                    auto.filter { it.cardId !in manualIds }
                        .forEach { add(row(it.cardId, it.kpId, it.question, false)) }
                }.sortedWith(compareByDescending<WrongItem> { it.manual }.thenByDescending { it.lapses })

                _ui.value = WrongBookUiState(loading = false, items = merged)
            }.onFailure { e ->
                _ui.value = WrongBookUiState(loading = false, message = e.message ?: "读取错题失败")
            }
        }
    }

    /** 手动移出（只对手动项开放；自动项在界面上不提供该入口）。 */
    fun removeManual(cardId: String) {
        viewModelScope.launch {
            runCatching { learningDao.removeManualWrong(cardId) }
            load()
        }
    }

    /** 把自动项「钉住」：之后即使重练答对，也仍留在本子里。 */
    fun pin(cardId: String) {
        viewModelScope.launch {
            runCatching {
                learningDao.addManualWrong(ManualWrongEntity(cardId, System.currentTimeMillis()))
            }
            load()
        }
    }
}

@Composable
fun WrongBookScreen(
    onStartPractice: (List<String>) -> Unit,
    onBack: () -> Unit,
    vm: WrongBookViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("返回") }
                Spacer(Modifier.weight(1f))
                Text("错题本", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        item { Spacer(Modifier.height(12.dp)) }

        if (ui.items.isEmpty()) {
            item {
                Text(
                    "还没有错题。答错的卡会自动收进来；答题时点「加入错题本」也能手动钉住任意一题。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            item {
                Button(
                    onClick = { onStartPractice(ui.items.map { it.cardId }) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("重练全部（计入复习）")
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
            items(ui.items, key = { it.cardId }) { item ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.kpTitle,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.weight(1f))
                            if (item.manual) {
                                AssistChip(
                                    onClick = { vm.removeManual(item.cardId) },
                                    label = { Text("移出", style = MaterialTheme.typography.labelSmall) }
                                )
                            } else {
                                AssistChip(
                                    onClick = { vm.pin(item.cardId) },
                                    label = { Text("钉住", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(item.question, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when {
                                item.manual && item.lapses > 0 -> "手动收藏 · 答错 ${item.lapses} 次"
                                item.manual -> "手动收藏 · 尚未答错"
                                else -> "答错 ${item.lapses} 次"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
        ui.message?.let {
            item {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}