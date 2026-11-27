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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.DeckUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 卡组列表项（来自 DeckUseCase.DeckItem）。 */
data class DeckRow(
    val id: String,
    val name: String,
    val kpCount: Int,
    val cardCount: Int,
    val dueCount: Int,
    val avgMastery: Float
)

/** 编辑器可选的知识点。 */
data class SelectableKp(
    val kpId: String,
    val title: String,
    val domain: Domain,
    val mastery: Float
)

data class DeckListUiState(
    val loading: Boolean = true,
    val decks: List<DeckRow> = emptyList(),
    val error: String? = null
)

data class DeckEditorUiState(
    val loading: Boolean = true,
    val deckId: String = "",
    val name: String = "",
    val selected: Set<String> = emptySet(),
    val candidates: List<SelectableKp> = emptyList(),
    val query: String = "",
    val message: String? = null
)

/**
 * 卡组列表（E3 保留）：按知识点组，最多 20 组、每组最多 60 个知识点。
 */
@HiltViewModel
class DeckListViewModel @Inject constructor(
    private val deckUseCase: DeckUseCase,
    private val refresh: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(DeckListUiState())
    val ui: StateFlow<DeckListUiState> = _ui.asStateFlow()

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            runCatching { deckUseCase.list() }
                .onSuccess { list ->
                    _ui.value = DeckListUiState(
                        loading = false,
                        decks = list.map {
                            DeckRow(it.id, it.name, it.kpCount, it.cardCount, it.dueCount, it.avgMastery)
                        }
                    )
                }
                .onFailure { e -> _ui.value = DeckListUiState(loading = false, error = e.message) }
        }
    }

    /** 开战：取组内知识点交给答题页（默认自测，不写排期）。 */
    fun startDeck(deck: DeckRow, onStart: (List<String>) -> Unit) {
        viewModelScope.launch {
            runCatching { deckUseCase.kpIdsOf(deck.id) }
                .onSuccess { kpIds -> if (kpIds.isNotEmpty()) onStart(kpIds) }
        }
    }

    fun delete(deckId: String) {
        viewModelScope.launch {
            runCatching { deckUseCase.delete(deckId) }
            load()
        }
    }
}

@Composable
fun DeckListScreen(
    onOpenEditor: (String) -> Unit,
    onStartBattle: (List<String>) -> Unit,
    onBack: () -> Unit,
    vm: DeckListViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("返回") }
                Spacer(Modifier.weight(1f))
                Text("我的卡组", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
        item {
            Button(onClick = { onOpenEditor("") }, modifier = Modifier.fillMaxWidth()) {
                Text("新建卡组")
            }
        }
        item { Spacer(Modifier.height(12.dp)) }

        if (ui.decks.isEmpty()) {
            item {
                Text(
                    "还没有卡组。把一批知识点攒成组，随时专项突破。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(ui.decks, key = { it.id }) { deck ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(deck.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${deck.kpCount} 个知识点 · ${deck.cardCount} 张卡 · 到期 ${deck.dueCount} · 平均掌握 ${(deck.avgMastery * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.startDeck(deck, onStartBattle) }) { Text("开始") }
                            OutlinedButton(onClick = { onOpenEditor(deck.id) }) { Text("编辑") }
                            OutlinedButton(onClick = { vm.delete(deck.id) }) { Text("删除") }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/**
 * 卡组编辑器：搜索、按领域分组、批量选点。
 */
@HiltViewModel
class DeckEditorViewModel @Inject constructor(
    private val deckUseCase: DeckUseCase,
    private val learningDao: LearningDao
) : ViewModel() {

    private val _ui = MutableStateFlow(DeckEditorUiState())
    val ui: StateFlow<DeckEditorUiState> = _ui.asStateFlow()

    fun load(deckId: String) {
        viewModelScope.launch {
            val kps = learningDao.allKps()
                .map {
                    SelectableKp(
                        kpId = it.kpId,
                        title = it.title,
                        domain = Domain.from(it.domainPath.take(2)),
                        mastery = it.mastery
                    )
                }
                .sortedWith(compareBy({ it.domain.ordinal }, { it.kpId }))
            val existing = if (deckId.isBlank()) emptyList() else deckUseCase.kpIdsOf(deckId)
            val name = if (deckId.isBlank()) "" else deckUseCase.deck(deckId)?.name.orEmpty()
            _ui.value = DeckEditorUiState(
                loading = false,
                deckId = deckId,
                name = name,
                selected = existing.toSet(),
                candidates = kps
            )
        }
    }

    fun setName(v: String) { _ui.value = _ui.value.copy(name = v) }
    fun setQuery(v: String) { _ui.value = _ui.value.copy(query = v) }

    fun toggle(kpId: String) {
        val cur = _ui.value.selected
        _ui.value = _ui.value.copy(
            selected = if (kpId in cur) cur - kpId else cur + kpId
        )
    }

    fun save(onDone: () -> Unit) {
        val s = _ui.value
        viewModelScope.launch {
            runCatching {
                if (s.deckId.isBlank()) {
                    deckUseCase.create(s.name, s.selected.toList())
                } else {
                    deckUseCase.save(s.deckId, s.name, s.selected.toList())
                }
            }.onSuccess { onDone() }
                .onFailure { e -> _ui.value = s.copy(message = e.message ?: "保存失败") }
        }
    }
}

@Composable
fun DeckEditorScreen(
    onBack: () -> Unit,
    vm: DeckEditorViewModel = hiltViewModel(),
    deckId: String = ""
) {
    val ui by vm.ui.collectAsState()
    LaunchedEffect(deckId) { vm.load(deckId) }

    val filtered = remember(ui.candidates, ui.query) {
        if (ui.query.isBlank()) ui.candidates
        else ui.candidates.filter {
            it.title.contains(ui.query, ignoreCase = true) || it.kpId.contains(ui.query, ignoreCase = true)
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("返回") }
            Spacer(Modifier.weight(1f))
            Text(
                if (deckId.isBlank()) "新建卡组" else "编辑卡组",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = ui.name,
            onValueChange = { vm.setName(it) },
            label = { Text("卡组名称") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = ui.query,
            onValueChange = { vm.setQuery(it) },
            label = { Text("搜索知识点") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "已选 ${ui.selected.size} / 60",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(Modifier.weight(1f)) {
            items(filtered, key = { it.kpId }) { kp ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = kp.kpId in ui.selected,
                        onCheckedChange = { vm.toggle(kp.kpId) }
                    )
                    Column(Modifier.weight(1f)) {
                        Text(kp.title, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${kp.domain.label} · 掌握 ${(kp.mastery * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        ui.message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
        }
        Button(
            onClick = { vm.save(onBack) },
            modifier = Modifier.fillMaxWidth(),
            enabled = ui.name.isNotBlank() && ui.selected.isNotEmpty()
        ) { Text("保存") }
    }
}
