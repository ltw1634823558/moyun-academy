package com.moyun.academy.ui.quest

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.model.Domain
import com.moyun.academy.ui.components.*
import com.moyun.academy.ui.theme.*

/**
 * 领域闯关（P8）：领域切换 + 章节关卡列表 + 星级/锁定态 + 守关 BOSS。
 * 复用 SceneBackdrop（战斗山水底）/GoldCornerFrame/SealStamp/DomainTag，
 * 与既有国风视觉语言一致。闯关是真实复习（计 SRS），页面明确告知。
 */
@Composable
fun DomainQuestScreen(
    onStart: () -> Unit,
    onBack: () -> Unit,
    vm: DomainQuestViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // 领域切换：由 ViewModel 提供的「有章节的领域」驱动（P19-E）。
    // 此前硬编码 listOf(D3, D6)：D2 的关卡本来就能正常生成，但 UI 上没有切过去的入口。
    val domains = ui.availableDomains.ifEmpty { listOf(ui.domain) }

    SceneBackdrop("bg_battle_daiin", Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶部标题 + 返回
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(MoyunIcons.Back, contentDescription = "返回", tint = GoldLight)
                }
                Column(Modifier.weight(1f)) {
                    Text("领域闯关", color = GoldLight, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "逐章推进 · 答题即出招 · 通关计入复习排期",
                        color = TextOnDarkDim, style = MaterialTheme.typography.labelMedium
                    )
                }
                SealStamp("闯")
            }

            // 领域切换（P42：八领域按钮一行放不下，普通 Row 溢出屏幕外不可点，改 LazyRow 横向滚动）
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(domains) { d ->
                    val selected = ui.domain == d
                    Button(
                        onClick = { vm.setDomain(d) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) Gold else DaiInkSoft,
                            contentColor = if (selected) InkBlack else TextOnDarkDim
                        ),
                        shape = MoyunShapes.Sm
                    ) {
                        Text("${d.code} ${d.label}", fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }

            // 进度概览
            DaiPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "已通关 ${ui.totalCleared} 关 · 累计 ${ui.totalStars} 星",
                        color = GoldLight, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                    )
                    Text(
                        "同领域逐章解锁；已通关关卡可重刷更高星级。小章节按实际题量出战。",
                        color = TextOnDarkDim, style = MaterialTheme.typography.labelSmall
                    )
                    // P21：体力口径写清楚——闯关扣体力，复习不扣，避免「这游戏要体力才能学习」的误解
                    Text(
                        "体力 ${ui.stamina}/${ui.staminaMax} · 每关消耗 ${ui.staminaCost} · " +
                            "今日复习、专项练习、错题本不消耗体力",
                        color = JadeLight, style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            if (ui.loading) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Gold)
                }
            } else {
                ui.levels.forEach { item ->
                    QuestLevelCard(
                        item = item,
                        onStart = { vm.startLevel(item.level.id) { onStart() } }
                    )
                }
            }
        }

        // P21：体力不足的出路只有两条——等恢复，或用金币补。两条都写清楚，不让用户卡在死路上。
        ui.shortfall?.let { s ->
            AlertDialog(
                onDismissRequest = { vm.dismissShortfall() },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("体力不足") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "闯关是额外挑战，每关消耗 ${s.cost} 点体力；当前 ${s.stamina}/${s.staminaMax}。",
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "下一点体力约 ${s.nextPointMinutes} 分钟后恢复。今日复习、专项练习、错题本都不消耗体力，随时可做。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "金币 ${s.gold} · 补 1 点需 ${s.goldCost}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (ui.message.isNotEmpty()) {
                            Text(ui.message, color = Cinnabar, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { vm.refillStamina() }, enabled = s.canRefill) {
                        Text("花 ${s.goldCost} 金币补 1 点")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { vm.dismissShortfall() }) { Text("先去复习") }
                }
            )
        }
    }
}

@Composable
private fun QuestLevelCard(item: QuestLevelUi, onStart: () -> Unit) {
    val lvl = item.level
    GoldCornerFrame(
        modifier = Modifier
            .fillMaxWidth()
            .background(DaiInkSoft.copy(alpha = 0.92f), MoyunShapes.Md)
            .border(Strokes.Hair, if (item.unlocked) Gold.copy(alpha = 0.5f) else DaiInkLine, MoyunShapes.Md),
        onDark = true,
        cornerLen = 12.dp
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 守关印记（P9）：BOSS 立绘缩略图；未解锁压暗成剪影，章节号作角标
            Box(Modifier.size(52.dp)) {
                BossThumbnail(
                    artKey = lvl.artKey,
                    fallback = lvl.bossName,
                    modifier = Modifier.fillMaxSize(),
                    dimmed = !item.unlocked
                )
                Text(
                    lvl.chapter.toString(),
                    color = Color.White,
                    fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .background(
                            if (item.unlocked) Cinnabar.copy(alpha = 0.9f) else DaiInk.copy(alpha = 0.9f),
                            MoyunShapes.Xs
                        )
                        .padding(horizontal = 4.dp)
                )
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    lvl.title,
                    color = if (item.unlocked) Color.White else TextOnDarkDim,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                )
                Text(
                    "守关：${lvl.bossName} · ${lvl.cardCount} 题 · 难度 ${lvl.difficulty}",
                    color = TextOnDarkDim, style = MaterialTheme.typography.labelSmall
                )
                // 星级（★★★）：字符本身会被读成「黑星 黑星 白星」，换成一句自然语言，
                // 并清掉字符语义——否则「这一关拿了几星」这个唯一的量化信息读不出来。
                Text(
                    if (item.stars > 0) "★".repeat(item.stars) + "☆".repeat(3 - item.stars) else "☆☆☆",
                    color = if (item.stars > 0) GoldLight else TextOnDarkDim,
                    fontSize = 16.sp, letterSpacing = 2.sp,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = if (item.stars > 0) {
                            "已获 ${item.stars} 星，满分 3 星"
                        } else {
                            "尚未通关"
                        }
                    }
                )
            }

            if (item.unlocked) {
                MoyunButton(
                    text = if (item.stars > 0) "重刷" else "挑战",
                    onClick = onStart,
                    kind = if (item.stars > 0) BtnKind.SECONDARY else BtnKind.GOLD
                )
            } else {
                SealStamp("未解锁", gold = false)
            }
        }
    }
}
