package com.moyun.academy.ui.gacha

import com.moyun.academy.core.domain.GachaRules
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.data.StaticContent
import com.moyun.academy.core.domain.LeafEconomy
import com.moyun.academy.core.model.DrawItem
import com.moyun.academy.core.model.GachaPool
import com.moyun.academy.core.model.Rarity
import com.moyun.academy.ui.components.BtnKind
import com.moyun.academy.ui.components.GoldBurstReveal
import com.moyun.academy.ui.components.MoyunButton
import com.moyun.academy.ui.components.RarityBadge
import com.moyun.academy.ui.components.ScholarPortrait
import com.moyun.academy.ui.theme.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 结交页（20.2A + 11A.3）：全部卡池（常驻 + 8 领域 + 新手 + 二级领域专精池）首启即可抽，无任何锁；
 * 概率公示 + 保底进度 + 单抽/十连 + 重复转碎片提示。
 */
@Composable
fun GachaScreen(vm: GachaViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // P32 / 设计 20.2A：常驻「概率与规则」入口；规则文本由 BalanceConfig 现算（见 GachaRules）。
    var showRules by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val pool = ui.pools.firstOrNull { it.id == ui.selectedPoolId }

    // 回到本页时重读货币/签到状态：离开去打一场会 +1 叶、当天也会变成「已签到」，
    // 只靠 init 里的 refresh 会让返回后仍显示进页时的旧余额（与 P22 卡组列表同型）。
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    // v2.2：星河结缘背景（图缺失回退黛青渐变）
    com.moyun.academy.ui.components.SceneBackdrop("bg_gacha_star", Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("结交 · 卡池", color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text("${ui.pools.size} 个卡池全部开放 · 已结交 ${ui.ownedCount} 位名士", color = GoldLight, style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = { vm.refresh() }) {
                Icon(MoyunIcons.Refresh, contentDescription = "刷新", tint = Color.White)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("花诏令 ${ui.token} · 单抽", color = GoldLight, fontWeight = FontWeight.Bold)
            Text("金叶子 ${ui.leaf} · 十连", color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Bold)
        }

        // P24：签到是金叶子的稳定产出点。做成卡片而不是一个小按钮——
        // 「为什么不能签」比「能不能签」更重要，把条件直接写脸上，用户不会以为是 bug。
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f))
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("每日签到 · 需当天复习过", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Text(
                        ui.checkinBlocker ?: "今日可领金叶子 +${ui.checkinReward}",
                        color = if (ui.canCheckin) JadeLight else Color.White.copy(alpha = 0.55f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                MoyunButton(
                    text = if (ui.checkedInToday) "已签到" else "签到",
                    onClick = { vm.checkIn() },
                    kind = BtnKind.GOLD,
                    enabled = ui.canCheckin,
                    modifier = Modifier.width(104.dp)
                )
            }
        }

        // 卡池选择条：全部可点，无锁
        Text("选择卡池", color = Color.White, style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ui.pools, key = { it.id }) { p ->
                PoolChip(p, selected = p.id == ui.selectedPoolId, onClick = { vm.selectPool(p.id) })
            }
        }

        // 当前卡池 Banner（P38：AI 横幅优先，缺资源回退纯色渐变——换图不改逻辑）
        if (pool != null) {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .background(Brush.horizontalGradient(listOf(Cinnabar, Gold))),
                    contentAlignment = Alignment.Center
                ) {
                    val ctx = LocalContext.current
                    val bannerRes = remember(pool.id) {
                        ctx.resources.getIdentifier(poolBannerKey(pool), "drawable", ctx.packageName)
                    }
                    if (bannerRes != 0) {
                        Image(
                            painterResource(bannerRes),
                            contentDescription = null, // 装饰图，池名/说明文本已可读
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                        // 半透明压暗保证白字可读（Banner 右侧留白较亮）
                        Box(
                            Modifier
                                .matchParentSize()
                                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent)))
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(pool.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                pool.specialty != null -> "${pool.specialty} 专精池 · 按知识点二级领域细分，直接可抽无锁"
                                pool.isNewbie -> "新手池 · 前 10 抽必 SSR / 前 20 抽必 UR"
                                pool.domain != null -> "${pool.domain.label}领域池 · 直接可抽，无锁"
                                else -> "常驻池 · 直接可抽，无锁"
                            },
                            color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.labelMedium
                        )
                        Text("池内 ${pool.members.size} 位名士", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // 概率与保底公示
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.1f))) {
            Column(Modifier.padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("概率公示", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showRules = true }) { Text("概率与规则 ›", color = GoldLight) }
                }
                Spacer(Modifier.height(6.dp))
                Text(ui.rules.rateLine, color = GoldLight, style = MaterialTheme.typography.bodyMedium)
                Text(ui.rules.guaranteeLine, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                Text(
                    "距 SSR 保底还差 ${(ui.rules.ssrPity - ui.pitySinceSsr).coerceAtLeast(0)} 抽",
                    color = CinnabarLight, style = MaterialTheme.typography.labelMedium
                )
                if (pool?.isNewbie == true) {
                    Text(
                        "新手保底：${ui.pityNewbiePulls}/20 抽 · SSR ${if (ui.pityNewbieSsr) "已出" else "未出"} · UR ${if (ui.pityNewbieUr) "已出" else "未出"}",
                        color = JadeLight, style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        ui.lastResult?.let { result ->
            // v2.2 金光揭示：新结果出现时光效脉冲一轮（~900ms），「减少动效」下为静态光晕
            var burstTick by remember { mutableStateOf(0) }
            var burstPlaying by remember { mutableStateOf(false) }
            LaunchedEffect(result, burstTick) {
                if (result.items.isNotEmpty()) {
                    burstPlaying = true
                    delay(1000)
                    burstPlaying = false
                }
            }
            Box(Modifier.fillMaxWidth()) {
                GoldBurstReveal(
                    playing = burstPlaying,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(240.dp)
                )
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f))) {
                    Column(Modifier.padding(12.dp)) {
                        // 抽卡结果出现在按钮之外的区域，焦点仍停在按钮上；不加 liveRegion 的话
                        // 读屏用户点完单抽/十连听不到任何结果（P45 真机走查确认）。
                        // 播报只给一句结论（几位、最高稀有度、新获得数），明细靠后续聚焦逐张读，
                        // 避免十连时一口气念 10 张卡。
                        val drawSummary = remember(result) {
                            val best = result.items.maxByOrNull { it.rarity.rank }?.rarity
                            buildString {
                                append("本次结交 ").append(result.items.size).append(" 位")
                                if (best != null) append("，最高 ").append(RarityBadgeText(best))
                                val newCount = result.items.count { it.isNew }
                                if (newCount > 0) append("，新获得 ").append(newCount).append(" 位")
                                append("。向右滑动逐张查看")
                            }
                        }
                        Text(
                            "本次结交",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = drawSummary
                            }
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(result.items) { index, item -> DrawResultCard(item, index) }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(ui.message.isNotEmpty()) {
            Snackbar(
                action = { TextButton(onClick = { vm.dismissMessage() }) { Text("知道了", color = GoldLight) } }
            ) { Text(ui.message) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MoyunButton(
                text = "单抽 · ${StaticContent.TOKEN_PER_DRAW} 花诏令",
                onClick = { vm.draw(1) },
                kind = BtnKind.GOLD,
                enabled = !ui.drawing && ui.token >= StaticContent.TOKEN_PER_DRAW,
                modifier = Modifier.weight(1f)
            )
            MoyunButton(
                text = "十连 · ${LeafEconomy.LEAF_PER_TEN_PULL} 金叶子",
                onClick = { vm.draw(10) },
                kind = BtnKind.DANGER,
                enabled = !ui.drawing && ui.leaf >= LeafEconomy.LEAF_PER_TEN_PULL,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            "金叶子来源：计入复习的战斗结算（胜利或答对 ≥3 题）+1 · 每日签到 +1 · 知识点掌握度首次达 80% +1；单抽用花诏令（每日任务产出）。",
            color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium
        )
    }
    }

    // P32 / 设计 20.2A「常驻概率与规则入口，展示 11A.5 全部规则」。
    // 文本来自当前 BalanceConfig（可能已被设置页重载），与 GachaEngine 实际抽取同源。
    if (showRules) {
        AlertDialog(
            onDismissRequest = { showRules = false },
            title = { Text("概率与规则") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        ui.rules.fullText(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showRules = false }) { Text("知道了") } }
        )
    }
}

@Composable
private fun PoolChip(pool: GachaPool, selected: Boolean, onClick: () -> Unit) {
    val border = if (selected) Gold else Color.White.copy(alpha = 0.25f)
    Card(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .border(2.dp, border, RoundedCornerShape(10.dp))
            .semantics { contentDescription = "卡池 ${pool.name}" },
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) Gold.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.06f)
        )
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                when {
                    pool.specialty != null -> "专精"
                    pool.isNewbie -> "新手"
                    pool.domain != null -> pool.domain.code
                    else -> "常驻"
                },
                color = if (selected) GoldLight else Color.White,
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge
            )
            Text(
                pool.specialty ?: pool.name.take(6),
                color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun DrawResultCard(item: DrawItem, index: Int = 0) {
    val rarityColor = when (item.rarity) {
        Rarity.UR -> Gold
        Rarity.SSR -> Color(0xFF9B59B6)
        Rarity.SR -> Color(0xFF4A90D9)
        Rarity.R -> MistGray
    }
    val s = StaticContent.scholarMap[item.scholarId]
    val reduceMotion = LocalReduceMotion.current
    // 稀有度揭示（P3 体验打磨）：逐张缩放淡入；「减少动效」下直接呈现
    val scale = remember { Animatable(if (reduceMotion) 1f else 0.6f) }
    val alpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(item, reduceMotion) {
        if (!reduceMotion) {
            delay(index.coerceAtMost(9) * 70L)
            coroutineScope {
                launch { scale.animateTo(1f, tween(durationMillis = 240, easing = FastOutSlowInEasing)) }
                launch { alpha.animateTo(1f, tween(durationMillis = 180)) }
            }
        }
    }
    Column(
        Modifier
            .width(88.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value; this.alpha = alpha.value }
            .semantics {
                contentDescription = buildString {
                    append(RarityBadgeText(item.rarity))
                    append("名士 ").append(s?.name ?: item.scholarId)
                    append(if (item.isNew) "，新获得" else "，重复获得转 ${item.fragmentGain} 碎片")
                }
            }
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(2.dp, rarityColor, RoundedCornerShape(10.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ScholarPortrait(s?.title ?: item.scholarId, item.rarity, s?.paletteSeed ?: 0, Modifier.size(64.dp), artKey = s?.artKey ?: "")
        Spacer(Modifier.height(4.dp))
        RarityBadge(item.rarity)
        Spacer(Modifier.height(4.dp))
        Text(s?.name ?: item.scholarId, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Text(
            if (item.isNew) "NEW" else "+${item.fragmentGain} 碎片",
            color = if (item.isNew) GoldLight else Color.White.copy(alpha = 0.7f),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

/** TalkBack 用：把稀有度读成中文，避免直接读 "UR"。 */
private fun RarityBadgeText(rarity: Rarity): String = when (rarity) {
    Rarity.UR -> "UR 极稀有"
    Rarity.SSR -> "SSR 超稀有"
    Rarity.SR -> "SR 稀有"
    Rarity.R -> "R 普通"
}

/**
 * P38：卡池 → Banner 资源名（drawable-nodpi，缺资源回退纯色渐变）。
 * 常驻/领域/新手池按池类型直接映射；专精池取二级编号的领域前缀（D3.2 → banner_d3）。
 */
internal fun poolBannerKey(pool: GachaPool): String = when {
    pool.isNewbie -> "banner_newbie"
    pool.specialty != null -> "banner_" + pool.specialty!!.substringBefore('.').lowercase()
    pool.domain != null -> "banner_" + pool.domain.code.lowercase()
    else -> "banner_standard"
}
