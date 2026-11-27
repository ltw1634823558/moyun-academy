package com.moyun.academy.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.TeamStore
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.toScholar
import com.moyun.academy.core.model.*
import com.moyun.academy.core.domain.BiographyResult
import com.moyun.academy.core.usecase.GetBiographyUseCase
import com.moyun.academy.core.usecase.GrowScholarUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 名士列表条目：主表 + 养成进度合并。 */
data class ScholarListItem(
    val scholar: Scholar,
    val growth: ScholarGrowth,
    val domainLabel: String
)

/** 名士页状态（列表 + 选中详情 + 编队 + 养成反馈）。 */
data class ScholarUiState(
    val items: List<ScholarListItem> = emptyList(),
    val team: List<TeamSlot> = emptyList(),
    val selectedId: String? = null,
    val message: String? = null,
    /** P19：选中名士的知识点传记解锁情况（null = 尚未加载）。 */
    val biography: BiographyResult? = null,
    /** P23：选中名士的养成快照（装备位/升阶条件/金币），null = 尚未加载。 */
    val growthInfo: GrowScholarUseCase.GrowthInfo? = null,
    /**
     * P25：星级检定入口提示。可检定 = 「N 题全对即升星」；不可检定 = 具体差什么
     * （掌握度不足 / 已满星 / 题目不够）。由 ExamUseCase 统一判定，UI 不再自己猜。
     */
    val starExamHint: String? = null,
    val starExamReady: Boolean = false,
    /** P31：道具持有（经验书/玉樱，id → 数量），喂书按钮与突破材料展示用。 */
    val bag: Map<String, Int> = emptyMap()
)

@HiltViewModel
class ScholarViewModel @Inject constructor(
    private val scholarDao: ScholarDao,
    private val gameDao: com.moyun.academy.core.data.room.dao.GameDao,
    private val grow: GrowScholarUseCase,
    private val feedBooks: com.moyun.academy.core.usecase.FeedBooksUseCase,
    private val teamStore: TeamStore,
    private val getBiography: GetBiographyUseCase,
    private val exam: com.moyun.academy.core.usecase.ExamUseCase,
    private val practiceStore: com.moyun.academy.core.data.PracticeConfigStore,
    private val refreshSignal: com.moyun.academy.core.data.DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(ScholarUiState())
    val ui: StateFlow<ScholarUiState> = _ui.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { refreshSignal.events.collect { refresh() } }
    }

    fun refresh() {
        viewModelScope.launch {
            val scholars = scholarDao.allScholarsOnce()
            val progress = scholarDao.observeProgressOnce().associateBy { it.scholarId }
            val items = scholars.map { e ->
                val p = progress[e.scholarId]
                ScholarListItem(
                    scholar = e.toScholar(),
                    growth = ScholarGrowth(
                        scholarId = e.scholarId,
                        owned = p?.owned ?: false,
                        level = p?.level ?: 1, rank = p?.rank ?: 0,
                        breakthrough = p?.breakthrough ?: 0, skillLevel = p?.skillLevel ?: 1,
                        affinity = p?.affinity ?: 0,
                        fragments = p?.fragments ?: 0, starLevel = p?.starLevel ?: 1,
                        exp = p?.exp ?: 0, equippedCount = p?.equippedCount ?: 0
                    ),
                    domainLabel = Domain.from(e.mainDomain.take(2)).label
                )
            }.sortedWith(compareByDescending<ScholarListItem> { it.scholar.rarity.rank }
                .thenBy { it.scholar.domain.code }.thenBy { it.scholar.id })
            val bag = runCatching { gameDao.itemsOnce().associate { it.itemId to it.count } }
                .getOrDefault(emptyMap())
            _ui.value = _ui.value.copy(
                items = items,
                team = teamStore.load().ifEmpty { defaultTeam(items) },
                bag = bag
            )
        }
    }

    private fun defaultTeam(items: List<ScholarListItem>): List<TeamSlot> =
        items.filter { it.growth.owned }.take(6).mapIndexed { i, it ->
            TeamSlot(it.scholar.id, if (i < 3) Position.FRONT else Position.BACK)
        }

    fun select(id: String) {
        _ui.value = _ui.value.copy(
            selectedId = id, message = null, biography = null, growthInfo = null,
            starExamHint = null, starExamReady = false
        )
        loadBiography(id)
        loadGrowthInfo(id)
        loadStarHint(id)
    }
    fun closeDetail() {
        _ui.value = _ui.value.copy(
            selectedId = null, message = null, biography = null, growthInfo = null,
            starExamHint = null, starExamReady = false
        )
    }
    fun dismissMessage() { _ui.value = _ui.value.copy(message = null) }

    /** P23：读取养成快照（装备位由擅长 KP 掌握度派生，升阶条件与金币价一并算好）。 */
    private fun loadGrowthInfo(id: String) {
        viewModelScope.launch {
            val info = grow.info(id)
            if (_ui.value.selectedId == id) {
                _ui.value = _ui.value.copy(growthInfo = info)
            }
        }
    }

    /** P19：读取选中名士的知识点传记（好感达标才含正文，判定在纯引擎里）。 */
    private fun loadBiography(id: String) {
        viewModelScope.launch {
            val bio = getBiography.invoke(id)
            // 用户可能已切走：只在仍选中同一名士时写回，避免串号
            if (_ui.value.selectedId == id) {
                _ui.value = _ui.value.copy(biography = bio)
            }
        }
    }

    /**
     * P25：星级检定入口提示。能检定就明说「抽 2~3 题全对」，不能检定就明说差在哪
     * （平均掌握度 / 已满星 / 题目不足）——与 ExamUseCase 同一份判定，不在 UI 里另写一套。
     */
    private fun loadStarHint(id: String) {
        viewModelScope.launch {
            val r = exam.prepareStarExam(id)
            if (_ui.value.selectedId != id) return@launch
            _ui.value = if (r.isSuccess) {
                _ui.value.copy(
                    starExamHint = "检定：${com.moyun.academy.core.domain.PromotionRules.MAX_EXAM_QUESTIONS} 题全对即升 1 星（抽取该名士擅长知识点）",
                    starExamReady = true
                )
            } else {
                _ui.value.copy(
                    starExamHint = r.exceptionOrNull()?.message ?: "暂时无法检定",
                    starExamReady = false
                )
            }
        }
    }

    /**
     * P25：发起星级检定战——把出题范围与规格写进 PracticeConfigStore，再由页面导航去战斗。
     *
     * 关键：这里**不传任何「是否通过」的布尔值**，通过与否只能由那场战斗的真实作答决定。
     * 此前 UI 直接调 `evolveStar(id, examAllCorrect = true)`，检定形同虚设。
     */
    fun startStarExam(id: String, onReady: () -> Unit) {
        viewModelScope.launch {
            val plan = exam.prepareStarExam(id).getOrElse {
                _ui.value = _ui.value.copy(message = it.message ?: "暂时无法检定")
                return@launch
            }
            practiceStore.set(
                com.moyun.academy.core.data.PracticeConfigStore.Config(
                    strategy = com.moyun.academy.core.usecase.StartBattleUseCase.PickStrategy.EXAM,
                    practice = true,
                    limit = plan.limit,
                    source = com.moyun.academy.core.data.PracticeConfigStore.Source.EXAM,
                    examKpIds = plan.kpIds,
                    examRotation = plan.rotation,
                    exam = plan.spec
                )
            )
            onReady()
        }
    }

    /** 编队：点击名士在前排/后排/移除间循环。 */
    fun toggleTeamSlot(id: String, position: Position) {
        val cur = _ui.value.team.toMutableList()
        val idx = cur.indexOfFirst { it.scholarId == id }
        if (idx >= 0) {
            if (cur[idx].position == position) cur.removeAt(idx)   // 再次点击同站位 → 移除
            else cur[idx] = TeamSlot(id, position)
        } else if (cur.size < 6) {
            cur.add(TeamSlot(id, position))
        } else {
            _ui.value = _ui.value.copy(message = "最多 6 名名士上阵")
            return
        }
        teamStore.save(cur)
        _ui.value = _ui.value.copy(team = cur)
    }

    fun saveTeam() {
        teamStore.save(_ui.value.team)
        _ui.value = _ui.value.copy(message = "编队已保存")
    }

    private fun applyGrow(r: GrowScholarUseCase.Result) {
        when (r) {
            is GrowScholarUseCase.Result.Ok -> {
                refresh()
                _ui.value = _ui.value.copy(
                    message = r.events.joinToString("、") { it.message }.ifBlank { "养成成功" }
                )
                // 好感变化可能刚跨过解锁阈值：重读传记，让详情页立刻反映解锁
                _ui.value.selectedId?.let {
                    loadBiography(it)
                    loadGrowthInfo(it)   // P23：升阶/突破后装备位与金币要立刻刷新
                    loadStarHint(it)     // P25：检定条件也可能刚变化（平均掌握度/星级）
                }
            }
            is GrowScholarUseCase.Result.Fail ->
                _ui.value = _ui.value.copy(message = r.reason)
        }
    }

    // P23：升级已改为结算自动入账（设计方案 9.1），不再提供手动「升级」按钮，避免空转按钮。
    fun rankUp(id: String) = viewModelScope.launch { applyGrow(grow.rankUp(id)) }
    fun breakthrough(id: String) = viewModelScope.launch { applyGrow(grow.breakthrough(id)) }

    /** P31：喂经验书（设计 9.1「经验书作为道具由任务发放」）。失败原因直接进 message。 */
    fun feedBook(id: String, bookId: String) = viewModelScope.launch {
        val r = feedBooks.feed(id, bookId, 1)
        _ui.value = _ui.value.copy(
            message = r.fold(
                onSuccess = {
                    "喂食${com.moyun.academy.core.domain.ItemCatalog.nameOf(bookId)}成功：经验 +${it.expGained}" +
                        if (it.levelsGained > 0) "（升 ${it.levelsGained} 级）" else ""
                },
                onFailure = { it.message ?: "喂食失败" }
            )
        )
        refresh()
        loadGrowthInfo(id)
    }
}
