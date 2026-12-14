package com.moyun.academy.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.moyun.academy.core.model.Domain
import com.moyun.academy.ui.components.EmptyView
import com.moyun.academy.ui.components.FadeSlideIn
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.PillButton
import com.moyun.academy.ui.components.Pressable
import com.moyun.academy.ui.components.SectionHeader
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular
import java.time.LocalTime

/**
 * 主页（枢纽页骨架，参照 dsh-Go page-design.md）：
 *
 * 问候 + 今日主角（到期数 / 开始复习）→ 概览卡（今日/正确率/已点亮）→ 2×2 功能卡 → 八领域进度。
 * 一屏只有一个主色实心元素（开始复习），其余靠文字层级与留白。
 */
@Composable
fun HomeScreen(
    onStartStudy: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenWrongBook: () -> Unit,
    onOpenDecks: () -> Unit,
    onOpenCodex: () -> Unit,
    onOpenDomain: (Domain) -> Unit = {},
    vm: HomeViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()
    androidx.lifecycle.compose.LifecycleResumeEffect(vm) {
        vm.load()
        onPauseOrDispose { }
    }
    val s = LocalMoyunSurfaces.current
    val hour = LocalTime.now().hour
    val greeting = when (hour) {
        in 5..11 -> "早上好"
        in 12..17 -> "下午好"
        else -> "晚上好"
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = MSpace.gutter.dp,
            end = MSpace.gutter.dp,
            top = MSpace.sm.dp,
            bottom = MSpace.xxl.dp
        ),
        verticalArrangement = Arrangement.spacedBy(MSpace.md.dp)
    ) {
        // ── 问候 + 今日主角 ──
        item {
            Column(Modifier.padding(top = MSpace.sm.dp, bottom = MSpace.xs.dp)) {
                Text(
                    "$greeting，今天继续",
                    style = MaterialTheme.typography.bodyMedium,
                    color = s.textTertiary
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        if (ui.dueCount > 0) "${ui.dueCount}" else "0",
                        style = MaterialTheme.typography.displaySmall.tabular,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (ui.dueCount > 0) "张卡片待复习" else "今天没有到期的卡片",
                        style = MaterialTheme.typography.bodyMedium,
                        color = s.textTertiary,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "答对答错决定下次出现的时间",
                    style = MaterialTheme.typography.bodySmall,
                    color = s.textTertiary
                )
                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = if (ui.dueCount > 0) "开始复习" else "继续学习",
                    onClick = onStartStudy,
                    leadingIcon = Icons.Rounded.PlayArrow
                )
            }
        }

        // ── 概览卡 ──
        item {
            GlassSurface(tier = GlassTier.card) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = MSpace.lg.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(MSpace.xl.dp)
                ) {
                    OverviewStat("${ui.todayAnswered}", "今日已答", Modifier.weight(1f))
                    OverviewStat(
                        if (ui.todayAnswered == 0) "—" else "${(ui.todayCorrect * 100 / ui.todayAnswered)}%",
                        "今日正确率",
                        Modifier.weight(1f)
                    )
                    OverviewStat("${ui.masteredKp}/${ui.totalKp}", "已点亮", Modifier.weight(1f))
                }
                Spacer(Modifier.height(1.dp))
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(s.hairline))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = MSpace.lg.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "题库 ${ui.totalCards} 张 · 八个领域",
                        style = MaterialTheme.typography.labelSmall,
                        color = s.textTertiary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "继续就对了",
                        style = MaterialTheme.typography.labelSmall,
                        color = s.textTertiary
                    )
                }
            }
        }

        // ── 功能卡 2×2 ──
        item {
            Spacer(Modifier.height(MSpace.sm.dp))
            SectionHeader("去做点什么")
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(MSpace.md.dp)) {
                FeatureCard(
                    "专项练习", "弱项、题型、宿敌", Icons.Rounded.AutoAwesome,
                    Modifier.weight(1f), onOpenPractice
                )
                FeatureCard(
                    "错题本", "错过的再练一遍", Icons.Rounded.Bookmarks,
                    Modifier.weight(1f), onOpenWrongBook
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(MSpace.md.dp)) {
                FeatureCard(
                    "我的卡组", "自己攒的学习计划", Icons.Rounded.School,
                    Modifier.weight(1f), onOpenDecks
                )
                FeatureCard(
                    "图鉴", "收集与技能树", Icons.Rounded.Dashboard,
                    Modifier.weight(1f), onOpenCodex
                )
            }
        }

        // ── 八领域 ──
        item {
            Spacer(Modifier.height(MSpace.sm.dp))
            SectionHeader("八领域进度", trailing = "点一下直接开练")
        }
        if (ui.domains.isEmpty()) {
            item {
                EmptyView(
                    if (ui.loading) "正在加载内容…" else "还没有内容",
                    message = if (ui.loading) null else "设置页可以重新导入内容包"
                )
            }
        } else {
            items(ui.domains) { p ->
                DomainRow(p, onOpenDomain)
            }
        }
    }
}

@Composable
private fun OverviewStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            value,
            style = MaterialTheme.typography.titleLarge.tabular,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = LocalMoyunSurfaces.current.textTertiary
        )
    }
}

@Composable
private fun FeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Pressable(onClick = onClick, modifier = modifier) {
        GlassSurface(tier = GlassTier.card, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(MSpace.lg.dp)) {
                Box(
                    Modifier.size(36.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalMoyunSurfaces.current.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DomainRow(p: DomainProgress, onOpen: (Domain) -> Unit) {
    val s = LocalMoyunSurfaces.current
    Pressable(onClick = { onOpen(p.domain) }) {
        GlassSurface(tier = GlassTier.card, modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MSpace.lg.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            p.domain.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "已点亮 ${p.mastered}/${p.total}",
                            style = MaterialTheme.typography.labelSmall,
                            color = s.textTertiary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { p.ratio },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    "${(p.ratio * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge.tabular,
                    color = if (p.ratio >= 0.8f) MaterialTheme.colorScheme.primary else s.textTertiary
                )
            }
        }
    }
}
