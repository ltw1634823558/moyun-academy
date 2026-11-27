package com.moyun.academy.ui.result

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.model.BattleResult
import com.moyun.academy.ui.battle.QuestClearUi
import com.moyun.academy.ui.components.BtnKind
import com.moyun.academy.ui.components.MoyunButton
import com.moyun.academy.ui.theme.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 结算页（20.3）：胜负标题、正确率、最高连击、经验/金币、错题解析（P1-15 预置解析）。
 * P2-5：本场新解锁的成就随结算一并展示。
 */
@Composable
fun ResultScreen(
    result: BattleResult?,
    newAchievements: List<String> = emptyList(),
    practice: Boolean = false,
    questClear: QuestClearUi? = null,
    remediation: com.moyun.academy.ui.battle.RemediationUi? = null,
    academy: com.moyun.academy.ui.battle.AcademyAwardUi? = null,
    exam: com.moyun.academy.ui.battle.ExamUi? = null,
    onContinue: () -> Unit,
    vm: ResultViewModel = hiltViewModel()
) {
    val r = result
    val wrong by vm.wrong.collectAsStateWithLifecycle()
    val aiEnabled by vm.aiEnabled.collectAsStateWithLifecycle()
    val explainMap by vm.explain.collectAsStateWithLifecycle()
    var showWrong by remember { mutableStateOf(false) }
    LaunchedEffect(r) { vm.load(r) }
    val scroll = rememberScrollState()
    // 无结算数据：短路在背景层之外（SceneBackdrop 的 content 是非内联 lambda，里面不能 return）
    if (r == null) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(InkGradient)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("暂无结算数据", color = Color.White)
            Button(onClick = onContinue) { Text("返回") }
        }
        return
    }
    // v2.2：金霞破晓山水背景（图缺失回退黛青渐变）
    com.moyun.academy.ui.components.SceneBackdrop("bg_result_dawn", Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        // 练习模式提示（P6）：明确告诉用户这场不计入复习排期与统计，避免「练完待复习没变」的困惑
        // P25：检定战斗也是 practice，但它是「考试」不是「练习」，提示改由下面的检定卡片负责
        if (practice && exam == null) {
            Text(
                "专项练习 · 本次不计入复习排期与战斗统计",
                color = GoldLight,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        // P25 检定结果：真实作答的结论（全对才通过），并明示「不降级、不计入复习」
        // 底色与 StatCard 统一为近不透明深面（0xE6202E2C）：此前的 10% 白在「金霞破晓」
        // 背景高光区几乎透明，真机上「检定通过」几个字糊成一片（P25 真机走查发现）。
        if (exam != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xE6202E2C))
                    .border(
                        Strokes.Hair,
                        if (exam.passed) Gold.copy(alpha = 0.6f) else Cinnabar.copy(alpha = 0.6f),
                        RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    if (exam.passed) "检定通过 · ${exam.title}" else "检定未通过 · ${exam.title}",
                    color = if (exam.passed) GoldLight else CinnabarLight,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "等级 Lv.${exam.levelBefore} → Lv.${exam.levelAfter} · 答对 ${r.correct}/${r.total}",
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    exam.detail,
                    color = Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        // P18 回炉补漏（设计方案 6.3）：答错且前置薄弱时，前置卡已提前加入复习。
        // 明示归因，避免「待复习莫名变多」的困惑；练习模式不会触发（不落库）。
        if (remediation != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "回炉补漏 · 因答错且前置掌握不足，已将 ${remediation.pulledCount} 张前置卡提前加入复习",
                    color = GoldLight,
                    style = MaterialTheme.typography.labelLarge
                )
                remediation.lines.forEach { line ->
                    Text(line, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        // 胜负转场（P3）：结果印章放大淡入；减少动效时直接呈现
        val reduceMotion = LocalReduceMotion.current
        val titleScale = remember { Animatable(if (reduceMotion) 1f else 0.82f) }
        val titleAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
        LaunchedEffect(r.win) {
            if (!reduceMotion) {
                coroutineScope {
                    launch { titleScale.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
                    launch { titleAlpha.animateTo(1f, tween(240)) }
                }
            }
        }
        Text(
            if (r.win) "胜负已分 · 大捷" else "胜负已分 · 惜败",
            color = if (r.win) GoldLight else CinnabarLight,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.headlineLarge.copy(
                shadow = androidx.compose.ui.graphics.Shadow(
                    color = Color.Black.copy(alpha = 0.6f),
                    offset = androidx.compose.ui.geometry.Offset(1f, 1.5f),
                    blurRadius = 4f
                )
            ),
            modifier = Modifier
                .graphicsLayer {
                    scaleX = titleScale.value; scaleY = titleScale.value; alpha = titleAlpha.value
                }
                // 结算页是「换页即出结论」：标题必须能被读屏直接念出来（heading 便于逐标题导航），
                // 否则盲用用户在整页文字里翻找才知道这场是赢是输。
                .semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                }
        )
        Text("答题即出招，所学即战力", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)

        // 领域闯关（P8）：守关 BOSS 结算横幅 + 星级 + 新纪录提示
        if (questClear != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MoyunShapes.Md)
                    .background(Gold.copy(alpha = 0.16f))
                    .border(Strokes.Hair, Gold.copy(alpha = 0.5f), MoyunShapes.Md)
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("守关 · ${questClear.bossName}", color = GoldLight, fontWeight = FontWeight.Bold)
                // P10：BOSS 胜负台词（按结果取 winLine/loseLine，人格化收尾）
                val bossLine = if (r.win) questClear.winLine else questClear.loseLine
                if (bossLine.isNotBlank()) {
                    Text(
                        "「$bossLine」",
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    if (r.win) "★★★".take(questClear.stars) + "☆☆☆".take(3 - questClear.stars)
                    else "未通关，再接再厉",
                    color = if (r.win) GoldLight else CinnabarLight,
                    fontSize = 24.sp, letterSpacing = 4.sp,
                    // 裸星字符会被读成「黑星 黑星 白星」；换成自然语言并清掉字符语义，
                    // 否则星星个数（本关唯一的量化评价）对读屏用户等于不存在。
                    modifier = if (r.win) {
                        Modifier.clearAndSetSemantics {
                            contentDescription = "本关评价 ${questClear.stars} 星，满分 3 星"
                        }
                    } else Modifier
                )
                if (questClear.newRecord) {
                    Text("刷新最佳星级！", color = JadeLight, style = MaterialTheme.typography.labelMedium)
                }
                Text(
                    "闯关计入真实复习排期与战绩",
                    color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        // 四项核心指标
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("正确率", "${(r.accuracy * 100).toInt()}%", Modifier.weight(1f))
            StatCard("最高连击", "×${r.maxCombo}", Modifier.weight(1f))
        }
        if (practice) {
            // 练习不落库：经验/金币只是引擎算出的「理论值」，展示出来就是误导（P6 真机验证发现）
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("获得经验", "不计入", Modifier.weight(1f))
                StatCard("获得金币", "不计入", Modifier.weight(1f))
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("获得经验", "+${r.exp}", Modifier.weight(1f))
                StatCard("获得金币", "+${r.gold}", Modifier.weight(1f))
            }
        }
        Text(
            "共作答 ${r.total} 题，答对 ${r.correct} 题",
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodyMedium
        )

        // 只有真正答对才会提升掌握度，避免 0 答对时仍显示「+0.05」的误导文案。
        // P22：自测（practice）两句话都不成立——它不动掌握度，也不重排 SRS；
        // 此前这里对练习局仍打印「答错的卡已按 SM-2 重排到明天」，与页面顶部
        // 「本次不计入复习排期」正面矛盾，属于谎报，一并按模式分开写。
        Text(
            when {
                practice -> "自测模式：本次作答不计复习排期、也不改变掌握度"
                r.correct > 0 -> "答对的知识点掌握度 +0.05，SRS 排期已更新"
                else -> "本次没有答对题目，掌握度未变化；答错的卡已按 SM-2 重排到明天"
            },
            color = if (r.correct > 0 && !practice) JadeLight else Color.White.copy(alpha = 0.7f),
            style = MaterialTheme.typography.labelMedium
        )

        // P21：书院入账。此前「获得金币 +N」只是引擎算出的数字，从未写库（等于谎报奖励）；
        // 现在经验/金币真实进 player_state，这里明示余额与升级结果，可与主页门头对上。
        if (academy != null && !practice) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MoyunShapes.Md)
                    .background(
                        if (academy.leveledUp) Gold.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f)
                    )
                    .border(
                        Strokes.Hair,
                        if (academy.leveledUp) Gold.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.14f),
                        MoyunShapes.Md
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    if (academy.leveledUp) "书院晋升 · Lv.${academy.levelAfter}" else "书院 · Lv.${academy.levelAfter}",
                    color = if (academy.leveledUp) GoldLight else Color.White,
                    fontWeight = FontWeight.Bold
                )
                if (academy.leveledUp) {
                    Text(
                        "经验 +${academy.expGained} 跨过门槛（Lv.${academy.levelBefore} → Lv.${academy.levelAfter}）" +
                            if (academy.staminaBonus > 0) " · 体力 +${academy.staminaBonus}" else "",
                        color = JadeLight, style = MaterialTheme.typography.labelMedium
                    )
                }
                Text(
                    if (academy.expToNext > 0) {
                        "经验 ${academy.expIntoLevel}/${academy.expToNext} · 金币余额 ${academy.totalGold}"
                    } else {
                        "已达最高等级 · 金币余额 ${academy.totalGold}"
                    },
                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium
                )
                Text(
                    "经验与金币已入账；体力见主页门头，闯关才消耗体力（到期复习不消耗）",
                    color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall
                )
                // P24：金叶子（十连货币）。只在真有产出时显示，避免每场都刷一行「+0」。
                if (academy.leafGained > 0) {
                    Text(
                        "金叶子 +${academy.leafGained}" +
                            (if (academy.leafMilestones > 0)
                                "（本场结算 + 掌握度里程碑 · ${academy.leafMilestones} 个知识点首次达 80%）"
                            else "（本场结算奖励）") +
                            " · 十连用金叶子",
                        color = GoldLight, style = MaterialTheme.typography.labelMedium
                    )
                }
                // P23：出战名士经验（设计方案 9.1「战斗获得经验，达阈值自动升级」）
                if (academy.scholarExpGained > 0) {
                    Text(
                        "出战名士经验 +${academy.scholarExpGained}/位（自动升级）" +
                            if (academy.scholarLevelUps.isNotEmpty()) " · 升级：${academy.scholarLevelUps}" else "",
                        color = JadeLight, style = MaterialTheme.typography.labelMedium
                    )
                }
                // P25：好感只从「答对该名士主领域的题」来（好感 ≥100 解锁知识点传记）
                if (academy.affinityGained.isNotEmpty()) {
                    Text(
                        "名士好感 ${academy.affinityGained}（答对擅长领域的题 · 好感 100 解锁传记）",
                        color = JadeLight, style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // 新成就（P2-5）：解锁即发花诏令，结算页给出明确反馈
        if (newAchievements.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MoyunShapes.Md)
                    .background(Gold.copy(alpha = 0.16f))
                    .border(Strokes.Hair, Gold.copy(alpha = 0.5f), MoyunShapes.Md)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("达成成就 · 已发放花诏令", color = GoldLight, fontWeight = FontWeight.Bold)
                newAchievements.forEach { name ->
                    Text("· $name", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // 错题解析入口（P1-15：预置解析，无 AI）
        val wrongCount = r.total - r.correct
        if (wrongCount > 0) {
            OutlinedButton(
                onClick = { showWrong = !showWrong },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Text("${if (showWrong) "收起" else "查看"}错题解析（${wrong.size} 题）")
            }
            if (showWrong) {
                wrong.forEach { w ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.1f))
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("题：${w.question}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                            if (w.correctText.isNotBlank()) {
                                Text("正确答案：${w.correctText}", color = GoldLight, style = MaterialTheme.typography.labelMedium)
                            }
                            Text("解析：${w.explanation}", color = GoldLight, style = MaterialTheme.typography.bodySmall)

                            // P2-10：AI 讲解（关闭/失败时保留上面的预置解析）
                            val ex = explainMap[w.cardId]
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = { vm.requestExplain(w.cardId) },
                                    enabled = aiEnabled && ex?.loading != true
                                ) {
                                    Text(
                                        if (aiEnabled) "AI 讲解" else "AI 讲解（未开启）",
                                        color = if (aiEnabled) GoldLight else Color.White.copy(alpha = 0.4f),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                if (ex?.loading == true) {
                                    Text("生成中…", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (ex != null && ex.text.isNotBlank()) {
                                Text(ex.text, color = JadeLight, style = MaterialTheme.typography.bodySmall)
                            }
                            if (ex != null && ex.error.isNotBlank()) {
                                Text(ex.error, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        MoyunButton(
            text = "继续",
            onClick = onContinue,
            kind = BtnKind.GOLD,
            modifier = Modifier.fillMaxWidth()
        )
    }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    // v2：深色面卡 + 顶部描金细线 + 数值/标签两级
    Column(
        modifier
            .clip(MoyunShapes.Md)
            .background(Color(0xE6202E2C))
            .border(Strokes.Hair, LineDark, MoyunShapes.Md)
            // 视觉上数值在上、标签在下；若留给读屏按视觉顺序念，会得到「67% 正确率」这种
            // 先数后名的倒装句。整卡合成一句「正确率 67%」，语义与视觉都不失真。
            .clearAndSetSemantics { contentDescription = "$label $value" }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Brush.horizontalGradient(GoldGradient))
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, color = GoldLight, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(label, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
        }
    }
}
