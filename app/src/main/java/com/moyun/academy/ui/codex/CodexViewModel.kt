package com.moyun.academy.ui.codex

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.toKp
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.ChapterOrdering
import com.moyun.academy.core.domain.GraphNode
import com.moyun.academy.core.domain.KnowledgeGraphEngine
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class KpUi(
    val kp: KnowledgePoint,
    val unlocked: Boolean,
    val prereqTitles: List<String>,
    /**
     * P25：升级检定就绪度（掌握度 ≥80% + 最近连对 3 次 + 题目够 2 道）。
     * 此前 `currentLevel` 恒为 1——图鉴写着「等级 1/4」，但 `LevelUpKpUseCase` 零调用。
     */
    val readiness: com.moyun.academy.core.domain.PromotionRules.Readiness? = null
)
/** P32 / 设计 20.4「已挂题目列表」：一个 KP 下每张已发布卡的摘要。 */
data class CardBriefUi(
    val cardId: String,
    val typeLabel: String,
    val difficulty: Int,
    val levelLabel: String,
    val question: String,
    val sourceRef: String
)

/** P32 / 设计 19「CardDetailScreen」：点击知识点节点后的详情面板载荷。 */
data class CardDetailUi(
    val kpId: String,
    val title: String,
    val statement: String,
    val mastery: Float,
    val level: Int,
    val targetLevel: Int,
    val sourceRef: String,
    val cards: List<CardBriefUi>
)

data class CodexUiState(
    val byDomain: List<Pair<Domain, List<KpUi>>> = emptyList(),
    val graph: List<ChapterGraph> = emptyList(),  // P17：技能树 DAG 图谱（按章切片）
    val loading: Boolean = true,
    /** 可检定的 KP 数（图鉴头部提示用）。 */
    val examReadyCount: Int = 0,
    /** P30：图鉴收集完成度（设计 11 节「收集全领域卡牌，展示完成度」）。 */
    val collection: CollectionUi? = null,
    /** P32：当前打开的知识点卡牌详情（设计 19/20.4），null = 未打开。 */
    val detail: CardDetailUi? = null
)

/**
 * P30 图鉴收集完成度。口径：
 *  - **点亮** = 掌握度 ≥ 0.8 的 KP（与技能树/境界同口径）；
 *  - **收录** = battle_answers 中答过 ≥1 次的卡（与挑战/连对同口径，只认真实答题）；
 *  - **名士收集** = 已拥有名士数。
 */
data class CollectionUi(
    val litKps: Int,
    val totalKps: Int,
    val collectedCards: Int,
    val totalCards: Int,
    val ownedScholars: Int,
    val totalScholars: Int,
    /** 分领域点亮进度（领域, 已点亮, 总数）。 */
    val domainRows: List<Triple<Domain, Int, Int>>
) {
    val kpRatio: Float get() = if (totalKps <= 0) 0f else litKps.toFloat() / totalKps
    val cardRatio: Float get() = if (totalCards <= 0) 0f else collectedCards.toFloat() / totalCards
}

/** 图鉴 / 技能树基础版（P1-13）：KP 状态、掌握度、来源与前置解锁态。 */
@HiltViewModel
class CodexViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val gameDao: com.moyun.academy.core.data.room.dao.GameDao,
    private val scholarDao: com.moyun.academy.core.data.room.dao.ScholarDao,
    private val exam: com.moyun.academy.core.usecase.ExamUseCase,
    private val practiceStore: com.moyun.academy.core.data.PracticeConfigStore,
    private val refreshSignal: com.moyun.academy.core.data.DataRefreshSignal
) : ViewModel() {
    private val _ui = MutableStateFlow(CodexUiState())
    val ui: StateFlow<CodexUiState> = _ui.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { refreshSignal.events.collect { refresh() } }
    }

    fun refresh() {
        viewModelScope.launch {
            val kps = learningDao.allKps().map { it.toKp() }
            val byId = kps.associateBy { it.kpId }
            val prereqs = kps.associate { it.kpId to learningDao.prereqsOf(it.kpId) }
            val mastery = kps.associate { it.kpId to it.mastery }
            // P25：一次算完全库检定就绪度（批量查询，不是 626 次单查）
            val promotions = runCatching { exam.readinessAll() }.getOrDefault(emptyMap())
            val items = kps.map { kp ->
                KpUi(
                    kp = kp,
                    unlocked = prereqs[kp.kpId].orEmpty().all { (mastery[it] ?: 0f) >= 0.8f },
                    prereqTitles = prereqs[kp.kpId].orEmpty().mapNotNull { byId[it]?.title },
                    readiness = promotions[kp.kpId]
                )
            }
            // 按「实际有内容的领域」动态分组（规则统一在 DomainGrouping，见 P19-L）。
            // 此前硬编码 D3/D6，导致 D2 的 167 个 KP 在图鉴里完全不可见。
            val grouped = items.groupBy { it.kp.domain }
                .toList()
                .sortedBy { (d, _) -> d.ordinal }
                .filter { it.second.isNotEmpty() }
                .map { (d, its) -> d to its }

            // P17 技能树图谱：全量 KP 上统一计算（跨章前置才能正确判定三态/建议），
            // 再按 kpId 章节前缀（如 D3.1）切片成一章一小图。
            val graph = runCatching {
                val result = KnowledgeGraphEngine.compute(
                    kps.map {
                        GraphNode(it.kpId, it.title, it.mastery, prereqs[it.kpId].orEmpty())
                    }
                )
                val placedById = result.nodes.associateBy { it.kpId }
                // P46：章 → 领域名。读屏只念「D1.1」时用户不知道这是哪一块知识，补上「编程语言」。
                val chapterDomain = kps.groupBy({ chapterOf(it.kpId) }, { it.domain.label })
                    .mapValues { (_, labels) -> labels.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty() }
                // P46：章顺序必须按「章号数值」排，不能用 toSortedMap() 的字符串序——
                // 字符串序会把 D2.10 排在 D2.2 前面（D2 有 19 章、D3 18 章、D6 31 章），
                // 学习路径直接错乱：用户读到的是 D2.1 → D2.10…D2.19 → D2.2。
                kps.groupBy({ chapterOf(it.kpId) }, { it.kpId })
                    .toList()
                    .sortedWith(compareBy({ ChapterOrdering.key(it.first).first }, { ChapterOrdering.key(it.first).second }))
                    .map { (chapter, ids) ->
                        val idSet = ids.toSet()
                        ChapterGraph(
                            chapter = chapter,
                            domainLabel = chapterDomain[chapter].orEmpty(),
                            nodes = ids.sorted().mapNotNull { placedById[it] },
                            // 只画章内边；跨章前置在节点上以「⛓」标注（跨章连线会成蜘蛛网）
                            edges = result.edges.filter { it.from in idSet && it.to in idSet }
                        )
                    }
            }.getOrDefault(emptyList())

            // P30：图鉴收集完成度——点亮 KP / 收录卡 / 名士收集 + 分领域进度
            val collection = runCatching {
                val domainRows = grouped.map { (d, its) ->
                    Triple(d, its.count { it.kp.mastery >= 0.8f }, its.size)
                }
                CollectionUi(
                    litKps = kps.count { it.mastery >= 0.8f },
                    totalKps = kps.size,
                    collectedCards = gameDao.answersSince(0L).map { it.cardId }.toSet().size,
                    totalCards = learningDao.allCards().size,
                    ownedScholars = scholarDao.ownedProgressOnce().size,
                    totalScholars = com.moyun.academy.core.data.StaticContent.scholars.size,
                    domainRows = domainRows
                )
            }.getOrNull()

            _ui.value = CodexUiState(
                byDomain = grouped,
                graph = graph,
                loading = false,
                examReadyCount = promotions.values.count { it.canExam },
                collection = collection
            )
        }
    }

    /**
     * P32 / 设计 19 + 20.4：打开知识点卡牌详情。
     * 关键口径：只列 **已发布卡**（cardsByKp 的 status=1 闸门），草稿/待修不展示；
     * 题干做摘要截断，避免长题把详情面板撑爆。
     */
    fun openCardDetail(kpId: String) {
        viewModelScope.launch {
            val kp = _ui.value.byDomain.asSequence().flatMap { it.second.asSequence() }
                .firstOrNull { it.kp.kpId == kpId }?.kp ?: return@launch
            val briefs = runCatching { learningDao.cardsByKp(kpId) }.getOrDefault(emptyList())
                .map { c ->
                    val type = com.moyun.academy.core.model.CardType.entries.getOrNull(c.type)
                        ?: com.moyun.academy.core.model.CardType.SINGLE_CHOICE
                    CardBriefUi(
                        cardId = c.cardId,
                        typeLabel = com.moyun.academy.core.domain.AnswerEvaluator.typeLabel(type),
                        difficulty = c.difficulty,
                        levelLabel = com.moyun.academy.core.domain.AbilityLevelRules.describe(type, c.difficulty),
                        question = c.question.let { if (it.length > 80) it.take(80) + "…" else it },
                        sourceRef = c.sourceRef
                    )
                }
            _ui.value = _ui.value.copy(
                detail = CardDetailUi(
                    kpId = kp.kpId,
                    title = kp.title,
                    statement = kp.statement,
                    mastery = kp.mastery,
                    level = kp.currentLevel,
                    targetLevel = kp.targetLevel,
                    sourceRef = kp.sourceRef,
                    cards = briefs
                )
            )
        }
    }

    fun closeCardDetail() {
        _ui.value = _ui.value.copy(detail = null)
    }

    /**
     * P25：发起知识点升级检定——写出题范围 + 规格到 PracticeConfigStore，页面负责导航。
     * 通过与否由那场战斗的真实作答决定（不再有「examAllCorrect = true」这种伪检定）。
     */
    fun startKpExam(kpId: String, onReady: () -> Unit) {
        viewModelScope.launch {
            val plan = exam.prepareKpExam(kpId).getOrElse { return@launch }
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

    /** kpId 的章节前缀：D3.1.1.001 → D3.1。 */
    private fun chapterOf(kpId: String): String =
        kpId.split(".").let { if (it.size >= 2) "${it[0]}.${it[1]}" else kpId }
}
