package com.moyun.academy.ui.deck

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.DeckRules
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.DeckUseCase
import com.moyun.academy.ui.components.BackButton
import com.moyun.academy.ui.components.EmptyView
import com.moyun.academy.ui.components.FadeSlideIn
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.MoyunTopBar
import com.moyun.academy.ui.components.PillButton
import com.moyun.academy.ui.components.SearchCapsule
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular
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
    val avgMastery: Float,
    /** 题目级成员张数（v10）。 */
    val cardIdCount: Int = 0
)

/** 编辑器可选的知识点。 */
data class SelectableKp(
    val kpId: String,
    val title: String,
    val domain: Domain,
    val mastery: Float,
    /** 该知识点下的已发布题目（v10：支持点到题目级）。 */
    val cards: List<SelectableCard> = emptyList()
)

/** 编辑器可选的题目（挂在知识点下）。 */
data class SelectableCard(
    val cardId: String,
    val question: String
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
    /** 题目级成员（v10）：勾了具体题目就钉这几道，不看知识点展开。 */
    val selectedCards: Set<String> = emptySet(),
    /** 展开查看题目清单的知识点。 */
    val expanded: Set<String> = emptySet(),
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
                            DeckRow(
                                it.id, it.name, it.kpCount, it.cardCount,
                                it.dueCount, it.avgMastery, it.cardIdCount
                            )
                        }
                    )
                }
                .onFailure { e -> _ui.value = DeckListUiState(loading = false, error = e.message) }
        }
    }

    /** 开战：取组内成员交给答题页（默认自测，不写排期）。 */
    fun startDeck(deck: DeckRow, onStart: (List<String>, List<String>) -> Unit) {
        viewModelScope.launch {
            runCatching { deckUseCase.kpIdsOf(deck.id) to deckUseCase.cardIdsOf(deck.id) }
                .onSuccess { (kpIds, cardIds) ->
                    if (kpIds.isNotEmpty() || cardIds.isNotEmpty()) {
                        onStart(kpIds, cardIds)
                    } else {
                        // 「点了开始没反应」比报错更让人困惑：空卡组要给出原因
                        _ui.value = _ui.value.copy(error = "「${deck.name}」里还没有可练的题，先编辑一下")
                    }
                }
                .onFailure { e -> _ui.value = _ui.value.copy(error = e.message ?: "读取卡组失败") }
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
    /** 参数为（知识点成员, 题目成员）。 */
    onStartBattle: (List<String>, List<String>) -> Unit,
    onBack: () -> Unit,
    vm: DeckListViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()
    val s = LocalMoyunSurfaces.current
    // 待确认删除的卡组：删除不可恢复，必须先问一句（以前点一下「删除」就直接没了）
    var deleting by remember { mutableStateOf<DeckRow?>(null) }

    Column(Modifier.fillMaxSize()) {
        MoyunTopBar(title = "我的卡组", onBack = onBack)
        if (ui.decks.isEmpty()) {
            when {
                ui.loading -> EmptyView(title = "正在读取…", icon = Icons.Rounded.School)
                // 读取失败以前显示成「还没有卡组」，会让人以为卡组丢了
                ui.error != null -> EmptyView(
                    title = "卡组读取失败",
                    message = ui.error,
                    icon = Icons.Rounded.School,
                    actionLabel = "重试",
                    onAction = { vm.load() }
                )
                else -> EmptyView(
                    title = "还没有卡组",
                    message = "把一批知识点攒成组，随时专项突破",
                    icon = Icons.Rounded.School,
                    actionLabel = "新建卡组",
                    onAction = { onOpenEditor("") }
                )
            }
        } else {
            Column {
                ui.error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = MSpace.gutter.dp, vertical = MSpace.sm.dp)
                    )
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = MSpace.gutter.dp, end = MSpace.gutter.dp,
                        top = MSpace.xs.dp, bottom = MSpace.xxl.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(MSpace.sm.dp)
                ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${ui.decks.size}",
                            style = MaterialTheme.typography.displaySmall.tabular,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "个卡组",
                            style = MaterialTheme.typography.bodySmall,
                            color = s.textTertiary,
                            modifier = Modifier.weight(1f)
                        )
                        DeckAction("新建", MaterialTheme.colorScheme.primary) { onOpenEditor("") }
                    }
                    Spacer(Modifier.height(MSpace.md.dp))
                }
                items(ui.decks, key = { it.id }) { deck ->
                    FadeSlideIn {
                        GlassSurface(tier = GlassTier.card) {
                            Column(Modifier.padding(MSpace.lg.dp)) {
                                Text(
                                    deck.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    buildString {
                                        append("${deck.kpCount} 个知识点")
                                        if (deck.cardIdCount > 0) append(" · ${deck.cardIdCount} 道具体题")
                                        append(" · ${deck.cardCount} 张卡 · 到期 ${deck.dueCount}")
                                        append(" · 平均掌握 ${(deck.avgMastery * 100).toInt()}%")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = s.textTertiary
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    DeckAction("开始", MaterialTheme.colorScheme.primary) {
                                        vm.startDeck(deck, onStartBattle)
                                    }
                                    DeckAction("编辑", MaterialTheme.colorScheme.onSurfaceVariant) {
                                        onOpenEditor(deck.id)
                                    }
                                    DeckAction("删除", MaterialTheme.colorScheme.error) { deleting = deck }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    deleting?.let { deck ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除卡组「${deck.name}」？") },
            text = { Text("只删除这个卡组本身，不影响知识点的掌握度和复习排期。删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(deck.id)
                    deleting = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }
}

/**
 * 卡片上的文字动作（新建 / 开始 / 编辑 / 删除）。
 * 文字本身只有 20dp 高，直接挂 clickable 的话点按区只有手指尖那么大——
 * 这里把点按区撑到 44dp 左右，并且先 clip 再 clickable，整块都点得到。
 */
@Composable
private fun DeckAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = Modifier
            .clip(MShape.pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    )
}

/**
 * 卡组编辑器：搜索、按领域分组、批量选点。
 */
@HiltViewModel
class DeckEditorViewModel @Inject constructor(
    private val deckUseCase: DeckUseCase,
    private val learningDao: LearningDao,
    /** 保存/删除后广播刷新：列表页靠它 reload，否则返回后仍显示「还没有卡组」。 */
    private val refresh: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(DeckEditorUiState())
    val ui: StateFlow<DeckEditorUiState> = _ui.asStateFlow()

    fun load(deckId: String) {
        viewModelScope.launch {
            // 一次取全库已发布卡再按 kpId 分组：每个 KP 单独查会变成 1246 次 IO。
            val cardsByKp = learningDao.allCards()
                .filter { it.status == 1 }
                .groupBy { it.kpId }
            val kps = learningDao.allKps()
                .map {
                    SelectableKp(
                        kpId = it.kpId,
                        title = it.title,
                        domain = Domain.from(it.domainPath.take(2)),
                        mastery = it.mastery,
                        cards = cardsByKp[it.kpId].orEmpty().map { c ->
                            SelectableCard(c.cardId, c.question)
                        }
                    )
                }
                .sortedWith(compareBy({ it.domain.ordinal }, { it.kpId }))
            val existing = if (deckId.isBlank()) emptyList() else deckUseCase.kpIdsOf(deckId)
            val existingCards = if (deckId.isBlank()) emptyList() else deckUseCase.cardIdsOf(deckId)
            val name = if (deckId.isBlank()) "" else deckUseCase.deck(deckId)?.name.orEmpty()
            _ui.value = DeckEditorUiState(
                loading = false,
                deckId = deckId,
                name = name,
                selected = existing.toSet(),
                selectedCards = existingCards.toSet(),
                candidates = kps
            )
        }
    }

    fun setName(v: String) { _ui.value = _ui.value.copy(name = v) }
    fun setQuery(v: String) { _ui.value = _ui.value.copy(query = v) }

    fun toggle(kpId: String) {
        val cur = _ui.value.selected
        // 超上限不静默忽略：走 DeckRules 统一判定，并把拒绝原因显示给用户
        val result = DeckRules.toggle(cur, kpId)
        _ui.value = _ui.value.copy(
            selected = result.selected,
            message = if (result.rejected) "知识点最多选 ${DeckRules.MAX_KPS} 个" else null
        )
    }

    /** 题目级勾选（v10）。上限与知识点同源，用 DeckRules 的规则表而不是另写一份。 */
    fun toggleCard(cardId: String) {
        val cur = _ui.value.selectedCards
        val next = when {
            cardId in cur -> cur - cardId
            cur.size >= DeckRules.MAX_CARDS -> {
                _ui.value = _ui.value.copy(message = "题目最多选 ${DeckRules.MAX_CARDS} 道")
                return
            }
            else -> cur + cardId
        }
        _ui.value = _ui.value.copy(selectedCards = next, message = null)
    }

    /** 展开/收起某知识点的题目清单。 */
    fun toggleExpanded(kpId: String) {
        val cur = _ui.value.expanded
        _ui.value = _ui.value.copy(expanded = if (kpId in cur) cur - kpId else cur + kpId)
    }

    fun save(onDone: () -> Unit) {
        val s = _ui.value
        viewModelScope.launch {
            runCatching {
                if (s.deckId.isBlank()) {
                    deckUseCase.create(s.name, s.selected.toList(), s.selectedCards.toList())
                } else {
                    deckUseCase.save(s.deckId, s.name, s.selected.toList(), s.selectedCards.toList())
                }
            }.onSuccess {
                // 先广播再看返回：列表页的 load() 是异步的，信号发晚就可能被 onDone 的
                // 页面切换压在后面，用户回到列表时看到的还是旧快照（真机表现）。
                refresh.notifyChanged()
                onDone()
            }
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
    val s = LocalMoyunSurfaces.current

    val filtered = remember(ui.candidates, ui.query) {
        if (ui.query.isBlank()) ui.candidates
        else ui.candidates.filter {
            it.title.contains(ui.query, ignoreCase = true) || it.kpId.contains(ui.query, ignoreCase = true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        MoyunTopBar(
            title = if (deckId.isBlank()) "新建卡组" else "编辑卡组",
            onBack = onBack
        )
        Column(Modifier.padding(horizontal = MSpace.gutter.dp)) {
            OutlinedTextField(
                value = ui.name,
                onValueChange = { vm.setName(it) },
                label = { Text("卡组名称") },
                shape = MShape.lg,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(Modifier.height(MSpace.sm.dp))
            SearchCapsule(
                query = ui.query,
                onQueryChange = { vm.setQuery(it) },
                placeholder = "搜索知识点"
            )
            Spacer(Modifier.height(MSpace.sm.dp))
            Text(
                "已选 ${ui.selected.size} / ${DeckRules.MAX_KPS} 个知识点" +
                    if (ui.selectedCards.isNotEmpty()) " · ${ui.selectedCards.size} 道具体题" else "",
                style = MaterialTheme.typography.labelSmall,
                color = s.textTertiary
            )
            Spacer(Modifier.height(MSpace.sm.dp))
        }

        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = MSpace.gutter.dp, end = MSpace.gutter.dp, bottom = MSpace.sm.dp
            ),
            verticalArrangement = Arrangement.spacedBy(MSpace.xs.dp)
        ) {
            items(filtered, key = { it.kpId }) { kp ->
                val expanded = kp.kpId in ui.expanded
                GlassSurface(tier = GlassTier.card) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(end = MSpace.sm.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = kp.kpId in ui.selected,
                                onCheckedChange = { vm.toggle(kp.kpId) }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    kp.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "${kp.domain.label} · 掌握 ${(kp.mastery * 100).toInt()}% · ${kp.cards.size} 题",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = s.textTertiary
                                )
                            }
                            // 只有真有题目的 KP 才给展开入口，避免空列表点开一片空白
                            if (kp.cards.isNotEmpty()) {
                                Text(
                                    if (expanded) "收起" else "选题",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(8.dp).clickable { vm.toggleExpanded(kp.kpId) }
                                )
                            }
                        }
                        // 题目级勾选（v10）：勾中的题会钉进卡组，与知识点成员并存
                        if (expanded) {
                            kp.cards.forEach { c ->
                                Row(
                                    Modifier.fillMaxWidth().padding(start = MSpace.xxl.dp, end = MSpace.sm.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = c.cardId in ui.selectedCards,
                                        onCheckedChange = { vm.toggleCard(c.cardId) }
                                    )
                                    Text(
                                        c.question,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(Modifier.padding(horizontal = MSpace.gutter.dp, vertical = MSpace.md.dp)) {
            ui.message?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
            }
            PillButton(
                text = "保存",
                onClick = { vm.save(onBack) },
                // 只勾题、不勾知识点也是合法卡组（「就练这三道」）
                enabled = ui.name.isNotBlank() && (ui.selected.isNotEmpty() || ui.selectedCards.isNotEmpty())
            )
        }
    }
}
