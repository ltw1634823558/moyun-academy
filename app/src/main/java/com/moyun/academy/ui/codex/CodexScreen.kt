package com.moyun.academy.ui.codex

import com.moyun.academy.ui.components.BackButton
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.MoyunTopBar
import com.moyun.academy.ui.components.Pressable
import com.moyun.academy.ui.components.SearchCapsule
import com.moyun.academy.ui.components.SegmentedPill
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MSpace

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeomSize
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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 图鉴单条知识点。 */
data class CodexItem(
    val kpId: String,
    val title: String,
    val statement: String,
    val domain: Domain,
    val mastery: Float,
    val level: Int,
    val cardCount: Int,
    /** 有真实作答即点亮（掌握度另算）。 */
    val lit: Boolean = false
)

/** 领域收集统计。 */
data class CodexDomainStat(
    val domain: Domain,
    val total: Int,
    val lit: Int
)

/** 视图模式：列表 / 图谱（图谱即原 P17/P46 的章内技能树）。 */
enum class CodexView { LIST, GRAPH }

data class CodexUiState(
    val loading: Boolean = true,
    val view: CodexView = CodexView.LIST,
    /** 图谱领域筛选（空=全部）。 */
    val graphDomainFilter: String = "",
    /** 图谱按章切片（原 ChapterGraphSection 的输入）。 */
    val chapters: List<com.moyun.academy.ui.graph.ChapterGraph> = emptyList(),
    val totalKp: Int = 0,
    val litKp: Int = 0,
    val totalCards: Int = 0,
    val domainStats: List<CodexDomainStat> = emptyList(),
    val items: List<CodexItem> = emptyList(),
    val query: String = "",
    val selected: CodexItem? = null
)

/**
 * 图鉴（H 模块保留）。
 *
 * H1 知识点列表 + 收集完成度（八领域分列）、H3 卡牌详情（含已挂题目数量）。
 * H2 技能树 DAG 图谱：原 KnowledgeGraph.kt 依赖 Canvas 自绘 + 300 行布局逻辑，
 * 属 K 视觉体系；此处改为按章分组的列表视图，保留三态语义（已点亮/可点亮/锁定）。
 * 已移除：名士传记（数据源 scholar_kp 属 C 模块）。
 */
@HiltViewModel
class CodexViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val refresh: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(CodexUiState())
    val ui: StateFlow<CodexUiState> = _ui.asStateFlow()

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
    }

    fun setGraphDomainFilter(code: String) {
        _ui.value = _ui.value.copy(graphDomainFilter = code)
    }

    fun setView(v: CodexView) {
        _ui.value = _ui.value.copy(view = v)
    }

    fun setQuery(q: String) {
        _ui.value = _ui.value.copy(query = q)
    }

    fun select(item: CodexItem?) {
        _ui.value = _ui.value.copy(selected = item)
    }

    fun load() {
        viewModelScope.launch {
            val kps = learningDao.allKps()
            val cards = learningDao.allCards().groupBy { it.kpId }
            // 有作答即点亮（复习局与练习局都写 battle_answers，练习同样会点亮）。
            val answered = learningDao.answeredKpIds().toSet()
            fun isLit(kpId: String, mastery: Float) =
                kpId in answered || mastery >= com.moyun.academy.core.domain.KnowledgeGraphEngine.LIT_THRESHOLD
            val lit = kps.count { isLit(it.kpId, it.mastery) }

            val domainStats = kps.groupBy { it.domainPath.take(2) }
                .toList()
                .sortedBy { (code, _) -> Domain.from(code).ordinal }
                .filter { it.second.isNotEmpty() }
                .map { (code, list) ->
                    CodexDomainStat(
                        domain = Domain.from(code),
                        total = list.size,
                        lit = list.count { isLit(it.kpId, it.mastery) }
                    )
                }

            val items = kps.map { kp ->
                CodexItem(
                    kpId = kp.kpId,
                    title = kp.title,
                    statement = kp.statement,
                    domain = Domain.from(kp.domainPath.take(2)),
                    mastery = kp.mastery,
                    level = kp.currentLevel,
                    cardCount = cards[kp.kpId]?.size ?: 0,
                    lit = isLit(kp.kpId, kp.mastery)
                )
            }.sortedWith(compareBy({ it.domain.ordinal }, { it.kpId }))

            // 图谱：沿用原 P17/P46 的章内技能树实现（KnowledgeGraphEngine 分层 + ChapterGraphSection 绘制），
            // 不做任何重新设计——这里只负责把 KP 组装成引擎输入、按章切片。
            // 前置关系一次取回：旧实现对每个知识点各查一次库（全库 1246 次），且每次结算后都重跑。
            val prereqs = com.moyun.academy.core.data.UnlockScope.prereqsByKp(learningDao.allPrereqs())
            val graph = com.moyun.academy.core.domain.KnowledgeGraphEngine.compute(
                kps.map {
                    com.moyun.academy.core.domain.GraphNode(
                        kpId = it.kpId,
                        title = it.title,
                        mastery = it.mastery,
                        answered = it.kpId in answered,
                        prereqIds = prereqs[it.kpId].orEmpty()
                    )
                }
            )
            val domainLabelOf = kps.associate { it.kpId to Domain.from(it.domainPath.take(2)).label }
            val chapters = graph.nodes
                .groupBy { it.kpId.split('.').take(2).joinToString(".") }
                .toList()
                .sortedWith(compareBy({ it.first.substringBefore('.').drop(1).toIntOrNull() ?: 0 },
                                      { it.first.substringAfter('.').toIntOrNull() ?: 0 }))
                .map { (chapter, list) ->
                    val ids = list.map { it.kpId }.toSet()
                    com.moyun.academy.ui.graph.ChapterGraph(
                        chapter = chapter,
                        domainLabel = domainLabelOf[list.first().kpId].orEmpty(),
                        nodes = list.sortedBy { it.layer },
                        edges = graph.edges.filter { it.from in ids && it.to in ids }
                    )
                }

            _ui.value = _ui.value.copy(
                loading = false,
                totalKp = kps.size,
                litKp = lit,
                totalCards = cards.values.sumOf { it.size },
                domainStats = domainStats,
                items = items,
                chapters = chapters
            )
        }
    }
}

@Composable
fun CodexScreen(
    onBack: () -> Unit,
    /** 从这个知识点直接开一局测验（图谱节点与图鉴列表共用同一入口）。 */
    onLearnKp: (String, String) -> Unit = { _, _ -> },
    vm: CodexViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()
    val filtered = remember(ui.items, ui.query) {
        if (ui.query.isBlank()) ui.items
        else ui.items.filter {
            it.title.contains(ui.query, ignoreCase = true) || it.kpId.contains(ui.query, ignoreCase = true)
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            MoyunTopBar(title = "图鉴", onBack = onBack)
        }
        item { Spacer(Modifier.height(MSpace.xs.dp)) }

        // 收集完成度（圆形进度条）
        item {
            GlassSurface(tier = GlassTier.card) {
                Column(Modifier.padding(MSpace.lg.dp)) {
                    Text("收集完成度", style = MaterialTheme.typography.labelMedium, color = LocalMoyunSurfaces.current.textTertiary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "知识点 ${ui.litKp}/${ui.totalKp} · 卡牌 ${ui.totalCards} 张",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    // 总进度大圆环
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularPercentRing(
                            percent = if (ui.totalKp == 0) 0f else ui.litKp.toFloat() / ui.totalKp,
                            label = "总进度",
                            size = 72.dp
                        )
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(
                                "${(if (ui.totalKp == 0) 0f else ui.litKp.toFloat() / ui.totalKp * 100).toInt()}%",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "已点亮 ${ui.litKp} / ${ui.totalKp} 知识点",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    // 八领域小圆环网格（每行 4 个）
                    val rows = ui.domainStats.chunked(4)
                    rows.forEach { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            row.forEach { d ->
                                CircularPercentRing(
                                    percent = if (d.total == 0) 0f else d.lit.toFloat() / d.total,
                                    label = d.domain.label,
                                    size = 52.dp
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }

        // 视图切换：列表 / 图谱。图谱就是原来的章内技能树（P17/P46 实现），
        // 这里只提供一个入口，不改变图谱本身的设计。
        item {
            SegmentedPill(
                options = listOf("列表", "图谱"),
                selectedIndex = if (ui.view == CodexView.LIST) 0 else 1,
                onSelected = { i ->
                    vm.setView(if (i == 0) CodexView.LIST else CodexView.GRAPH)
                }
            )
            Spacer(Modifier.height(MSpace.md.dp))
        }

        if (ui.view == CodexView.GRAPH) {
            // 领域快速导航栏（固定在图谱顶部）
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = ui.graphDomainFilter.isEmpty(),
                            onClick = { vm.setGraphDomainFilter("") },
                            label = { Text("全部") }
                        )
                    }
                    items(ui.domainStats) { d ->
                        FilterChip(
                            selected = ui.graphDomainFilter == d.domain.code,
                            onClick = { vm.setGraphDomainFilter(d.domain.code) },
                            label = { Text(d.domain.label) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            item { com.moyun.academy.ui.graph.KnowledgeGraphLegend() }
            item { Spacer(Modifier.height(8.dp)) }
            val filteredChapters = if (ui.graphDomainFilter.isEmpty()) ui.chapters
                else ui.chapters.filter { it.chapter.startsWith(ui.graphDomainFilter + ".") }
            items(filteredChapters, key = { it.chapter }) { ch ->
                com.moyun.academy.ui.graph.ChapterGraphSection(
                    ch = ch,
                    onNodeClick = { kpId ->
                        ui.items.firstOrNull { it.kpId == kpId }?.let { vm.select(it) }
                    }
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        if (ui.view == CodexView.LIST) {
        item {
            SearchCapsule(
                query = ui.query,
                onQueryChange = { vm.setQuery(it) },
                placeholder = "搜索标题或编号"
            )
        }
        item { Spacer(Modifier.height(MSpace.sm.dp)) }

        items(filtered, key = { it.kpId }) { item ->
            Pressable(onClick = { vm.select(item) }) {
                GlassSurface(tier = GlassTier.card) {
                    Column(Modifier.padding(MSpace.lg.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            item.kpId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            stateLabel(item),
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                item.lit -> MaterialTheme.colorScheme.primary
                                item.mastery > 0f -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(item.title, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "掌握 ${(item.mastery * 100).toInt()}% · L${item.level} · ${item.cardCount} 张卡",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(MSpace.xxl.dp)) }
        }
    }

    // 详情面板（H3 卡牌详情）
    ui.selected?.let { item ->
        AlertDialog(
            onDismissRequest = { vm.select(null) },
            title = { Text(item.title) },
            text = {
                // 能力目标有的很长：不给滚动的话超出 400dp 的部分会被裁掉，读不到结尾
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    Text("编号：${item.kpId}", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(6.dp))
                    Text("领域：${item.domain.label}", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "掌握度 ${(item.mastery * 100).toInt()}% · 当前等级 L${item.level} · 已挂题目 ${item.cardCount} 张",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("能力目标", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(item.statement, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Row {
                    Button(onClick = {
                        vm.select(null)
                        onLearnKp(item.kpId, item.title)
                    }) { Text("学习这个知识点") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { vm.select(null) }) { Text("关闭") }
                }
            }
        )
    }
}

/**
 * 三态语义：有作答即「已点亮」；答过但没点亮（理论上不会出现）或存在残留掌握度时显示「学习中」。
 * 掌握度本身单独展示，不再承担「亮不亮」的判定。
 */
private fun stateLabel(item: CodexItem): String = when {
    item.lit -> "已点亮"
    item.mastery > 0f -> "学习中"
    else -> "未开始"
}

/**
 * 圆形百分比进度环。
 */
@Composable
private fun CircularPercentRing(
    percent: Float,
    label: String,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val p = percent.coerceIn(0f, 1f)
    val strokePx = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 0.1f).toPx() }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val progressColor = MaterialTheme.colorScheme.primary
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
            Canvas(Modifier.size(size)) {
                val inset = strokePx / 2
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(strokePx),
                    topLeft = Offset(inset, inset),
                    size = GeomSize(this.size.width - strokePx, this.size.height - strokePx)
                )
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * p,
                    useCenter = false,
                    style = Stroke(strokePx, cap = StrokeCap.Round),
                    topLeft = Offset(inset, inset),
                    size = GeomSize(this.size.width - strokePx, this.size.height - strokePx)
                )
            }
            val pctText = (p * 100).toInt().toString() + "%"
            Text(
                pctText,
                style = if (size > 60.dp) MaterialTheme.typography.titleSmall
                        else MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
