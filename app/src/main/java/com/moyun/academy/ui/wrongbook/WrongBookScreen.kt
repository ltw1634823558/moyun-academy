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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 错题本条目。 */
data class WrongItem(
    val cardId: String,
    val kpTitle: String,
    val question: String,
    val lapses: Int
)

data class WrongBookUiState(
    val loading: Boolean = true,
    val items: List<WrongItem> = emptyList()
)

/**
 * 错题本（E2 保留）。
 *
 * 自动收集答错过的卡（lapses > 0）；一键重练走**真实复习结算**，答对修复排期。
 * 无手动清除——保护 SRS 数据诚实性（只能靠重练答对移出）。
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
            val cards = learningDao.nemesisCards()
            val srs = learningDao.allSrs().associateBy { it.cardId }
            val kps = learningDao.allKps().associateBy { it.kpId }
            val items = cards.mapNotNull { c ->
                val lapses = srs[c.cardId]?.lapses ?: 0
                if (lapses <= 0) return@mapNotNull null
                WrongItem(
                    cardId = c.cardId,
                    kpTitle = kps[c.kpId]?.title ?: c.kpId,
                    question = c.question,
                    lapses = lapses
                )
            }.sortedByDescending { it.lapses }
            _ui.value = WrongBookUiState(loading = false, items = items)
        }
    }
}

@Composable
fun WrongBookScreen(
    onStartPractice: () -> Unit,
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
                    "还没有错题。答错的卡会自动收进来，重练答对后移出。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            item {
                Button(onClick = onStartPractice, modifier = Modifier.fillMaxWidth()) {
                    Text("重练全部（计入复习）")
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
            items(ui.items) { item ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(item.kpTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(item.question, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "答错 ${item.lapses} 次",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
