package com.moyun.academy.ui.team

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.domain.BiographyResult
import com.moyun.academy.core.domain.GrowthConfig
import com.moyun.academy.core.model.Position
import com.moyun.academy.core.model.Scholar
import com.moyun.academy.core.model.ScholarGrowth
import com.moyun.academy.core.usecase.GrowScholarUseCase
import com.moyun.academy.ui.components.*
import com.moyun.academy.ui.theme.*

/**
 * 名士与编队页（20.2B，P1 接真实数据）：
 *  名士列表（稀有度/领域、拥有状态、等级星级好感）+ 六人前后排编队 + 名士详情四轨养成入口。
 */
@Composable
fun TeamScreen(
    onStartExam: () -> Unit = {},
    vm: ScholarViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val selected = ui.items.firstOrNull { it.scholar.id == ui.selectedId }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("名士 · 编队", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                    Text("六人上阵（前 3 / 后 3）· 点击名士查看四轨养成", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // 编队站位：前排 / 后排
            val front = ui.team.filter { it.position == Position.FRONT }
            val back = ui.team.filter { it.position == Position.BACK }
            TeamRow("前排（${front.size}/3）", front.map { it.scholarId }, ui.items)
            TeamRow("后排（${back.size}/3）", back.map { it.scholarId }, ui.items)

            Text("名士录（${ui.items.size} 位 · 已拥有 ${ui.items.count { it.growth.owned }}）", style = MaterialTheme.typography.titleMedium)
            ui.items.forEach { item ->
                ScholarRow(
                    item = item,
                    slot = ui.team.firstOrNull { it.scholarId == item.scholar.id }?.position,
                    onFront = { vm.toggleTeamSlot(item.scholar.id, Position.FRONT) },
                    onBack = { vm.toggleTeamSlot(item.scholar.id, Position.BACK) },
                    onClick = { vm.select(item.scholar.id) }
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        ui.message?.let { msg ->
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                action = { TextButton(onClick = { vm.dismissMessage() }) { Text("知道了") } }
            ) { Text(msg) }
        }

        if (selected != null) {
            ScholarDetailSheet(
                item = selected,
                biography = ui.biography,
                growthInfo = ui.growthInfo,
                starExamHint = ui.starExamHint,
                starExamReady = ui.starExamReady,
                bag = ui.bag,
                vm = vm,
                onStartExam = onStartExam,
                onClose = { vm.closeDetail() }
            )
        }
    }
}

@Composable
private fun TeamRow(label: String, ids: List<String>, items: List<ScholarListItem>) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { i ->
                val id = ids.getOrNull(i)
                val s = id?.let { x -> items.firstOrNull { it.scholar.id == x }?.scholar }
                Card(
                    Modifier.weight(1f).height(84.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(Modifier.fillMaxSize().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (s != null) {
                            ScholarAvatar(s.title, s.rarity, s.paletteSeed, Modifier.size(34.dp), artKey = s.artKey)
                            Spacer(Modifier.height(2.dp))
                            Text(s.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        } else {
                            Text("空位", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScholarRow(
    item: ScholarListItem,
    slot: Position?,
    onFront: () -> Unit,
    onBack: () -> Unit,
    onClick: () -> Unit
) {
    val s = item.scholar
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (slot != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ScholarAvatar(s.title, s.rarity, s.paletteSeed, artKey = s.artKey)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(6.dp))
                    RarityBadge(s.rarity)
                    if (!item.growth.owned) {
                        Spacer(Modifier.width(6.dp))
                        Text("未拥有", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                Text(
                    "${item.domainLabel} · Lv.${item.growth.level} · ${item.growth.starLevel}星 · 好感${item.growth.affinity}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onFront, enabled = item.growth.owned) {
                Icon(
                    if (slot == Position.FRONT) MoyunIcons.CheckCircle else MoyunIcons.RadioOff,
                    contentDescription = "前排", tint = if (slot == Position.FRONT) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onBack, enabled = item.growth.owned) {
                Icon(
                    if (slot == Position.BACK) MoyunIcons.CheckCircle else MoyunIcons.RadioOff,
                    contentDescription = "后排", tint = if (slot == Position.BACK) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onClick) { Text("详情") }
        }
    }
}

/** 名士详情 + 四轨养成（ModalBottomSheet）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScholarDetailSheet(
    item: ScholarListItem,
    biography: BiographyResult?,
    growthInfo: GrowScholarUseCase.GrowthInfo?,
    starExamHint: String?,
    starExamReady: Boolean,
    bag: Map<String, Int>,
    vm: ScholarViewModel,
    onStartExam: () -> Unit,
    onClose: () -> Unit
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val s: Scholar = item.scholar
    val g: ScholarGrowth = item.growth
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScholarPortrait(s.title, s.rarity, s.paletteSeed, Modifier.size(72.dp), artKey = s.artKey)
                Spacer(Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(8.dp))
                        RarityBadge(s.rarity)
                    }
                    Text("${s.title} · ${s.skillName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(s.biography, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Divider()
            Text("四轨养成", style = MaterialTheme.typography.titleMedium)
            Text(
                if (growthInfo != null) {
                    "等级 Lv.${g.level}/${growthInfo.levelCap}" +
                        (if (growthInfo.isLevelCapped) "（已满级，可升阶）" else "（经验 ${g.exp}/${growthInfo.expToNext}）") +
                        " · ${g.rank} 阶 · 突破 +${g.breakthrough} · 技能 Lv.${g.skillLevel} · 好感 ${g.affinity} · 碎片 ${g.fragments} · ${g.starLevel} 星"
                } else {
                    "等级 Lv.${g.level}（经验 ${g.exp}）· ${g.rank} 阶 · 突破 +${g.breakthrough} · 技能 Lv.${g.skillLevel} · 好感 ${g.affinity} · 碎片 ${g.fragments} · ${g.starLevel} 星"
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // P23：把「装备位」的真实口径写清楚——它由擅长知识点掌握度派生，不是可购买道具。
            if (growthInfo != null) {
                Text(
                    "装备位 ${growthInfo.equipped}/${growthInfo.required}：擅长知识点掌握 ≥${(com.moyun.academy.core.domain.EquipRules.MASTERY_THRESHOLD * 100).toInt()}% 计 1 件",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                "经验由战斗结算自动入账或喂经验书（P31），达阈值自动升级。突破提升属性与技能等级（技能等级只放大绝技威力，已计入战斗），不提升掌握度。",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (growthInfo != null) {
                Text(
                    "当前技能 Lv.${growthInfo.skillLevel}" +
                        com.moyun.academy.core.domain.SkillRules.milestoneAt(growthInfo.skillLevel)
                            ?.let { "（$it）" }.orEmpty() +
                        (if (growthInfo.nextSkillLevel > growthInfo.skillLevel)
                            " → 下次突破 Lv.${growthInfo.nextSkillLevel}"
                        else "（已满级）"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (growthInfo != null) {
                GrowButton(
                    label = "升阶 · ${growthInfo.goldCost} 金币",
                    enabled = growthInfo.readiness.canRankUp
                ) { vm.rankUp(s.id) }
                if (!growthInfo.readiness.canRankUp) {
                    Text(
                        growthInfo.readiness.hint(),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
                GrowButton("升阶") { vm.rankUp(s.id) }
            }
            GrowButton(
                if (growthInfo != null) {
                    "突破（碎片 ${g.fragments}/${growthInfo.fragCost} + ${growthInfo.jadeName} ${growthInfo.jadeOwned}/${growthInfo.jadeCost}，技能 Lv.${growthInfo.skillLevel}→Lv.${growthInfo.nextSkillLevel}，掌握度不变）"
                } else {
                    "突破（碎片 + 玉樱，掌握度不变）"
                }
            ) { vm.breakthrough(s.id) }

            // P31：喂经验书（设计 9.1「经验书作为道具由任务发放」）——
            // 结算自动入账之外的手动补课入口；道具来源：战斗结算 / 每日任务。
            Text(
                "喂经验书（战斗结算自动入账之外的补课入口）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    com.moyun.academy.core.domain.ItemCatalog.EXP_S to "礼记",
                    com.moyun.academy.core.domain.ItemCatalog.EXP_M to "诗经",
                    com.moyun.academy.core.domain.ItemCatalog.EXP_L to "乐府"
                ).forEach { (bookId, name) ->
                    val owned = bag[bookId] ?: 0
                    Button(
                        onClick = { vm.feedBook(s.id, bookId) },
                        enabled = owned > 0,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("喂$name ×$owned") }
                }
            }

            // P25：掌握度进化 —— 以前这里是一个「检定全对」的按钮，代码里把 examAllCorrect
            // 硬编码成 true，点一下就升星。现在改成真检定战：抽 2~3 题，全对才升星。
            // 文案写 2~3 而不是 3：题量由该名士绑定的题库决定，凑不满 3 道时实际只出 2 道，
            // 按钮若写死「3 题全对」，玩家在 2 题局里会以为漏题了。
            GrowButton(
                label = "掌握度进化 · 升级检定" +
                    "（${com.moyun.academy.core.domain.PromotionRules.MIN_EXAM_QUESTIONS}~" +
                    "${com.moyun.academy.core.domain.PromotionRules.MAX_EXAM_QUESTIONS} 题全对）",
                enabled = starExamReady
            ) { vm.startStarExam(s.id, onReady = onStartExam) }
            Text(
                starExamHint ?: "正在检查检定条件…",
                style = MaterialTheme.typography.labelSmall,
                color = if (starExamReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "星级计入战斗血量/攻击/防御（每星 +${(com.moyun.academy.core.domain.GrowthConfig.Default.atkPerStar * 100).toInt()}%）；" +
                    "好感只能靠答对擅长领域的题积累，好感 100 解锁知识点传记。",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Divider()
            BiographySection(biography = biography, affinity = g.affinity)
        }
    }
}

/**
 * 知识点传记区块（P19）：好感达标展示真实内容包里的 KP 传记，未达标只显示进度、不泄露正文。
 */
@Composable
private fun BiographySection(biography: BiographyResult?, affinity: Int) {
    Text("知识点传记", style = MaterialTheme.typography.titleMedium)
    if (biography == null) {
        Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (!biography.thresholdMet) {
        Text(
            "好感 ${biography.affinity}/${biography.threshold} · 还差 ${biography.remaining} 点解锁该名士的 ${biography.lockedCount} 条知识点传记",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LinearProgressIndicator(
            progress = { biography.progress },
            modifier = Modifier.fillMaxWidth()
        )
        return
    }
    if (biography.unlocked.isEmpty()) {
        Text(
            "已解锁（当前暂无已导入的知识点）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Text(
        "已解锁 ${biography.unlocked.size} 条（好感 $affinity/${biography.threshold}）",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    biography.unlocked.forEach { entry ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleSmall)
                Text(entry.statement, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (entry.insight.isNotBlank()) {
                    Text(entry.insight, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun GrowButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(label)
    }
}
