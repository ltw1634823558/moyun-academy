package com.moyun.academy.ui.catalog

import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.Pressable
import com.moyun.academy.ui.components.SearchCapsule
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular

import com.moyun.academy.ui.components.BackButton

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.moyun.academy.core.domain.CatalogChapter
import com.moyun.academy.core.domain.CatalogDomain
import com.moyun.academy.core.domain.CatalogKp
import com.moyun.academy.core.model.Domain
import com.moyun.academy.ui.components.EmptyHint
import com.moyun.academy.ui.components.MetricTile

/**
 * 目录（第 4 个底部 Tab）。
 *
 * 三级下钻：大目录（八领域）→ 小目录（章）→ 知识点。
 * 每一级都可「练这一类」，知识点可单独测验；顶部搜索跨层级直达知识点。
 */
@Composable
fun CatalogScreen(
    onPracticeKpIds: (List<String>, String) -> Unit,
    onLearnKp: (String, String) -> Unit,
    vm: CatalogViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()

    // 系统返回键按「看到的最里面一层」往回退：先退搜索，再退职业路径，再逐级返回；
    // 以前只有左上角的小箭头能返回，按系统返回键直接离开整个目录页。
    BackHandler(
        enabled = ui.query.isNotBlank() || ui.pathChapters.isNotEmpty() || ui.level != CatalogLevel.Domains
    ) {
        when {
            ui.query.isNotBlank() -> vm.setQuery("")
            ui.pathChapters.isNotEmpty() -> vm.closePath()
            else -> vm.back()
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)
    ) {
        // 头部：层级面包屑
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ui.level != CatalogLevel.Domains) {
                    BackButton(onClick = { vm.back() })
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    when (val lv = ui.level) {
                        CatalogLevel.Domains -> "知识目录"
                        is CatalogLevel.Chapters -> "${lv.domain.label}"
                        is CatalogLevel.KpList -> ui.currentChapter?.let { it.label } ?: lv.chapter
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "大目录 → 小目录 → 知识点，任意一级都能直接开练",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
        }

        // 搜索
        // 搜索：胶囊入口，跨目录
        item {
            SearchCapsule(
                query = ui.query,
                onQueryChange = { vm.setQuery(it) },
                placeholder = "搜索知识点（跨目录）"
            )
            Spacer(Modifier.height(12.dp))
        }

        // 搜索结果优先
        if (ui.query.isNotBlank()) {
            val hits = ui.searchHits
            if (hits.isEmpty()) {
                item { EmptyHint("没有匹配「${ui.query}」的知识点") }
            } else {
                item {
                    Text(
                        "找到 ${hits.size} 个知识点",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                }
                items(hits, key = { it.second.kpId }) { (domain, kp) ->
                    KpRow(
                        domain = domain,
                        kp = kp,
                        // 点整行 = 学这一节（先看讲解，再进测验）
                        onLearn = { onLearnKp(kp.kpId, kp.title) },
                        // 右侧「测验」= 直接开考，跳过讲解
                        onQuiz = { onPracticeKpIds(listOf(kp.kpId), kp.title) }
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        } else {
            when (val level = ui.level) {
                CatalogLevel.Domains -> domainLevel(ui, vm, onPracticeKpIds)
                is CatalogLevel.Chapters -> chapterLevel(ui, level.domain, vm, onPracticeKpIds)
                is CatalogLevel.KpList -> kpLevel(ui, vm, onLearnKp, onPracticeKpIds)
            }
        }
    }
}

/** 第一层：八领域。 */
private fun androidx.compose.foundation.lazy.LazyListScope.domainLevel(
    ui: CatalogUiState,
    vm: CatalogViewModel,
    onPracticeKpIds: (List<String>, String) -> Unit
) {
    if (ui.tree.isEmpty()) {
        // 内容包是启动时自动导入的，设置页里没有导入入口：以前这句提示会把人指到一个不存在的操作
        item { EmptyHint(if (ui.loading) "加载中…" else "内容还没准备好，稍后再来看看") }
        return
    }
    // 全局概览
    item {
        val total = ui.tree.sumOf { it.total }
        val lit = ui.tree.sumOf { it.lit }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("${ui.tree.size}", "大目录", Modifier.weight(1f))
            MetricTile("${ui.tree.sumOf { it.chapters.size }}", "小目录", Modifier.weight(1f))
            MetricTile("$lit/$total", "已点亮", Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
    }
    // 职业路径（按职业方向学习）。
    // 选中某条路径后这里必须收起来：章节列表接在下面渲染，若卡片仍占着
    // 屏幕上半屏，用户点完看到的是同一批卡片——"点了没反应"，其实结果在屏幕外。
    if (ui.paths.isNotEmpty() && ui.pathChapters.isEmpty()) {
        item {
            Text("职业路径", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "按职业方向组织的学习路线",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }
        items(ui.paths, key = { it.first.id }) { (path, chapterCount) ->
            CareerPathCard(path, chapterCount) { vm.openPath(path.id) }
            Spacer(Modifier.height(8.dp))
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
    // 职业路径选中后：显示该路径的章节列表，隐藏领域列表
    if (ui.pathChapters.isNotEmpty()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "职业路径：" + ui.currentPathLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vm.closePath() }) { Text("关闭") }
            }
            Spacer(Modifier.height(8.dp))
            val pid = ui.paths.firstOrNull { it.first.label == ui.currentPathLabel }?.first?.id
            Button(
                onClick = { if (pid != null) onPracticeKpIds(vm.kpIdsOfPath(pid), ui.currentPathLabel) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("练整条路径") }
            Spacer(Modifier.height(12.dp))
        }
        items(ui.pathChapters, key = { "path-" + it.chapter }) { ch ->
            ChapterCard(ch) { vm.openChapter(ch.chapter) }
            Spacer(Modifier.height(8.dp))
        }
    } else {
    items(ui.tree, key = { it.domain.code }) { d ->
        DomainCard(d) { vm.openDomain(d.domain) }
        Spacer(Modifier.height(8.dp))
    }
    }
}

/** 第二层：某领域下的章。 */
private fun androidx.compose.foundation.lazy.LazyListScope.chapterLevel(
    ui: CatalogUiState,
    domain: Domain,
    vm: CatalogViewModel,
    onPracticeKpIds: (List<String>, String) -> Unit
) {
    val d = ui.currentDomain
    if (d == null) {
        item { EmptyHint("该领域暂无内容") }
        return
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("${d.chapters.size}", "小目录", Modifier.weight(1f))
            MetricTile("${d.total}", "知识点", Modifier.weight(1f))
            MetricTile("${d.lit}", "已点亮", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onPracticeKpIds(d.chapters.flatMap { ch -> ch.kps.map { it.kpId } }, "${d.domain.label} · 全部") },
            modifier = Modifier.fillMaxWidth()
        ) { Text("练整个领域（${d.total} 个知识点）") }
        Spacer(Modifier.height(16.dp))
    }
    items(d.chapters, key = { it.chapter }) { ch ->
        ChapterCard(ch) { vm.openChapter(ch.chapter) }
        Spacer(Modifier.height(8.dp))
    }
}

/** 第三层：某章下的知识点。 */
private fun androidx.compose.foundation.lazy.LazyListScope.kpLevel(
    ui: CatalogUiState,
    vm: CatalogViewModel,
    onLearnKp: (String, String) -> Unit,
    onPracticeKpIds: (List<String>, String) -> Unit
) {
    val ch = ui.currentChapter
    if (ch == null) {
        item { EmptyHint("该章暂无知识点") }
        return
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("${ch.total}", "知识点", Modifier.weight(1f))
            MetricTile("${ch.lit}", "已点亮", Modifier.weight(1f))
            MetricTile("${(ch.avgMastery * 100).toInt()}%", "平均掌握", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onPracticeKpIds(ch.kps.map { it.kpId }, ch.chapter) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("练这一章：${ch.label}（${ch.total} 个知识点）") }
        Spacer(Modifier.height(16.dp))
    }
    items(ch.kps, key = { it.kpId }) { kp ->
        KpRow(
            domain = ch.domain,
            kp = kp,
            onLearn = { onLearnKp(kp.kpId, kp.title) },
            onQuiz = { onPracticeKpIds(listOf(kp.kpId), kp.title) }
        )
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun CareerPathCard(
    path: com.moyun.academy.core.data.CareerPath,
    chapterCount: Int,
    onClick: () -> Unit
) {
    val s = LocalMoyunSurfaces.current
    Pressable(onClick = onClick) {
        GlassSurface(tier = GlassTier.card) {
            Column(Modifier.padding(MSpace.lg.dp)) {
                Text(
                    path.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    path.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "涵盖 $chapterCount 个小目录",
                    style = MaterialTheme.typography.labelSmall,
                    color = s.textTertiary
                )
            }
        }
    }
}

@Composable
private fun DomainCard(d: CatalogDomain, onClick: () -> Unit) {
    val s = LocalMoyunSurfaces.current
    Pressable(onClick = onClick) {
        GlassSurface(tier = GlassTier.card) {
            Column(Modifier.padding(MSpace.lg.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        d.domain.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${(d.ratio * 100).toInt()}%",
                        style = MaterialTheme.typography.labelLarge.tabular,
                        color = if (d.ratio >= 0.8f) MaterialTheme.colorScheme.primary else s.textTertiary
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { d.ratio },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "${d.chapters.size} 个小目录 · ${d.total} 个知识点 · ${d.cardCount} 道题 · 已点亮 ${d.lit}",
                    style = MaterialTheme.typography.labelSmall,
                    color = s.textTertiary
                )
            }
        }
    }
}

@Composable
private fun ChapterCard(ch: CatalogChapter, onClick: () -> Unit) {
    val s = LocalMoyunSurfaces.current
    Pressable(onClick = onClick) {
        GlassSurface(tier = GlassTier.card) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MSpace.lg.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        ch.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "${ch.total} 个知识点 · ${ch.cardCount} 道题 · 已点亮 ${ch.lit}",
                        style = MaterialTheme.typography.labelSmall,
                        color = s.textTertiary
                    )
                }
                Text(
                    "${(ch.ratio * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge.tabular,
                    color = if (ch.ratio >= 0.8f) MaterialTheme.colorScheme.primary else s.textTertiary
                )
            }
        }
    }
}

@Composable
private fun KpRow(
    domain: Domain,
    kp: CatalogKp,
    onLearn: () -> Unit,
    onQuiz: () -> Unit
) {
    val s = LocalMoyunSurfaces.current
    Pressable(onClick = onLearn) {
        GlassSurface(tier = GlassTier.card) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MSpace.lg.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(kp.kpId, style = MaterialTheme.typography.labelSmall, color = s.textTertiary)
                        if (kp.lit) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "已点亮",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        kp.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "${domain.label} · 掌握 ${(kp.mastery * 100).toInt()}% · L${kp.level} · ${kp.cardCount} 道题",
                        style = MaterialTheme.typography.labelSmall,
                        color = s.textTertiary
                    )
                }
                Pressable(onClick = onQuiz) {
                    Text(
                        "测验",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}