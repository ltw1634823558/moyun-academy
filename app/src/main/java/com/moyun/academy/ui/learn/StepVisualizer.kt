package com.moyun.academy.ui.learn

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.FrameState
import com.moyun.academy.core.domain.VisualSpec
import kotlinx.coroutines.delay

/**
 * 分步可视化播放器。
 *
 * 交互：播放 / 暂停 / 上一步 / 下一步 + 进度点。
 * 为什么不自动循环播：学习时需要停在某一步看仔细，自动播会逼着人追。
 * 默认停在第一帧，由用户点「播放」或「下一步」推进。
 *
 * 减少动效时（reduceMotion=true）降级为「静态帧 + 手动翻页」，不自动推进。
 */
@Composable
fun StepVisualizer(
    spec: VisualSpec,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (!spec.usable) return

    var index by remember(spec.id) { mutableIntStateOf(0) }
    var playing by remember(spec.id) { mutableStateOf(false) }

    // 播放：每 900ms 前进一帧，到末帧自动停（不循环，避免看了一半被拽回开头）
    LaunchedEffect(playing, index, spec.id) {
        if (!playing || reduceMotion) return@LaunchedEffect
        if (index >= spec.frames.lastIndex) {
            playing = false
            return@LaunchedEffect
        }
        delay(900)
        index += 1
    }

    val frame = spec.frames[index.coerceIn(0, spec.frames.lastIndex)]

    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "🎬 ${spec.title}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${index + 1}/${spec.frames.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (spec.caption.isNotBlank() && index == 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    spec.caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(10.dp))

            // 画布：按 kind 分派图元
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                VisualCanvas(spec.kind, frame.state)
            }

            Spacer(Modifier.height(10.dp))

            // 帧说明：每帧都必须有一句话，否则用户不知道发生了什么
            Text(
                frame.caption.ifBlank { "第 ${index + 1} 步" },
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(Modifier.height(10.dp))

            // 控制条。用 FlowRow 而不是 Row：四个按钮按 M3 默认内边距约需 324dp，
            // 360dp 宽的手机扣掉页面与卡片内边距只剩约 300dp，Row 会把最右的「重来」挤成竖排或裁掉。
            // 这里同时把按钮内边距收窄一档，常规字号下一行放得下；字号放大时多出来的按钮自动换到下一行。
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedButton(
                    onClick = { index = (index - 1).coerceAtLeast(0) },
                    enabled = index > 0 && !playing,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) { Text("上一步") }
                Button(
                    onClick = { playing = !playing },
                    enabled = !reduceMotion && index < spec.frames.lastIndex,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        when {
                            reduceMotion -> "已关动效"
                            playing -> "暂停"
                            index >= spec.frames.lastIndex -> "已结束"
                            else -> "播放"
                        }
                    )
                }
                OutlinedButton(
                    onClick = { index = (index + 1).coerceAtMost(spec.frames.lastIndex) },
                    enabled = index < spec.frames.lastIndex,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) { Text("下一步") }
                TextButton(onClick = { index = 0; playing = false }) { Text("重来") }
            }

            // 进度点
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                spec.frames.indices.forEach { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 2.dp)
                            .size(if (i == index) 8.dp else 6.dp)
                            .background(
                                if (i == index) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(50)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun VisualCanvas(kind: String, state: FrameState) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val cell = MaterialTheme.colorScheme.surface
    val line = MaterialTheme.colorScheme.outline
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.tertiary

    val textMeasurer = rememberTextMeasurer()

    // 帧切换时给格子一点渐入，避免瞬间跳变（减少动效时无动画）
    val alpha by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(160),
        label = "frameAlpha"
    )

    Canvas(Modifier.fillMaxSize().padding(12.dp)) {
        when (kind) {
            "array" -> drawArray(state, primary, onPrimary, cell, muted, textMeasurer, alpha)
            "tree" -> drawTree(state, primary, line, cell, muted, textMeasurer, alpha)
            "graph" -> drawGraph(state, primary, line, cell, muted, accent, textMeasurer, alpha)
            "pointer" -> drawPointer(state, primary, onPrimary, cell, muted, line, textMeasurer, alpha)
            "flow" -> drawFlow(state, primary, onPrimary, cell, muted, line, textMeasurer, alpha)
            else -> Unit
        }
    }
}

// ---------------- 数组 / 排序 / 查找 ----------------

private fun DrawScope.drawArray(
    state: FrameState,
    primary: Color,
    onPrimary: Color,
    cell: Color,
    muted: Color,
    tm: androidx.compose.ui.text.TextMeasurer,
    alpha: Float
) {
    val data = state.numbers
    if (data.isEmpty()) return
    val n = data.size
    val gap = 6.dp.toPx()

    // 指针区高度：有指针才预留。之前指针没预留空间，标签被顶到画布外、
    // 三角形箭头又画在标签内部（真机表现：low 变成 "l▽w"）。现在先算好再定位。
    val pointerZone = if (state.pointers.isEmpty()) 0f else 26.dp.toPx()

    val usableW = size.width
    val usableH = (size.height - pointerZone).coerceAtLeast(1f)
    // 格子宽度按可用宽度均分，上限放宽到 64dp：9 个格子在不大的画布上也不会挤成一团。
    val cellW = ((usableW - gap * (n - 1)) / n).coerceAtMost(64.dp.toPx())
    val cellH = cellW.coerceAtMost(56.dp.toPx())
    val totalW = cellW * n + gap * (n - 1)
    val startX = (usableW - totalW) / 2f
    // 格子竖直居中于「扣掉指针区之后的剩余空间」
    val top = pointerZone + (usableH - cellH) / 2f

    val marks = state.marks.toSet()
    data.forEachIndexed { i, v ->
        val x = startX + i * (cellW + gap)
        val highlighted = i.toString() in marks || v.toString() in marks
        drawRoundRect(
            color = if (highlighted) primary else cell,
            topLeft = Offset(x, top),
            size = Size(cellW, cellH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
            alpha = alpha
        )
        if (!highlighted) {
            drawRoundRect(
                color = muted.copy(alpha = 0.4f),
                topLeft = Offset(x, top),
                size = Size(cellW, cellH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )
        }
        val layout = tm.measure(
            v.toString(),
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (highlighted) onPrimary else muted)
        )
        drawText(
            layout,
            topLeft = Offset(x + (cellW - layout.size.width) / 2f, top + (cellH - layout.size.height) / 2f)
        )
    }

    // 指针（如 left/right）：在格子上方画箭头与标签
    // 指针：标签占上半，箭头紧贴格子上沿，中间留 3dp 空隙。
    // 之前标签底边压在箭头尖上，文字被三角形穿透，读成 "l▽w"。
    state.pointers.forEach { (name, pos) ->
        val idx = pos.toIntOrNull() ?: return@forEach
        if (idx !in 0 until n) return@forEach
        val cx = startX + idx * (cellW + gap) + cellW / 2f
        val layout = tm.measure(name, style = TextStyle(fontSize = 10.sp, color = muted))

        // 箭头：尖端在格子上沿上方 2dp，底部 8dp 高
        val arrowTipY = top - 3.dp.toPx()
        val arrowBaseY = arrowTipY - 7.dp.toPx()
        val path = Path().apply {
            moveTo(cx, arrowTipY)
            lineTo(cx - 4.dp.toPx(), arrowBaseY)
            lineTo(cx + 4.dp.toPx(), arrowBaseY)
            close()
        }
        drawPath(path, color = muted)

        // 标签：整个落在箭头之上，底边与箭头底留 2dp
        val labelBottom = arrowBaseY - 2.dp.toPx()
        drawText(
            layout,
            topLeft = Offset(cx - layout.size.width / 2f, labelBottom - layout.size.height)
        )
    }
}

// ---------------- 树（按层序排列，完全二叉树布局）----------------

private fun DrawScope.drawTree(
    state: FrameState,
    primary: Color,
    line: Color,
    cell: Color,
    muted: Color,
    tm: androidx.compose.ui.text.TextMeasurer,
    alpha: Float
) {
    val nodes = state.labels
    if (nodes.isEmpty()) return
    val marks = state.marks.toSet()
    val r = 16.dp.toPx()

    // 完全二叉树：节点 i 的子节点是 2i+1 / 2i+2，按层号算 y、层内序号算 x
    fun levelOf(i: Int): Int = Integer.numberOfTrailingZeros(Integer.highestOneBit(i + 1))
    val positions = nodes.indices.map { i ->
        val lv = levelOf(i)
        val firstInLevel = (1 shl lv) - 1
        val posInLevel = i - firstInLevel
        val countInLevel = 1 shl lv
        val usableW = size.width - r * 2
        val x = r + usableW * (posInLevel + 0.5f) / countInLevel
        val usableH = size.height - r * 2
        val maxLevel = levelOf(nodes.lastIndex).coerceAtLeast(1)
        val y = r + usableH * lv / maxLevel
        Offset(x, y)
    }

    // 先画连线，避免盖住节点
    nodes.indices.forEach { i ->
        val left = 2 * i + 1
        val right = 2 * i + 2
        listOf(left, right).forEach { c ->
            if (c in nodes.indices) {
                drawLine(line, positions[i], positions[c], strokeWidth = 1.5.dp.toPx())
            }
        }
    }

    nodes.forEachIndexed { i, label ->
        val highlighted = label in marks || i.toString() in marks
        drawCircle(
            color = if (highlighted) primary else cell,
            radius = r,
            center = positions[i],
            alpha = alpha
        )
        drawCircle(
            color = if (highlighted) primary else line,
            radius = r,
            center = positions[i],
            style = Stroke(width = 1.5.dp.toPx())
        )
        val layout = tm.measure(
            label,
            style = TextStyle(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) Color.White else muted
            )
        )
        drawText(
            layout,
            topLeft = Offset(
                positions[i].x - layout.size.width / 2f,
                positions[i].y - layout.size.height / 2f
            )
        )
    }
}

// ---------------- 图（环形布局，边用 labels 顺序推算）----------------

private fun DrawScope.drawGraph(
    state: FrameState,
    primary: Color,
    line: Color,
    cell: Color,
    muted: Color,
    accent: Color,
    tm: androidx.compose.ui.text.TextMeasurer,
    alpha: Float
) {
    val nodes = state.labels
    if (nodes.isEmpty()) return
    val marks = state.marks.toSet()
    val r = 15.dp.toPx()
    val cx = size.width / 2f
    val cy = size.height / 2f
    val radius = (minOf(size.width, size.height) / 2f - r - 4.dp.toPx())

    val positions = nodes.indices.map { i ->
        val angle = (2 * Math.PI * i / nodes.size) - Math.PI / 2
        Offset(
            cx + (radius * Math.cos(angle)).toFloat(),
            cy + (radius * Math.sin(angle)).toFloat()
        )
    }

    // 相邻节点连成环（内容作者不写边时给一个可看的默认结构）
    for (i in nodes.indices) {
        val next = (i + 1) % nodes.size
        if (nodes.size > 2) {
            drawLine(line.copy(alpha = 0.5f), positions[i], positions[next], strokeWidth = 1.dp.toPx())
        }
    }

    nodes.forEachIndexed { i, label ->
        val visited = label in marks || i.toString() in marks
        drawCircle(
            color = if (visited) accent else cell,
            radius = r,
            center = positions[i],
            alpha = alpha
        )
        drawCircle(
            color = if (visited) accent else line,
            radius = r,
            center = positions[i],
            style = Stroke(width = 1.5.dp.toPx())
        )
        val layout = tm.measure(
            label,
            style = TextStyle(fontSize = 10.sp, color = if (visited) Color.White else muted)
        )
        drawText(
            layout,
            topLeft = Offset(
                positions[i].x - layout.size.width / 2f,
                positions[i].y - layout.size.height / 2f
            )
        )
    }
}

// ---------------- 指针（链表 / 双指针，格子 + 箭头）----------------

private fun DrawScope.drawPointer(
    state: FrameState,
    primary: Color,
    onPrimary: Color,
    cell: Color,
    muted: Color,
    line: Color,
    tm: androidx.compose.ui.text.TextMeasurer,
    alpha: Float
) {
    val data = state.numbers
    if (data.isEmpty()) {
        // 只有节点名时退化成横向标签条（链表节点常以名字表示）
        if (state.labels.isEmpty()) return
        drawPointerLabels(state, primary, onPrimary, cell, muted, tm, alpha)
        return
    }
    val n = data.size
    val gap = 22.dp.toPx()
    // 与数组图元同规则：有指针就留出上方空间，否则标签会顶到画布外
    val pointerZone = if (state.pointers.isEmpty()) 0f else 26.dp.toPx()
    val usableW = size.width
    val usableH = (size.height - pointerZone).coerceAtLeast(1f)
    val cellW = ((usableW - gap * (n - 1)) / n).coerceAtMost(64.dp.toPx())
    val cellH = cellW.coerceAtMost(56.dp.toPx())
    val totalW = cellW * n + gap * (n - 1)
    val startX = (usableW - totalW) / 2f
    val top = pointerZone + (usableH - cellH) / 2f

    val marks = state.marks.toSet()

    data.forEachIndexed { i, v ->
        val x = startX + i * (cellW + gap)
        val highlighted = i.toString() in marks || v.toString() in marks
        drawRoundRect(
            color = if (highlighted) primary else cell,
            topLeft = Offset(x, top),
            size = Size(cellW, cellH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
            alpha = alpha
        )
        drawRoundRect(
            color = if (highlighted) primary else line,
            topLeft = Offset(x, top),
            size = Size(cellW, cellH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
            style = Stroke(width = 1.dp.toPx())
        )
        val layout = tm.measure(
            v.toString(),
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) onPrimary else muted
            )
        )
        drawText(
            layout,
            topLeft = Offset(x + (cellW - layout.size.width) / 2f, top + (cellH - layout.size.height) / 2f)
        )
        // 节点之间的箭头（表示 next）
        if (i < n - 1) {
            val ax = x + cellW + 3.dp.toPx()
            val ay = top + cellH / 2f
            drawLine(muted.copy(alpha = 0.6f), Offset(ax, ay), Offset(ax + gap - 6.dp.toPx(), ay), 1.5.dp.toPx())
            val arrow = Path().apply {
                moveTo(ax + gap - 6.dp.toPx(), ay)
                lineTo(ax + gap - 11.dp.toPx(), ay - 3.dp.toPx())
                lineTo(ax + gap - 11.dp.toPx(), ay + 3.dp.toPx())
                close()
            }
            drawPath(arrow, muted.copy(alpha = 0.6f))
        }
    }

    // 指针：标签在上、箭头在下，两者不重叠（与数组图元同一套坐标规则）
    state.pointers.forEach { (name, pos) ->
        val idx = pos.toIntOrNull() ?: return@forEach
        if (idx !in 0 until n) return@forEach
        val cx = startX + idx * (cellW + gap) + cellW / 2f
        val layout = tm.measure(name, style = TextStyle(fontSize = 10.sp, color = muted))

        val arrowTipY = top - 3.dp.toPx()
        val arrowBaseY = arrowTipY - 7.dp.toPx()
        val path = Path().apply {
            moveTo(cx, arrowTipY)
            lineTo(cx - 4.dp.toPx(), arrowBaseY)
            lineTo(cx + 4.dp.toPx(), arrowBaseY)
            close()
        }
        drawPath(path, color = muted)

        val labelBottom = arrowBaseY - 2.dp.toPx()
        drawText(
            layout,
            topLeft = Offset(cx - layout.size.width / 2f, labelBottom - layout.size.height)
        )
    }
}

private fun DrawScope.drawPointerLabels(
    state: FrameState,
    primary: Color,
    onPrimary: Color,
    cell: Color,
    muted: Color,
    tm: androidx.compose.ui.text.TextMeasurer,
    alpha: Float
) {
    val labels = state.labels
    val n = labels.size
    val w = (size.width / n.coerceAtLeast(1)).coerceAtMost(70.dp.toPx())
    val h = 38.dp.toPx()
    val totalW = w * n
    val startX = (size.width - totalW) / 2f
    val top = (size.height - h) / 2f
    val marks = state.marks.toSet()
    labels.forEachIndexed { i, label ->
        val x = startX + i * w
        val highlighted = label in marks || i.toString() in marks
        drawRoundRect(
            color = if (highlighted) primary else cell,
            topLeft = Offset(x, top),
            size = Size(w * 0.9f, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
            alpha = alpha
        )
        // 标签条宽度有限：先按可用宽度测，放不下就缩字号（最低 8sp），行数仍超高再截断加 …
        // 之前不截断不缩放，长标签（如 "hash 10字段x20B"）会横穿格子边界与相邻标签重叠。
        val boxW = (w * 0.9f - 10.dp.toPx()).coerceAtLeast(1f)
        var fontSize = 11
        fun measured(text: String) = tm.measure(
            text,
            style = TextStyle(fontSize = fontSize.sp, color = if (highlighted) onPrimary else muted),
            constraints = androidx.compose.ui.unit.Constraints(maxWidth = boxW.toInt().coerceAtLeast(1))
        )
        var layout = measured(label)
        while (layout.size.width > boxW && fontSize > 8) {
            fontSize -= 1
            layout = measured(label)
        }
        // 行数超高 → 截断。截断长度必须**每轮严格变短**：
        // 旧实现按「原长度 × 目标高度 ÷ 当前高度」估算，截完行数没变（高度不变）时下一轮会算出
        // 同一个长度，while 永远成立——这是绘制阶段的主线程死循环，一触发就是 ANR。
        val maxH = h - 6.dp.toPx()
        if (layout.size.height > maxH && label.length > 2) {
            var cutLen = (label.length * maxH / layout.size.height).toInt().coerceIn(2, label.length - 1)
            fun cutText() = label.take(cutLen).trimEnd().plus("…")
            layout = measured(cutText())
            while (layout.size.height > maxH && cutLen > 2) {
                cutLen -= 1
                layout = measured(cutText())
            }
        }
        drawText(
            layout,
            topLeft = Offset(x + (w * 0.9f - layout.size.width) / 2f, top + (h - layout.size.height) / 2f)
        )
    }
}

// ---------------- 流程（时序步骤：握手 / 调度 / 淘汰）----------------

/**
 * 流程图元：把步骤竖排成节点，当前步高亮，并用连线串起来。
 *
 * 为什么不用横向：手机竖屏宽度有限，握手报文那种长句子横排会挤成一列字。
 * 竖排每步一行，读起来像「按顺序发生的几件事」，这正是时序过程的语义。
 */
private fun DrawScope.drawFlow(
    state: FrameState,
    primary: Color,
    onPrimary: Color,
    cell: Color,
    muted: Color,
    line: Color,
    tm: androidx.compose.ui.text.TextMeasurer,
    alpha: Float
) {
    val steps = state.labels
    if (steps.isEmpty()) return
    val marks = state.marks.toSet()

    val n = steps.size
    val padX = 4.dp.toPx()
    val gapY = 8.dp.toPx()
    // 每行高度按可用高度均分，但要保证文字有地方放
    val rowH = ((size.height - gapY * (n - 1)) / n).coerceAtMost(46.dp.toPx())
    val totalH = rowH * n + gapY * (n - 1)
    val startY = (size.height - totalH) / 2f

    steps.forEachIndexed { i, text ->
        val active = i.toString() in marks
        val y = startY + i * (rowH + gapY)

        // 节点底
        drawRoundRect(
            color = if (active) primary else cell,
            topLeft = Offset(padX, y),
            size = Size(size.width - padX * 2, rowH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
            alpha = alpha
        )
        drawRoundRect(
            color = if (active) primary else line,
            topLeft = Offset(padX, y),
            size = Size(size.width - padX * 2, rowH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
            style = Stroke(width = 1.dp.toPx())
        )

        // 步骤序号圆点
        val badgeR = 9.dp.toPx()
        val bcx = padX + badgeR + 4.dp.toPx()
        val bcy = y + rowH / 2f
        drawCircle(
            color = if (active) onPrimary else muted.copy(alpha = 0.3f),
            radius = badgeR, center = Offset(bcx, bcy)
        )
        val numLayout = tm.measure(
            "${i + 1}",
            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (active) primary else muted)
        )
        drawText(numLayout, topLeft = Offset(bcx - numLayout.size.width / 2f, bcy - numLayout.size.height / 2f))

        // 步骤文字（超长按可用宽度截断，避免溢出到画布外）
        val textLeft = bcx + badgeR + 6.dp.toPx()
        val availW = (size.width - padX - textLeft - 6.dp.toPx()).coerceAtLeast(1f)
        var shown = text
        var layout = tm.measure(
            shown,
            style = TextStyle(fontSize = 11.sp, color = if (active) onPrimary else muted),
            constraints = androidx.compose.ui.unit.Constraints(maxWidth = availW.toInt().coerceAtLeast(1))
        )
        while (layout.size.height > rowH && shown.length > 6) {
            shown = shown.dropLast(2).trimEnd() + "…"
            layout = tm.measure(
                shown,
                style = TextStyle(fontSize = 11.sp, color = if (active) onPrimary else muted),
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = availW.toInt().coerceAtLeast(1))
            )
        }
        drawText(layout, topLeft = Offset(textLeft, bcy - layout.size.height / 2f))

        // 步骤之间的向下箭头
        if (i < n - 1) {
            val ax = size.width / 2f
            val ay0 = y + rowH + 1.dp.toPx()
            val ay1 = y + rowH + gapY - 1.dp.toPx()
            drawLine(line.copy(alpha = 0.5f), Offset(ax, ay0), Offset(ax, ay1), 1.dp.toPx())
        }
    }
}
