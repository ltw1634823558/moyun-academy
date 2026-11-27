package com.moyun.academy.ui.codex

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.ui.components.DomainTag
import com.moyun.academy.ui.theme.*

/** 图鉴 / 技能树（20.4 / P1-13 / P17 图谱）：按领域列出 KP 的掌握度、等级、前置与来源。 */
@Composable
fun CodexScreen(onStartExam: () -> Unit = {}, vm: CodexViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // P17：列表 / DAG 图谱双视图（默认列表，保留原有信息密度）
    var showGraph by rememberSaveable { mutableStateOf(false) }

    // P19-E：改用 LazyColumn。此前是 Column + verticalScroll，会把全部条目一次性
    // 组合进组合树——实测 626 个 KP 需要 60+ 次全屏滑动才能到底，且每次重组都要
    // 遍历整棵树。LazyColumn 只组合视口内的条目，随内容继续扩量也不会恶化。
    //
    // 结构上把「领域标题 + 条目」扁平化成单一 item 序列：LazyColumn 不允许把
    // 内层 forEach 直接嵌在外层 item 里（那样内层仍会被一次性组合）。
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---- 头部：标题、说明、视图切换 ----
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("图鉴 · 知识点谱", style = MaterialTheme.typography.titleLarge)
                Text(
                    "已点亮 = 掌握度 ≥ 0.8；锁定 = 前置知识点尚未掌握。来源均可溯源。" +
                        if (ui.examReadyCount > 0) " 当前有 ${ui.examReadyCount} 个知识点可做升级检定。" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // P30：图鉴收集完成度（设计 11 节「收集全领域卡牌，展示完成度」）
                ui.collection?.let { CollectionPanel(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !showGraph, onClick = { showGraph = false }, label = { Text("列表") })
                    FilterChip(selected = showGraph, onClick = { showGraph = true }, label = { Text("技能树图谱") })
                }
            }
        }

        if (showGraph) {
            // P46：图谱从「一个 item 装下全部章节」改成「一章一个 item」。
            // 内容是 1006 KP / 83 章，原先单 item 会把 1000+ 个节点 chip 一次性组合进组合树
            // （与 P19-E 列表版的同款问题），首帧和每次重组都要遍历整棵树；拆开后按视口懒组合。
            item(key = "graph-legend") { KnowledgeGraphLegend() }
            if (ui.graph.isEmpty()) {
                item(key = "graph-empty") {
                    Text(
                        "图谱加载中或暂无数据。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                // key 用章号：滚动复用时不串行，横向滚动位置也能按章还原
                items(items = ui.graph, key = { "graph-${it.chapter}" }) { ch ->
                    // 点节点 → 卡牌详情（20.4「点击节点→已挂题目列表」，此前只有列表视图有入口）
                    ChapterGraphSection(ch, onNodeClick = { vm.openCardDetail(it) })
                }
            }
            return@LazyColumn
        }

        // ---- 领域分组：每个领域先出一个标题 item，再出若干条目 item ----
        ui.byDomain.forEach { (domain, items) ->
            item(key = "domain-$domain") {
                Text("$domain · ${items.size} KP", style = MaterialTheme.typography.titleMedium)
            }
            // key 用 kpId：既是稳定唯一键，也让 Compose 在刷新时复用已有条目
            items(items = items, key = { it.kp.kpId }) { item ->
                KpCard(
                    item,
                    onExam = { vm.startKpExam(item.kp.kpId, onStartExam) },
                    onDetail = { vm.openCardDetail(item.kp.kpId) }
                )
            }
        }
    }

    // P32 / 设计 19「CardDetailScreen」+ 20.4「点击节点→已挂题目列表」。
    ui.detail?.let { detail -> CardDetailSheet(detail, onClose = { vm.closeCardDetail() }) }
}

/** 卡牌详情面板：能力描述 / 当前等级与掌握度 / 来源 / 已挂题目（只列已发布卡）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardDetailSheet(detail: CardDetailUi, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose) {
        // P46：整个面板可滚动。
        // 原先是一铺到底的 Column 且没有滚动：实测 3 张已挂题目时内容高约 1400px、面板布局高度只有 965px，
        // 超出部分直接画到屏幕外——「已挂题目」只露出标题，卡片和「关闭」按钮既看不到也点不到。
        //
        // 这里不用「页脚固定 + weight」：ModalBottomSheet 的内容槽按无界高度测量，
        // weight 拿不到确定空间，页脚会被顶到内容末尾（同样是屏幕外，实测过一次）。
        // 单个可滚 Column 是稳的：布局高度被面板约束住，内容在里面滚。
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(detail.title, style = MaterialTheme.typography.titleLarge)
            Text(detail.kpId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(detail.statement, style = MaterialTheme.typography.bodyMedium)
            Text(
                "掌握度 ${(detail.mastery * 100).toInt()}% · 等级 ${detail.level}/${detail.targetLevel}",
                style = MaterialTheme.typography.labelMedium
            )
            Text("来源：${detail.sourceRef}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Text("已挂题目（${detail.cards.size} 张·仅已发布）", style = MaterialTheme.typography.titleMedium)
            if (detail.cards.isEmpty()) {
                Text("该知识点暂无已发布题目。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                // 外层已经是滚动容器，列表不再自己套一层 verticalScroll（嵌套竖向滚动会互相抢手势）
                detail.cards.forEach { c ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(
                            "${c.typeLabel} · 难度 ${c.difficulty} · ${c.levelLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(c.question, style = MaterialTheme.typography.bodySmall)
                        Text("来源：${c.sourceRef}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text("关闭") }
        }
    }
}

/** P30 图鉴收集完成度面板：全局三指标 + 八领域点亮进度（收集欲 + 知识面广度映射）。 */
@Composable
private fun CollectionPanel(c: CollectionUi) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("收集完成度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CollectionStat("知识点点亮", "${c.litKps}/${c.totalKps}", c.kpRatio)
                CollectionStat("卡牌收录", "${c.collectedCards}/${c.totalCards}", c.cardRatio)
                CollectionStat("名士收集", "${c.ownedScholars}/${c.totalScholars}", null)
            }
            // 分领域点亮进度：两列四行，映射知识面广度
            c.domainRows.chunked(2).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { (d, lit, total) ->
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${d.code} ${d.label}  $lit/$total",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LinearProgressIndicator(
                                progress = { if (total <= 0) 0f else lit.toFloat() / total },
                                modifier = Modifier.fillMaxWidth().height(4.dp),
                            )
                        }
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CollectionStat(label: String, value: String, ratio: Float?) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        // 视觉是「数值在上、标签在下」，按视觉序朗读会变成「5/1006 知识点点亮」这种倒装；
        // 整块合成一句，读屏与视觉同义（与结算页 StatCard 同一口径）。
        modifier = Modifier.clearAndSetSemantics { contentDescription = "$label $value" }
    ) {
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ratio != null) {
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier.width(84.dp).height(4.dp),
            )
        }
    }
}

/** 单个知识点卡片（从原来的内层 forEach 抽出，供 LazyColumn 的 items 复用）。 */
@Composable
private fun KpCard(item: KpUi, onExam: () -> Unit, onDetail: () -> Unit) {
    val kp = item.kp
    val lit = kp.mastery >= 0.8f
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (lit) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DomainTag(kp.domain)
                Spacer(Modifier.width(8.dp))
                Text(kp.kpId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(
                    when {
                        lit -> "已点亮"
                        item.unlocked -> "学习中"
                        else -> "锁定"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (lit) JadeGreen else if (item.unlocked) Gold else MaterialTheme.colorScheme.error
                )
            }
            Text(kp.title, style = MaterialTheme.typography.titleMedium)
            Text(kp.statement, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("掌握度 ${(kp.mastery * 100).toInt()}% · 等级 ${kp.currentLevel}/${kp.targetLevel}", style = MaterialTheme.typography.labelMedium)
            // P32 / 设计 20.4：点击节点→卡牌详情（含已挂题目列表）
            TextButton(onClick = onDetail, modifier = Modifier.height(28.dp)) {
                Text("查看已挂题目 ›", style = MaterialTheme.typography.labelMedium)
            }
            // P25：升级检定入口。只在「已学出样子」（掌握度 ≥50%）或已可检定时出现，
            // 否则 626 张卡每张都挂一行「连对 0/3」会把页面变成噪音。
            val r = item.readiness
            if (r != null && (r.canExam || kp.mastery >= 0.5f)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (r.canExam) "检定 L${r.level}→L${r.targetLevel}：可开始"
                        else "检定 L${r.level}→L${r.targetLevel}：${r.hint()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (r.canExam) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (r.canExam) {
                        TextButton(onClick = onExam) { Text("升级检定") }
                    }
                }
            }
            if (item.prereqTitles.isNotEmpty()) {
                Text("前置：${item.prereqTitles.joinToString("、")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("来源：${kp.sourceRef}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { kp.mastery }, Modifier.fillMaxWidth().padding(top = 4.dp))
        }
    }
}