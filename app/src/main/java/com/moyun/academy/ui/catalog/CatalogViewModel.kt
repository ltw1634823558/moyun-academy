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
    /** 职业路径（按职业方向学习）。 */
    val paths: List<Pair<com.moyun.academy.core.data.CareerPath, Int>> = emptyList(),
    /** 当前浏览的职业路径章节。 */
    val pathChapters: List<CatalogChapter> = emptyList(),
    val currentPathLabel: String = "",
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
    private val careerPaths: com.moyun.academy.core.data.CareerPathRepository,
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
            val tree = CatalogTree.build(items) { chapter -> chapterLabels.labelOf(chapter) }
            // 职业路径：统计每条路径包含的章节中实际存在的章数
            val chapterMap = buildMap { tree.forEach { d -> d.chapters.forEach { c -> put(c.chapter, c) } } }
            val validChapters = chapterMap.keys
            val paths = careerPaths.all().map { path ->
                path to careerPaths.chaptersIn(path, validChapters).size
            }
            _ui.value = _ui.value.copy(
                loading = false,
                tree = tree,
                paths = paths
            )
        }
    }

    fun openDomain(domain: Domain) {
        _ui.value = _ui.value.copy(level = CatalogLevel.Chapters(domain), query = "")
    }

    fun openPath(pathId: String) {
        android.util.Log.d("CAREER", "openPath called: $pathId")
        val path = careerPaths.byId(pathId)
        if (path == null) {
            android.util.Log.d("CAREER", "path NOT found for id=$pathId")
            return
        }
        android.util.Log.d("CAREER", "path found: ${path.label}, chapters=${path.chapters.size}")
        val chapterMap = buildMap { _ui.value.tree.forEach { d -> d.chapters.forEach { c -> put(c.chapter, c) } } }
        val chapters = careerPaths.chaptersIn(path, chapterMap.keys).mapNotNull { chapterMap[it] }
        android.util.Log.d("CAREER", "pathChapters: ${chapters.size}")
        _ui.value = _ui.value.copy(
            level = CatalogLevel.Domains,
            pathChapters = chapters,
            currentPathLabel = path.label,
            query = ""
        )
    }

    fun closePath() {
        _ui.value = _ui.value.copy(pathChapters = emptyList(), currentPathLabel = "")
    }

    /** 取路径下全部知识点 id（供「练这个职业」）。 */
    fun kpIdsOfPath(pathId: String): List<String> {
        val path = careerPaths.byId(pathId) ?: return emptyList()
        val chapterMap = buildMap { _ui.value.tree.forEach { d -> d.chapters.forEach { c -> put(c.chapter, c) } } }
        return careerPaths.chaptersIn(path, chapterMap.keys)
            .flatMap { chapterMap[it]?.kps?.map { kp -> kp.kpId } ?: emptyList() }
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
