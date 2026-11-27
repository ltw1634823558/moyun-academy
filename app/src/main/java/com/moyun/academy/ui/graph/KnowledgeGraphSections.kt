package com.moyun.academy.ui.graph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.GraphEdge
import com.moyun.academy.core.domain.KnowledgeGraphLabels
import com.moyun.academy.core.domain.NodeState
import com.moyun.academy.core.domain.PlacedNode

/**
 * P17 技能树 DAG 图谱（设计方案 20.4 / 第 10 节）；P46 补全可读性与可操作性。
 *
 * 一章一小图：分层布局（layer 为行，根节点在上），章内前置→后继画连线；
 * 三态配色（已点亮碧 / 可点亮金 / 锁定灰），锁定节点自带「建议先学」提示；
 * 跨章前置以「⛓」标注（跨章连线不画，避免全图蜘蛛网）。
 * 纯静态布局，无动画——天然兼容「减少动效」。
 *
 * P46 三条补全（原状见 docs/P46实施说明.md）：
 *  1. **每个节点一句话**：节点卡片视觉上 3~4 段文字，各自是独立无障碍节点，读屏要滑 4 次；
 *     现用 `clearAndSetSemantics` 合成「编号 标题，掌握度 N%，三态[，含跨章前置][，建议先学 X]」；
 *  2. **节点可点**：点开已有的卡牌详情面板（20.4「点击节点→已挂题目列表」此前只在列表视图有）；
 *  3. **章标题成 heading**：83 章没有层级，TalkBack 用户无法按标题跳转，只能在长列表里逐条滑。
 */

/** UI 侧章节分组：全量图谱按章切片后供绘图。 */
data class ChapterGraph(
    val chapter: String,
    /** 所属领域名（如「编程语言」）。原先只有 `D1.1` 这样的编号，读屏无法知道是哪一块知识。 */
    val domainLabel: String = "",
    val nodes: List<PlacedNode>,
    val edges: List<GraphEdge>
)

// 节点与间距的固定几何（dp）：offset 布局 + Canvas 画边共用同一套坐标
private val NodeW = 112.dp
private val NodeH = 78.dp
private val HGap = 18.dp
private val VGap = 40.dp

/**
 * 三态图例 + 跨章标记说明。
 *
 * 抽成独立 composable 是因为图谱改为「一章一个列表项」后，图例只能出现一次；
 * 而四个色块各自是一个独立文本节点，读屏会念成「已点亮 / 可点亮 / 锁定 / ⛓ 跨章前置」四个碎片、
 * 且不知道这是图例。这里合成一句带上下文的说明。
 */
@Composable
fun KnowledgeGraphLegend(modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = KnowledgeGraphLabels.LEGEND },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendDot(MaterialTheme.colorScheme.primary, "已点亮")
        LegendDot(MaterialTheme.colorScheme.tertiary, "可点亮")
        LegendDot(MaterialTheme.colorScheme.outline, "锁定")
        Text("⛓ 跨章前置", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 单章图谱：章标题（heading + 概览句）+ 分层节点与章内连线。
 *
 * @param onNodeClick 点击节点 → 打开卡牌详情（传 kpId）
 */
@Composable
fun ChapterGraphSection(
    ch: ChapterGraph,
    onNodeClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lit = ch.nodes.count { it.state == NodeState.LIT }
    val ready = ch.nodes.count { it.state == NodeState.READY }
    val locked = ch.nodes.count { it.state == NodeState.LOCKED }
    // 三态计数由文案层现算，视觉这两个 Text 只做展示，读屏走同一句（口径不漂移）
    val desc = KnowledgeGraphLabels.chapterLabel(ch.chapter, ch.domainLabel, ch.nodes)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                // 视觉是「章号 + 亮/学/锁」，两块文本会被拆成两条朗读且缺少「这是概览」的语境；
                // 合成一句后既是概览也是 heading 跳转锚点。
                .clearAndSetSemantics {
                    contentDescription = desc
                    heading()
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                ch.chapter,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "亮 $lit · 学 $ready · 锁 $locked",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val layers = ch.nodes.groupBy { it.layer }.toSortedMap()
        val maxCols = layers.values.maxOfOrNull { it.size } ?: 0
        if (maxCols == 0) return@Column
        val canvasW = NodeW * maxCols + HGap * (maxCols - 1)
        val canvasH = NodeH * layers.size + VGap * (layers.size - 1)

        // 章内行号（0 起连续）而非原始 layer 值：全量分层后按章切片，章内 layer 可能有空洞。
        // 同层内顺序已由引擎按 kpId 排序；存 Dp 中心点，px 换算延迟到 DrawScope。
        val rowOfLayer = layers.keys.withIndex().associate { (row, layer) -> layer to row }
        val pos = HashMap<String, Pair<Dp, Dp>>()
        layers.forEach { (layer, nodes) ->
            val row = rowOfLayer.getValue(layer)
            nodes.forEachIndexed { col, n ->
                val x = (NodeW + HGap) * col + NodeW / 2
                val y = (NodeH + VGap) * row + NodeH / 2
                pos[n.kpId] = x to y
            }
        }

        // Canvas 的绘制 lambda 不是 @Composable 上下文，颜色必须先在作用域内取好再捕获。
        val edgeLitColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
        val edgeLockedColor = MaterialTheme.colorScheme.outlineVariant
        val nodeSurface = MaterialTheme.colorScheme.surfaceVariant
        val nodeOutline = MaterialTheme.colorScheme.outline

        Box(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Box(Modifier.requiredWidth(canvasW).requiredHeight(canvasH)) {
                // 连线层：章内边画二次贝塞尔，锁定边偏灰、点亮边偏金
                Canvas(Modifier.matchParentSize()) {
                    ch.edges.forEach { e ->
                        val fromDp = pos[e.from] ?: return@forEach
                        val toDp = pos[e.to] ?: return@forEach
                        val from = Offset(fromDp.first.toPx(), fromDp.second.toPx())
                        val to = Offset(toDp.first.toPx(), toDp.second.toPx())
                        val startY = from.y + NodeH.toPx() / 2
                        val endY = to.y - NodeH.toPx() / 2
                        val path = Path().apply {
                            moveTo(from.x, startY)
                            quadraticTo(
                                from.x, startY + (endY - startY) / 2f,
                                to.x, endY
                            )
                        }
                        val toNode = ch.nodes.firstOrNull { it.kpId == e.to }
                        drawPath(
                            path,
                            color = if (toNode?.state == NodeState.LIT) edgeLitColor else edgeLockedColor,
                            style = Stroke(width = 2f)
                        )
                    }
                }
                // 节点层
                layers.forEach { (layer, nodes) ->
                    val row = rowOfLayer.getValue(layer)
                    nodes.forEachIndexed { col, n ->
                        GraphNodeChip(
                            node = n,
                            crossChapter = crossRefs(n, ch),
                            onClick = { onNodeClick(n.kpId) },
                            modifier = Modifier.offset(
                                x = (NodeW + HGap) * col,
                                y = (NodeH + VGap) * row
                            ).size(NodeW, NodeH)
                        )
                    }
                }
            }
        }
    }
}

/** 跨章前置（prereqId 不在本章节点集内）→ 返回 true。 */
private fun crossRefs(node: PlacedNode, ch: ChapterGraph): Boolean {
    val ids = ch.nodes.map { it.kpId }.toSet()
    return node.prereqIds.any { it !in ids }
}

@Composable
private fun GraphNodeChip(
    node: PlacedNode,
    crossChapter: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bg, border, dim) = when (node.state) {
        NodeState.LIT -> Triple(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), MaterialTheme.colorScheme.primary, false)
        NodeState.READY -> Triple(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f), MaterialTheme.colorScheme.tertiary, false)
        NodeState.LOCKED -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
            true
        )
    }
    val stateLabel = KnowledgeGraphLabels.stateLabel(node.state)
    val desc = KnowledgeGraphLabels.nodeLabel(node, crossChapter)
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            // clickable 的语义会被后面的 clearAndSetSemantics 清掉，因此显式补一条 onClick：
            // 读屏双击走这条 action，物理点击仍由 clickable 的 pointerInput 处理，两者不重复触发。
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = desc
                role = Role.Button
                onClick(label = "查看卡牌详情") {
                    onClick()
                    true
                }
            }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (crossChapter) {
                Text("⛓", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(2.dp))
            }
            Text(
                node.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${(node.mastery * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else border
            )
            Spacer(Modifier.weight(1f))
            Text(
                stateLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else border
            )
        }
        if (node.state == NodeState.LOCKED && node.suggestFirst.isNotEmpty()) {
            Text(
                "建议先学 ${node.suggestFirst.joinToString("、")}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
