package com.moyun.academy.ui.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.CatalogChapter
import com.moyun.academy.core.domain.CatalogDomain
import com.moyun.academy.core.domain.CatalogKp
import com.moyun.academy.core.domain.CatalogTree
import com.moyun.academy.core.model.Domain
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 当前下钻到的层级。 */
sealed interface CatalogLevel {
    /** 第一层：八领域（大目录）。 */
    data object Domains : CatalogLevel

    /** 第二层：某领域下的章（小目录）。 */
    data class Chapters(val domain: Domain) : CatalogLevel

    /** 第三层：某章下的知识点。 */
    data class KpList(val chapter: String) : CatalogLevel
}

data class CatalogUiState(
    val loading: Boolean = true,
    val tree: List<CatalogDomain> = emptyList(),
    val level: CatalogLevel = CatalogLevel.Domains,
    /** 搜索词：非空时跨层级直接过滤知识点。 */
    val query: String = ""
) {
    /** 搜索命中的知识点（跨领域）。 */
    val searchHits: List<Pair<Domain, CatalogKp>>
        get() = if (query.isBlank()) emptyList()
        else tree.flatMap { d -> d.chapters.flatMap { ch -> ch.kps.map { d.domain to it } } }
            .filter { (_, kp) -> kp.title.contains(query, ignoreCase = true) || kp.kpId.contains(query, ignoreCase = true) }

    val currentDomain: CatalogDomain?
        get() = (level as? CatalogLevel.Chapters)?.let { lv -> tree.firstOrNull { it.domain == lv.domain } }

    val currentChapter: CatalogChapter?
        get() = (level as? CatalogLevel.KpList)?.let { lv ->
            tree.flatMap { it.chapters }.firstOrNull { it.chapter == lv.chapter }
        }
}

/**
 * 目录（大目录 → 小目录 → 知识点）。
 *
 * 数据全部从已导入的 knowledge_points 派生，不新增表：
 * 领域 / 章 / 知识点三级都按 kp_id 的段位切开（见 [CatalogTree]）。
 */
@HiltViewModel
class CatalogViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val chapterLabels: com.moyun.academy.core.data.ChapterLabelRepository,
    private val refresh: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(CatalogUiState())
    val ui: StateFlow<CatalogUiState> = _ui.asStateFlow()

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            val kps = learningDao.allKps()
            val cards = learningDao.allCards().groupBy { it.kpId }
            val items = kps.map {
                CatalogKp(
                    kpId = it.kpId,
                    title = it.title,
                    mastery = it.mastery,
                    level = it.currentLevel,
                    cardCount = cards[it.kpId]?.size ?: 0,
                    lit = it.mastery >= CatalogTree.LIT_THRESHOLD
                )
            }
            _ui.value = _ui.value.copy(
                loading = false,
                tree = CatalogTree.build(items) { chapter -> chapterLabels.labelOf(chapter) }
            )
        }
    }

    fun openDomain(domain: Domain) {
        _ui.value = _ui.value.copy(level = CatalogLevel.Chapters(domain), query = "")
    }

    fun openChapter(chapter: String) {
        _ui.value = _ui.value.copy(level = CatalogLevel.KpList(chapter), query = "")
    }

    fun back() {
        val level = _ui.value.level
        _ui.value = _ui.value.copy(
            level = when (level) {
                is CatalogLevel.KpList ->
                    _ui.value.tree.firstOrNull { d -> d.chapters.any { it.chapter == level.chapter } }
                        ?.let { CatalogLevel.Chapters(it.domain) } ?: CatalogLevel.Domains
                is CatalogLevel.Chapters -> CatalogLevel.Domains
                CatalogLevel.Domains -> CatalogLevel.Domains
            },
            query = ""
        )
    }

    fun setQuery(q: String) {
        _ui.value = _ui.value.copy(query = q)
    }

    /** 取某个范围的全部知识点 id（供「练这一类」）。 */
    fun kpIdsOf(scope: com.moyun.academy.core.domain.CatalogScope): List<String> =
        CatalogTree.kpIdsOf(scope, _ui.value.tree)
}
