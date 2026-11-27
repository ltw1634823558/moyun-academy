package com.moyun.academy.ui.graph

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
import com.moyun.academy.core.domain.GraphEdge
import com.moyun.academy.core.domain.GraphNode
import com.moyun.academy.core.domain.KnowledgeGraphEngine
import com.moyun.academy.core.domain.NodeState
import com.moyun.academy.core.domain.PlacedNode
import com.moyun.academy.core.model.Domain
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 一个章节的图谱切片。 */
data class ChapterGraph(
    val chapter: String,
    val domain: Domain,
    val nodes: List<PlacedNode>,
    val edges: List<GraphEdge>,
    val lit: Int,
    val total: Int
)

/** 领域筛选项。 */
data class DomainFilter(val domain: Domain, val chapterCount: Int, val kpCount: Int)

data class GraphUiState(
    val loading: Boolean = true,
    val domains: List<DomainFilter> = emptyList(),
    val selectedDomain: Domain? = null,
    val chapters: List<ChapterGraph> = emptyList(),
    val detail: PlacedNode? = null,
    val detailStatement: String = "",
    val totalKp: Int = 0,
    val litKp: Int = 0
)

/**
 * 知识图谱主页面（用户要求：给图谱一个主页入口，直接点击就能看）。
 *
 * 设计取舍：
 *  - 全库 1006 个节点一次性画在一张 Canvas 上既看不清也卡顿，因此**按章节切成多张图谱**，
 *    一章一个画布（每章 5~15 个节点，分层布局正好铺得开）；
 *  - 顶部按领域筛选，只渲染选中领域的章节（八领域全量时默认显示全部，可切换）；
 *  - 点节点弹详情（能力目标 + 掌握度 + 三态 + 建议先学），承接原 H2「点节点看详情」。
 */
@HiltViewModel
class GraphViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val refresh: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(GraphUiState())
    val ui: StateFlow<GraphUiState> = _ui.asStateFlow()

    private var allNodes: List<PlacedNode> = emptyList()
    private var allEdges: List<GraphEdge> = emptyList()
    private var kpStatements: Map<String, String> = emptyMap()

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
    }

    fun selectDomain(domain: Domain?) {
        val filteredChapters = buildChapters(allNodes, allEdges, domain)
        _ui.value = _ui.value.copy(selectedDomain = domain, chapters = filteredChapters)
    }

    fun showDetail(node: PlacedNode?, statement: String = "") {
        _ui.value = _ui.value.copy(detail = node, detailStatement = statement)
    }

    fun load() {
        viewModelScope.launch {
            val kps = learningDao.allKps()
            kpStatements = kps.associate { it.kpId to it.statement }

            // 前置依赖：每 KP 查一次（数量千级，毫秒级）
            val prereqs = kps.associate { kp -> kp.kpId to learningDao.prereqsOf(kp.kpId) }
            val graphNodes = kps.map {
                GraphNode(
                    kpId = it.kpId,
                    title = it.title,
                    mastery = it.mastery,
                    prereqIds = prereqs[it.kpId].orEmpty()
                )
            }
            val result = KnowledgeGraphEngine.compute(graphNodes)
            allNodes = result.nodes
            allEdges = result.edges

            val domainFilters = kps.groupBy { Domain.from(it.domainPath.take(2)) }
                .toList()
                .sortedBy { it.first.ordinal }
                .filter { it.second.isNotEmpty() }
                .map { (d, list) ->
                    DomainFilter(
                        domain = d,
                        chapterCount = list.map { chapterOf(it.kpId) }.distinct().size,
                        kpCount = list.size
                    )
                }

            val lit = allNodes.count { it.state == NodeState.LIT }
            _ui.value = GraphUiState(
                loading = false,
                domains = domainFilters,
                selectedDomain = _ui.value.selectedDomain,
                chapters = buildChapters(allNodes, allEdges, _ui.value.selectedDomain),
                totalKp = allNodes.size,
                litKp = lit
            )
        }
    }

    /** 章号：kp_id 前两段（D1.2.1.001 → D1.2）。 */
    private fun chapterOf(kpId: String): String =
        kpId.split('.').take(2).joinToString(".")

    private fun buildChapters(
        nodes: List<PlacedNode>,
        edges: List<GraphEdge>,
        domain: Domain?
    ): List<ChapterGraph> {
        val nodeById = nodes.associateBy { it.kpId }
        return nodes
            .groupBy { chapterOf(it.kpId) }
            .toList()
            .filter { (_, list) ->
                domain == null || Domain.from(list.first().kpId.take(2)) == domain
            }
            .sortedWith(compareBy({ Domain.from(it.first.take(2)).ordinal }, { chapterSortKey(it.first) }))
            .map { (chapter, list) ->
                val ids = list.map { it.kpId }.toSet()
                ChapterGraph(
                    chapter = chapter,
                    domain = Domain.from(chapter.take(2)),
                    nodes = list.sortedBy { it.layer },
                    // 只保留章节内的边（跨章前置在图谱上用文字标注，不画长连线）
                    edges = edges.filter { it.from in ids && it.to in ids },
                    lit = list.count { it.state == NodeState.LIT },
                    total = list.size
                )
            }
            .also { _ ->
                // 详情查询需要节点索引；保留引用避免重复计算
                if (nodeById.isEmpty()) Unit
            }
    }

    /** 章号数值排序：D2.10 排在 D2.2 之后（字符串序会颠倒）。 */
    private fun chapterSortKey(chapter: String): Int =
        chapter.substringAfter('.').toIntOrNull() ?: 0

    fun statementOf(kpId: String): String = kpStatements[kpId].orEmpty()
}

@Composable
fun GraphScreen(
    onBack: () -> Unit,
    onOpenKp: (String) -> Unit = {},
    vm: GraphViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("返回") }
                Spacer(Modifier.weight(1f))
                Text("知识图谱", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
            }
        }

        item {
            Text(
                "已点亮 ${ui.litKp} / ${ui.totalKp} 个知识点 · 双指缩放，点击节点看详情",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item { Spacer(Modifier.height(10.dp)) }

        // 领域筛选
        item {
            DomainFilterRow(
                domains = ui.domains,
                selected = ui.selectedDomain,
                onSelect = { vm.selectDomain(it) }
            )
        }

        item { Spacer(Modifier.height(12.dp)) }
        item { GraphLegend() }
        item { Spacer(Modifier.height(12.dp)) }

        if (ui.chapters.isEmpty()) {
            item {
                Text(
                    if (ui.loading) "加载中…" else "该领域暂无图谱节点",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        } else {
            items(ui.chapters, key = { it.chapter }) { chapter ->
                ChapterGraphCard(
                    chapter = chapter,
                    onNodeClick = { node ->
                        vm.showDetail(node, vm.statementOf(node.kpId))
                    }
                )
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // 节点详情
    ui.detail?.let { node ->
        AlertDialog(
            onDismissRequest = { vm.showDetail(null) },
            title = { Text(node.title) },
            text = {
                Column(Modifier.heightIn(max = 380.dp)) {
                    Text("编号 ${node.kpId}", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "状态：${stateText(node.state)} · 掌握度 ${(node.mastery * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium
                    )
                    if (ui.detailStatement.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text("能力目标", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(ui.detailStatement, style = MaterialTheme.typography.bodySmall)
                    }
                    if (node.suggestFirst.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "建议先学：${node.suggestFirst.joinToString("、")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            },
            confirmButton = {
                Row {
                    if (node.suggestFirst.isEmpty()) {
                        TextButton(onClick = {
                            onOpenKp(node.kpId)
                            vm.showDetail(null)
                        }) { Text("去练习这个点") }
                    }
                    TextButton(onClick = { vm.showDetail(null) }) { Text("关闭") }
                }
            }
        )
    }
}

@Composable
private fun DomainFilterRow(
    domains: List<DomainFilter>,
    selected: Domain?,
    onSelect: (Domain?) -> Unit
) {
    // 横向滚动，避免八领域按钮溢出屏幕（原 P42 踩过的同类问题）
    LazyRowCompat {
        item { FilterChipCompat("全部", selected == null) { onSelect(null) } }
        domains.forEach { d ->
            item {
                FilterChipCompat(
                    "${d.domain.code} ${d.domain.label}",
                    selected == d.domain
                ) { onSelect(d.domain) }
            }
        }
    }
}

@Composable
private fun ChapterGraphCard(chapter: ChapterGraph, onNodeClick: (PlacedNode) -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${chapter.chapter} · ${chapter.domain.label}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${chapter.nodes.size} 个知识点 · 已点亮 ${chapter.lit}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "${(chapter.lit * 100f / chapter.total.coerceAtLeast(1)).toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(8.dp))
            KnowledgeGraphCanvas(
                nodes = chapter.nodes,
                edges = chapter.edges,
                onNodeClick = onNodeClick,
                nodeHeight = maxOf(200, (chapter.nodes.maxOfOrNull { it.layer } ?: 0) * 68 + 120)
            )
        }
    }
}

@Composable
private fun GraphLegend() {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        LegendDot("已点亮", MaterialTheme.colorScheme.primary, filled = true)
        LegendDot("可点亮", MaterialTheme.colorScheme.tertiary, filled = false)
        LegendDot("锁定", MaterialTheme.colorScheme.outline, filled = false)
    }
}

@Composable
private fun LegendDot(label: String, color: androidx.compose.ui.graphics.Color, filled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            color = if (filled) color.copy(alpha = 0.25f) else androidx.compose.ui.graphics.Color.Transparent,
            shape = RoundedCornerShape(3.dp),
            modifier = Modifier.size(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, color)
        ) {}
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun FilterChipCompat(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
    )
}

private fun stateText(state: NodeState): String = when (state) {
    NodeState.LIT -> "已点亮"
    NodeState.READY -> "可点亮"
    NodeState.LOCKED -> "锁定"
}

/** LazyRow 的轻量包装（避免局部 import 冲突）。 */
@Composable
private fun LazyRowCompat(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}
