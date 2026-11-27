package com.moyun.academy.ui.deck

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.toKp
import com.moyun.academy.core.domain.DeckRules
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.SrsState
import com.moyun.academy.core.usecase.DeckUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 编辑器里的一行：知识点 + 该知识点在卡组语境下的进度线索。 */
data class KpPickRow(
    val kpId: String,
    val title: String,
    val domain: Domain,
    val mastery: Float,
    val cardCount: Int,
    val dueCount: Int
)

data class KpPickGroup(val domain: Domain, val rows: List<KpPickRow>)

data class DeckEditorUiState(
    /** 空 = 新建，非空 = 编辑已有卡组 */
    val deckId: String = "",
    val name: String = "",
    val selected: Set<String> = emptySet(),
    val query: String = "",
    val groups: List<KpPickGroup> = emptyList(),
    val totalKps: Int = 0,
    val loading: Boolean = true,
    val saving: Boolean = false,
    /** 保存成功后置 true，界面据此返回上一页 */
    val done: Boolean = false,
    val message: String = "",
    val kpCap: Int = DeckRules.MAX_KPS
) {
    val isNew: Boolean get() = deckId.isEmpty()
    val selectedCount: Int get() = selected.size
    val canSave: Boolean get() = !saving && name.isNotBlank() && selected.isNotEmpty()
}

/**
 * 卡组编辑器（P22）：改名 + 按知识点勾选。
 *
 * 全量载入一次（626 KP / 634 卡），搜索与分组都在内存里做——数据量小，
 * 不值得为一个「选点」页面引入分页或数据库全文检索。
 */
@HiltViewModel
class DeckEditorViewModel @Inject constructor(
    private val decks: DeckUseCase,
    private val learningDao: LearningDao,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _ui = MutableStateFlow(
        DeckEditorUiState(deckId = savedStateHandle.get<String>("deckId").orEmpty())
    )
    val ui: StateFlow<DeckEditorUiState> = _ui.asStateFlow()

    /** 原始候选行（未过滤），搜索时从这里筛，避免每次输入都查库。 */
    private var allRows: List<KpPickRow> = emptyList()

    init {
        load()
    }

    private fun load() = viewModelScope.launch {
        val kpEntities = learningDao.allKps()
        val srs = learningDao.allSrs().associate {
            it.cardId to SrsState(it.cardId, it.repetitions, it.intervalDays, it.ease, it.lapses, it.dueDate)
        }
        val now = System.currentTimeMillis()
        val byKp = learningDao.allCards().groupBy { it.kpId }
        allRows = kpEntities.map { e ->
            val cards = byKp[e.kpId].orEmpty()
            KpPickRow(
                kpId = e.kpId,
                title = e.title,
                domain = e.toKp().domain,
                mastery = e.mastery,
                cardCount = cards.size,
                dueCount = cards.count { (srs[it.cardId]?.dueAt ?: 0L) <= now }
            )
        }.sortedWith(compareBy({ it.domain.ordinal }, { it.kpId }))

        val deckId = _ui.value.deckId
        val existing = if (deckId.isNotEmpty()) runCatching { decks.deck(deckId) }.getOrNull() else null
        val selected = if (deckId.isNotEmpty()) {
            runCatching { decks.kpIdsOf(deckId).toSet() }.getOrDefault(emptySet())
        } else emptySet()

        _ui.value = _ui.value.copy(
            name = existing?.name.orEmpty(),
            selected = selected,
            groups = groupBy(allRows, selected),
            totalKps = allRows.size,
            loading = false,
            // 编辑已删除的卡组时给出明确提示，而不是留一个改名就能"复活"的幽灵页
            message = if (deckId.isNotEmpty() && existing == null) "卡组已不存在，可能已被删除" else ""
        )
    }

    fun setName(v: String) { _ui.value = _ui.value.copy(name = v.take(DeckRules.NAME_MAX + 6)) }

    fun setQuery(v: String) {
        _ui.value = _ui.value.copy(query = v, groups = groupBy(allRows, _ui.value.selected, v))
    }

    /** 勾选/取消勾选。超上限时给出即时提示（不静默丢弃点击）。 */
    fun toggle(kpId: String) {
        val r = DeckRules.toggle(_ui.value.selected, kpId)
        _ui.value = _ui.value.copy(
            selected = r.selected,
            groups = groupBy(allRows, r.selected, _ui.value.query),
            message = if (r.rejected) "一个卡组最多 ${DeckRules.MAX_KPS} 个知识点" else _ui.value.message
        )
    }

    fun clearSelection() {
        _ui.value = _ui.value.copy(
            selected = emptySet(),
            groups = groupBy(allRows, emptySet(), _ui.value.query)
        )
    }

    /** 按当前搜索词「全选」可见知识点（补到上限为止），省去逐个点。 */
    fun selectAllVisible() {
        var sel = _ui.value.selected
        val visible = _ui.value.groups.flatMap { g -> g.rows.map { it.kpId } }
        var rejected = false
        visible.forEach { kpId ->
            val r = DeckRules.toggle(sel, kpId)
            if (r.rejected) { rejected = true; return@forEach }
            sel = r.selected
        }
        val cap = DeckRules.MAX_KPS
        val added = sel.size - _ui.value.selected.size
        _ui.value = _ui.value.copy(
            selected = sel,
            groups = groupBy(allRows, sel, _ui.value.query),
            message = if (rejected) "已达上限 $cap 个，本次只补进 $added 个" else ""
        )
    }

    fun save() {
        val ui = _ui.value
        if (!ui.canSave) return
        _ui.value = ui.copy(saving = true, message = "")
        viewModelScope.launch {
            val r = if (ui.isNew) {
                decks.create(ui.name, ui.selected).map { }
            } else {
                decks.save(ui.deckId, ui.name, ui.selected)
            }
            r.fold(
                { _ui.value = _ui.value.copy(saving = false, done = true) },
                { _ui.value = _ui.value.copy(saving = false, message = it.message ?: "保存失败") }
            )
        }
    }

    fun dismiss() { _ui.value = _ui.value.copy(message = "") }

    private fun groupBy(rows: List<KpPickRow>, selected: Set<String>, query: String = ""): List<KpPickGroup> {
        val q = query.trim()
        val filtered = if (q.isEmpty()) rows else rows.filter {
            it.title.contains(q, ignoreCase = true) || it.kpId.contains(q, ignoreCase = true)
        }
        // 已选中的排在组内最前：勾完往下翻时不用回头找
        return filtered.groupBy { it.domain }
            .entries
            .sortedBy { it.key.ordinal }
            .map { (domain, list) ->
                KpPickGroup(
                    domain = domain,
                    rows = list.sortedWith(compareBy({ it.kpId !in selected }, { it.kpId }))
                )
            }
    }
}
