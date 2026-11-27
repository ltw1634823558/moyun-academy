package com.moyun.academy.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.ui.components.DomainTag
import com.moyun.academy.ui.components.MoyunButton
import com.moyun.academy.ui.components.SectionHeader
import com.moyun.academy.ui.components.BtnKind
import com.moyun.academy.ui.theme.*

/**
 * 主页（20.1，P1 接真实数据）：今日待复习 + 开始战斗 + 领域掌握度进度 + 每日任务 + 功能入口。
 * UI v2（docs/墨韵算力录-UI规格.md）：墨色英雄卡 + 描金 CTA + 区块标题签名短轴。
 */
@Composable
fun HomeScreen(
    onStartBattle: () -> Unit,
    onOpenTeam: () -> Unit,
    onOpenGacha: () -> Unit,
    onOpenCodex: () -> Unit,
    onOpenPractice: () -> Unit = {},
    onOpenWrongBook: () -> Unit = {},
    onOpenDomainQuest: () -> Unit = {},
    onOpenDecks: () -> Unit = {},
    vm: HomeViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // 回到主页时刷新：打完一场后待复习数、任务进度、掌握度都会变
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(Spacing.Lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.Lg)
    ) {
        // ---- 书院门头：印章 + 标题 ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(Brush.verticalGradient(listOf(Gold, Cinnabar)), MoyunShapes.Sm),
                contentAlignment = Alignment.Center
            ) {
                Text("墨", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
            Spacer(Modifier.width(Spacing.Md))
            Column {
                Text("墨韵算力录", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                Text(
                    "学科拟人 · 答题即出招 · 已结交 ${ui.ownedCount} 位名士",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---- 门头徽标区（20.1）：连续天数 + 境界（横向可滚动，窄屏不挤爆标题区） ----
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)
        ) {
            // P16：连续复习天数徽标（设计方案 20.1 主页门头承诺），数据由 P15 HabitEngine 派生
            com.moyun.academy.ui.components.StreakChip(
                currentStreak = ui.currentStreak,
                longestStreak = ui.longestStreak
            )
            // P12：学者境界徽章（真实学习成果派生），装配失败时不显示
            if (ui.realm != null) {
                com.moyun.academy.ui.components.RealmChip(realm = ui.realm!!)
            }
        }

        // ---- P21：书院状态条（20.1 的「等级 / 体力 / 金币」三项）----
        // 数据来自 player_state；此前该表只写不读，门头上也就一直没有这三项。
        ui.academy?.let { com.moyun.academy.ui.components.AcademyChip(snapshot = it) }

        // ---- 今日待复习：黛青英雄卡 + 描金角饰 + 描金 CTA ----
        com.moyun.academy.ui.components.GoldCornerFrame(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(Elevation.Hero, MoyunShapes.Lg)
                .clip(MoyunShapes.Lg)
                .background(Brush.verticalGradient(InkGradient))
                .border(Strokes.Hair, Gold.copy(alpha = 0.45f), MoyunShapes.Lg),
            onDark = true
        ) {
            // 顶部描金细线（签名装饰）
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Brush.horizontalGradient(GoldGradient))
            )
            Column(
                Modifier.padding(Spacing.Xl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("今日待复习", color = TextOnDarkDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(Spacing.Xs))
                Text(
                    "${ui.dueCount} 张",
                    color = GoldLight,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(Spacing.Md))
                // P32 / 设计 20.1：无到期卡时给出「专项挑战」出口 + 后继知识点推荐，
                // 避免用户盯着「0 张」却不知道下一步能做什么。
                if (ui.dueCount == 0 && ui.nextRecommendations.isNotEmpty()) {
                    Text(
                        "后置可学：" + ui.nextRecommendations.joinToString("、"),
                        color = TextOnDarkDim, style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Spacing.Xs))
                }
                MoyunButton(
                    text = if (ui.dueCount == 0) "专项挑战" else "开始战斗",
                    onClick = if (ui.dueCount == 0) onOpenPractice else onStartBattle,
                    kind = BtnKind.GOLD,
                    modifier = Modifier.fillMaxWidth(),
                    leading = {
                        Icon(MoyunIcons.Flame, contentDescription = null, tint = InkBlack)
                    }
                )
            }
        }

        SectionHeader("领域进度", trailing = "掌握度 ≥ 0.8 点亮")
        // 两列网格：领域数随内容包增长（D3/D6/D2…），单行会挤压，故按行分块每行 2 张
        ui.domainProgress.chunked(2).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Sm + 2.dp)) {
                rowItems.forEach { p ->
                    DomainProgressCard(p, Modifier.weight(1f))
                }
                // 奇数个领域时补一个等宽占位，避免最后一张被拉宽
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        SectionHeader("每日任务", trailing = "绑定真实复习")
        ui.quests.forEach { q ->
            QuestCard(q, onClaim = { vm.claimQuest(q.id) })
        }
        if (ui.quests.isEmpty()) {
            Text("今日任务生成中…", style = MaterialTheme.typography.labelMedium, color = TextTertiary)
        }
        if (ui.questTip.isNotEmpty()) {
            Text(ui.questTip, style = MaterialTheme.typography.labelMedium, color = SuccessGreen)
        }

        // P30：周/月挑战（设计 11 节「每周主题 · 定向补齐薄弱领域」）。周在前月在后，进度只认真实答题。
        if (ui.challenges.isNotEmpty()) {
            SectionHeader("挑战", trailing = "周主题补弱 · 月度博闻")
            ui.challenges.forEach { c ->
                QuestCard(c, onClaim = { vm.claimChallenge(c.id) })
            }
        }

        SectionHeader("书院事务")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Sm + 2.dp)) {
            EntryButton("编队", MoyunIcons.Team, onOpenTeam, Modifier.weight(1f))
            EntryButton("结交", MoyunIcons.Gacha, onOpenGacha, Modifier.weight(1f))
            EntryButton("图鉴", MoyunIcons.Codex, onOpenCodex, Modifier.weight(1f))
        }
        // P6：冲刺向入口——专项练习是自测，错题本是定向复习；P22 补「我的卡组」（攒下来的定向集合）
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Sm + 2.dp)) {
            EntryButton("专项练习", MoyunIcons.Practice, onOpenPractice, Modifier.weight(1f))
            EntryButton("错题本", MoyunIcons.WrongBook, onOpenWrongBook, Modifier.weight(1f))
            EntryButton("我的卡组", MoyunIcons.Deck, onOpenDecks, Modifier.weight(1f))
        }
        // P8：领域闯关——逐章推进 + 守关 BOSS，通关计入真实复习（独占一行，突出新玩法）
        EntryButton("领域闯关 · 逐章守关", MoyunIcons.Quest, onOpenDomainQuest, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Spacing.Sm))
        Text(
            "已点亮 KP ${ui.masteredKps}/${ui.totalKps}　·　所有卡池首次启动即全部开放",
            style = MaterialTheme.typography.labelMedium,
            color = TextTertiary,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun DomainProgressCard(p: DomainProgress, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(MoyunShapes.Md)
            .background(PaperCard)
            .border(Strokes.Hair, LineSoft, MoyunShapes.Md)
            .padding(Spacing.Md)
    ) {
        DomainTag(p.domain)
        Spacer(Modifier.height(Spacing.Sm))
        Text("${p.domain.label}", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(Spacing.Xxs))
        Text(
            "${p.mastered}/${p.total} KP 已点亮",
            style = MaterialTheme.typography.labelMedium,
            color = TextTertiary
        )
        Spacer(Modifier.height(Spacing.Sm))
        LinearProgressIndicator(
            progress = { if (p.total == 0) 0f else p.mastered.toFloat() / p.total },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = domainColor(p.domain),
            trackColor = SurfaceSunken
        )
    }
}

@Composable
private fun QuestCard(q: QuestUi, onClaim: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MoyunShapes.Md)
            .background(PaperCard)
            .border(Strokes.Hair, LineSoft, MoyunShapes.Md)
            .padding(Spacing.Lg)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(q.title, style = MaterialTheme.typography.bodyLarge)
                if (q.desc.isNotEmpty()) {
                    Spacer(Modifier.height(Spacing.Xxs))
                    Text(q.desc, style = MaterialTheme.typography.labelMedium, color = TextTertiary)
                }
                Spacer(Modifier.height(Spacing.Xxs))
                Text(
                    "进度 ${q.progress}/${q.target} · 奖励 ${q.rewardToken} 花诏令" +
                        // P41：随发道具一并展示（此前玩家看不出达标后还有什么道具）
                        (if (q.itemReward.isNotEmpty()) " · ${q.itemReward}" else "") +
                        if (q.claimed) " · 已领取" else if (q.claimable) " · 可领取" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (q.claimed) SuccessGreen
                    else if (q.claimable) Cinnabar else TextTertiary
                )
            }
            // 达标后显式领取（P3）：给用户「完成→领奖」的闭环反馈
            if (q.claimable) {
                Spacer(Modifier.width(Spacing.Sm))
                MoyunButton(
                    text = "领取 +${q.rewardToken}",
                    onClick = onClaim,
                    kind = BtnKind.GOLD
                )
            }
        }
        Spacer(Modifier.height(Spacing.Sm))
        LinearProgressIndicator(
            progress = { (q.progress.toFloat() / q.target).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = if (q.claimed) JadeGreen else Gold,
            trackColor = SurfaceSunken
        )
    }
}

@Composable
private fun EntryButton(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // 56dp 高 ≥ 48dp 触控下限；描边卡式入口，按下有 ripple
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        shape = MoyunShapes.Md,
        border = androidx.compose.foundation.BorderStroke(Strokes.Hair, MistGray),
        contentPadding = PaddingValues(horizontal = Spacing.Sm)
    ) {
        Icon(icon, contentDescription = null, tint = InkSoft, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Spacing.Xs))
        Text(label, style = MaterialTheme.typography.labelLarge, color = InkBlack)
    }
}
