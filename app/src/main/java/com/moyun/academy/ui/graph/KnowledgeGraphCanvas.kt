package com.moyun.academy.ui.graph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.NodeState
import com.moyun.academy.core.domain.PlacedNode

/**
 * 技能树图谱画布（裁剪重构后重建）。
 *
 * 原 `ui/codex/KnowledgeGraph.kt`（289 行）随 K 视觉体系一起删除；本文件重建同职责组件：
 *  - 按 [PlacedNode.layer] 分层布局（同层横向排开），层间画前置→后继连线；
 *  - 三态配色：已点亮（主色）/ 可点亮（第三色）/ 锁定（灰）；
 *  - 支持双指缩放与拖动（节点多时必需）；
 *  - 点节点回调，交给调用方展示详情。
 *
 * 纯 Compose Canvas 绘制，不引入自绘图标的 K 模块依赖。
 */
@Composable
fun KnowledgeGraphCanvas(
    nodes: List<PlacedNode>,
    edges: List<com.moyun.academy.core.domain.GraphEdge>,
    onNodeClick: (PlacedNode) -> Unit,
    modifier: Modifier = Modifier,
    nodeHeight: Int = 260,
    /** 内容行数超过该值时不再继续增高，改由双指缩放查看。 */
    maxHeightDp: Int = 420
) {
    if (nodes.isEmpty()) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                "图谱暂无节点",
                modifier = Modifier.padding(24.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        return
    }

    val measurer = rememberTextMeasurer()
    val litColor = MaterialTheme.colorScheme.primary
    val readyColor = MaterialTheme.colorScheme.tertiary
    val lockedColor = MaterialTheme.colorScheme.outline
    val edgeColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurface
    val dimColor = MaterialTheme.colorScheme.onSurfaceVariant

    // 布局参数（像素）。节点宽度需容纳「6 个汉字 + 边距」，否则文字会溢出框外造成
    // 相邻节点视觉重叠（真机走查发现的缺陷）。
    val nodeW = 108f
    val nodeH = 46f
    val gapX = 18f
    val gapY = 58f

    // 按层分组，层内按 kpId 排序保证可复现。
    // 同层节点过多时横向必然溢出（一章 25 个点常常只有 3 层），因此按 maxPerRow 折行：
    // 每一层内部可以占多行，横向宽度恒定，纵向按需增长。
    val byLayer = remember(nodes) {
        nodes.groupBy { it.layer }.toSortedMap().mapValues { (_, v) -> v.sortedBy { it.kpId } }
    }
    // 画布可用宽度（px）决定每行最多放几个节点
    val availableW = with(androidx.compose.ui.platform.LocalDensity.current) { 320.dp.toPx() }
    val maxPerRow = ((availableW / (nodeW + gapX)).toInt()).coerceAtLeast(2)
    val layerCount = (byLayer.keys.maxOrNull() ?: 0) + 1

    // 每层的实际占用行数（一行 maxPerRow 个）
    val layerRows = byLayer.mapValues { (_, v) -> (v.size + maxPerRow - 1) / maxPerRow }
    val totalRows = layerRows.values.sum().coerceAtLeast(1)

    val contentW = maxPerRow * (nodeW + gapX)
    val contentH = totalRows * (nodeH + gapY)

    // 视口变换：缩放 + 平移
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(0.35f, 3.5f)
        offset += panChange
    }

    // 节点中心坐标（内容坐标系）：按层→行→列三层遍历，层内超宽自动折行
    val centers = remember(byLayer, maxPerRow) {
        buildMap {
            var rowCursor = 0 // 全局行游标（跨层累计）
            byLayer.forEach { (_, layerNodes) ->
                layerNodes.chunked(maxPerRow).forEachIndexed { _, chunk ->
                    val rowWidth = chunk.size * (nodeW + gapX) - gapX
                    val startX = (contentW - rowWidth) / 2f
                    chunk.forEachIndexed { i, n ->
                        put(
                            n.kpId,
                            Offset(
                                startX + i * (nodeW + gapX) + nodeW / 2f,
                                rowCursor * (nodeH + gapY) + nodeH / 2f
                            )
                        )
                    }
                    rowCursor++
                }
            }
        }
    }

    // 高度随内容行数增长，但不超过 maxHeightDp，避免单章过高把列表撑爆
    val canvasHeightDp = ((totalRows * (nodeH + gapY)) / with(androidx.compose.ui.platform.LocalDensity.current) { density }
        ).toInt().coerceIn(nodeHeight, maxHeightDp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(canvasHeightDp.dp)
            .transformable(transformState)
            .pointerInput(nodes, scale, offset) {
                detectTapGestures { tap ->
                    // 屏幕坐标 → 内容坐标
                    val cx = (tap.x - offset.x) / scale
                    val cy = (tap.y - offset.y) / scale
                    nodes.minByOrNull { n ->
                        val c = centers[n.kpId] ?: return@minByOrNull Float.MAX_VALUE
                        (c - Offset(cx, cy)).getDistance()
                    }?.let { nearest ->
                        val c = centers[nearest.kpId]
                        if (c != null && (c - Offset(cx, cy)).getDistance() <= nodeW) onNodeClick(nearest)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(canvasHeightDp.dp)) {
            withTransform({ translate(offset.x, offset.y); scale(scale, scale, Offset.Zero) }) {
                // 1) 连线
                edges.forEach { e ->
                    val from = centers[e.from] ?: return@forEach
                    val to = centers[e.to] ?: return@forEach
                    drawLine(
                        color = edgeColor,
                        start = Offset(from.x, from.y + nodeH / 2f),
                        end = Offset(to.x, to.y - nodeH / 2f),
                        strokeWidth = 1.2f
                    )
                }
                // 2) 节点
                nodes.forEach { n ->
                    val c = centers[n.kpId] ?: return@forEach
                    val color = when (n.state) {
                        NodeState.LIT -> litColor
                        NodeState.READY -> readyColor
                        NodeState.LOCKED -> lockedColor
                    }
                    val topLeft = Offset(c.x - nodeW / 2f, c.y - nodeH / 2f)
                    // 已点亮填充半透明，可点亮描边加粗
                    drawRoundRect(
                        color = if (n.state == NodeState.LIT) color.copy(alpha = 0.18f) else Color.Transparent,
                        topLeft = topLeft,
                        size = androidx.compose.ui.geometry.Size(nodeW, nodeH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
                    )
                    drawRoundRect(
                        color = color,
                        topLeft = topLeft,
                        size = androidx.compose.ui.geometry.Size(nodeW, nodeH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                        style = Stroke(width = if (n.state == NodeState.READY) 2.4f else 1.4f)
                    )
                    drawNodeText(measurer, n, c, nodeW, nodeH, labelColor, dimColor)
                }
            }
        }
    }
}

/** 节点内文字：标题单行省略 + 掌握度百分比。 */
private fun DrawScope.drawNodeText(
    measurer: TextMeasurer,
    node: PlacedNode,
    center: Offset,
    w: Float,
    h: Float,
    labelColor: Color,
    dimColor: Color
) {
    // 9sp 汉字约 9px 宽，留 8px 边距 → 可容纳约 (nodeW-8)/9 个字
    val maxChars = (((w - 8f) / 9.4f).toInt()).coerceAtLeast(3)
    val title = if (node.title.length > maxChars) node.title.take(maxChars - 1) + '…' else node.title
    val titleLayout = measurer.measure(
        text = title,
        style = TextStyle(fontSize = 9.sp, color = labelColor)
    )
    drawText(
        textLayoutResult = titleLayout,
        topLeft = Offset(center.x - titleLayout.size.width / 2f, center.y - 14f)
    )
    val pct = "${(node.mastery * 100).toInt()}%"
    val pctLayout = measurer.measure(
        text = pct,
        style = TextStyle(fontSize = 8.sp, color = dimColor)
    )
    drawText(
        textLayoutResult = pctLayout,
        topLeft = Offset(center.x - pctLayout.size.width / 2f, center.y + 2f)
    )
}
