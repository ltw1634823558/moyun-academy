package com.moyun.academy.ui.battle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.domain.AnswerEvaluator
import com.moyun.academy.core.model.BattlePhase
import com.moyun.academy.core.model.BattleResult
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.FloatingText
import com.moyun.academy.ui.components.*
import com.moyun.academy.ui.theme.*
import kotlinx.coroutines.delay

/**
 * 战斗页（20.2 核心界面）：
 *  顶部敌人「遗忘怪兽」+ 血条 + 连击 → 我方名士横条 → 题干卡(领域/倒计时) → 作答区 → 反馈飘字。
 */
@Composable
fun BattleScreen(
    onExit: () -> Unit,
    onBattleEnd: (BattleResult, List<String>, Boolean, QuestClearUi?, RemediationUi?, AcademyAwardUi?, ExamUi?) -> Unit,
    vm: BattleViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val s = ui.state
    var ended by remember { mutableStateOf(false) }
    // P32 / 设计 20.2：退出战斗要二次确认——战斗状态每步由 BattleStateStore 落盘，
    // 提示用户「可继续」是真实承诺，不是安抚话术。仅战斗中生效；无卡可打的空态「返回」不弹。
    var showExitConfirm by remember { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current

    // P10：BOSS 登场台词——进入 BOSS 战时展示 2.6s，之后自动收起（受击台词走 showFeedback 窗口）
    var showBossEntry by remember { mutableStateOf(false) }
    LaunchedEffect(s?.isBossBattle, s?.bossEntryLine) {
        if (s?.isBossBattle == true && s.bossEntryLine.isNotBlank()) {
            showBossEntry = true
            delay(2600)
            showBossEntry = false
        }
    }

    // 反馈横幅自动收起（P2-1）：答题后引擎立刻推进到下一题，若反馈长挂会让人误以为是当前题的结果。
    LaunchedEffect(ui.showFeedback) {
        if (ui.showFeedback) {
            delay(1800)
            vm.dismissFeedback()
        }
    }

    // 等落库完成（settleDone）再跳结算页：避免结算页比数据库先到导致错题/成就读不到。
    LaunchedEffect(s?.phase, ui.settleDone) {
        val result = s?.result
        if (!ended && ui.settleDone && result != null &&
            s?.phase in setOf(BattlePhase.BATTLE_WIN, BattlePhase.BATTLE_LOSE)
        ) {
            ended = true
            onBattleEnd(result, ui.newAchievements, s.practice, ui.questClear, ui.remediation, ui.academy, ui.examResult)
        }
    }

    LaunchedEffect(Unit) { vm.startBattle() }

    if (ui.loading) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(InkGradient)),
            contentAlignment = Alignment.Center
        ) { CircularProgressIndicator(color = Gold) }
        return
    }
    // 无到期且解锁卡 / 无可用名士：给出明确降级提示，可退出到主页（P1 边界处理）
    if (s == null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(InkGradient)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(ui.message ?: "暂无可复习内容", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    "完成更多复习以提升掌握度、解锁后续知识点",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodyMedium
                )
                MoyunButton(text = "返回", onClick = onExit, kind = BtnKind.GOLD)
            }
        }
        return
    }

    // v2.2：水墨山水背景层（图 + 底部压暗渐变，回退黛青渐变）
    com.moyun.academy.ui.components.BattleBackdrop(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 顶部栏
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { showExitConfirm = true }) {
                Icon(MoyunIcons.Back, contentDescription = "退出", tint = Color.White)
            }
            Text(
                when {
                    // P25：检定战斗不是打怪兽，标题直接说清「在检定什么」
                    s.exam != null -> s.exam!!.title
                    s.isBossBattle -> "守关 · ${s.bossName}"
                    else -> "遗忘怪兽"
                },
                color = if (s.isBossBattle || s.exam != null) GoldLight else Color.White,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Text("连击 ×${s.combo}", color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }

        // P25：检定提示——题量/通过条件/是否影响复习排期，进战斗前先说清楚
        if (s.exam != null) {
            Text(
                "检定：${s.total} 题全对即通过（不打空敌方血也算）· 不计入复习排期与战绩",
                color = GoldLight.copy(alpha = 0.9f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 敌人区
        Column(
            Modifier
                .fillMaxWidth()
                .clip(MoyunShapes.Md)
                .background(Color.White.copy(alpha = 0.08f))
                .border(Strokes.Hair, LineDark, MoyunShapes.Md)
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // P9：BOSS 战显示专属立绘 + 答对命中演出；普通战斗沿用「忘」字占位。
            // P11：玩家出招的 SkillType 粒子层叠在敌人立绘上（matchParentSize 不占布局）。
            Box(contentAlignment = Alignment.Center) {
                if (s.isBossBattle) {
                    BossPortrait(
                        artKey = s.bossArtKey,
                        bossName = s.bossName,
                        size = 96.dp,
                        // P10：用 lastFx.seq 而非 logs.size——中途题目/绝技也能真实触发演出
                        hitSeed = s.lastFx?.seq ?: 0,
                        lastKind = s.lastFx?.kind,
                        reduceMotion = reduceMotion
                    )
                } else {
                    Box(
                        Modifier
                            .size(80.dp)
                            .clip(MoyunShapes.Lg)
                            .background(Brush.verticalGradient(CinnabarGradient)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "忘",
                            color = Color.White, fontWeight = FontWeight.Bold, fontSize = 36.sp
                        )
                    }
                }
                // P11：5 种技能类型独立粒子演出；答错(HURT)不带 skillType → 自动不播放
                SkillFxOverlay(fx = s.lastFx, modifier = Modifier.matchParentSize(), reduceMotion = reduceMotion)
            }
            Spacer(Modifier.height(8.dp))
            if (s.isBossBattle && s.bossTitle.isNotBlank()) {
                Text(s.bossTitle, color = GoldLight, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
            }
            // P25：检定战不按血量判定，血条改显「已作答/总题数」——否则会出现「敌人血条空了
            // 还在继续出题」的怪画面（引擎在检定模式下不看敌方血量）。
            if (s.exam != null) {
                HpBar(
                    current = s.logs.size,
                    max = s.total.coerceAtLeast(1),
                    tint = Gold,
                    modifier = Modifier.fillMaxWidth(),
                    label = "检定进度 · 已作答 ${s.logs.size}/${s.total}",
                    contentColor = Color.White,
                    valueColor = Color.White.copy(alpha = 0.85f)
                )
            } else {
                HpBar(
                    current = s.enemyHp,
                    max = s.enemyMaxHp,
                    tint = if (s.isBossBattle) Gold else Cinnabar,
                    modifier = Modifier.fillMaxWidth(),
                    label = if (s.isBossBattle) "敌方 · ${s.bossName}" else "敌方 · 遗忘怪兽",
                    contentColor = Color.White,
                    valueColor = Color.White.copy(alpha = 0.85f)
                )
            }
            AnimatedVisibility(ui.showFeedback) {
                val f = s.floating.lastOrNull()
                if (f != null) FloatingDamage(f.text, f.kind)
            }
            // P10：BOSS 台词气泡——登场台词先亮相；玩家答对后 BOSS 出招台词接上。
            // 减少动效下不做位移，仅静态显示（AnimatedVisibility 用 None 过渡）。
            AnimatedVisibility(
                visible = s.isBossBattle && (showBossEntry || (ui.showFeedback && ui.lastCorrect))
            ) {
                val isEntry = showBossEntry
                val line = if (isEntry) s.bossEntryLine else s.bossHitLine
                // speaker 恒为 BOSS 名；登场时另附绝技名标签（不要重复塞进 speaker）
                val speaker = s.bossName
                BossSpeechBubble(
                    speaker = speaker,
                    line = line,
                    skillName = if (isEntry) s.bossSkillName else "",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }

        // 我方名士横条
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            s.team.forEach { st ->
                ScholarBattleCard(st, Modifier.weight(1f))
            }
        }

        // 作答反馈横幅：独立于题干，明确指向「刚作答的那一题」，并自动消失
        AnimatedVisibility(
            visible = ui.showFeedback,
            enter = if (reduceMotion) EnterTransition.None else fadeIn() + expandVertically(),
            exit = if (reduceMotion) ExitTransition.None else fadeOut() + shrinkVertically()
        ) {
            val ok = ui.lastCorrect
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MoyunShapes.Sm)
                    .background((if (ok) JadeGreen else Cinnabar).copy(alpha = 0.20f))
                    .border(Strokes.Hair, if (ok) JadeGreen else Cinnabar, MoyunShapes.Sm)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    // 自动出现的结论要主动播报，否则盲用用户只能靠摸索
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically
            ) {
                val skillName = s.lastFx?.skillName.orEmpty()
                Text(
                    if (ok) {
                        val move = if (skillName.isNotBlank()) "「$skillName」" else ""
                        "✓ 答对 · $move 出招" +
                            if (ui.aiJudged) "（AI 判定：${ui.aiReason.ifBlank { "语义等价" }}）" else ""
                    } else "✗ 答错 · 正确答案：${ui.answeredCorrectText ?: "—"}",
                    color = if (ok) JadeLight else CinnabarLight,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // 题干卡（v2.1：领域色描边 + 四角描金饰）
        val card = s.currentCard
        if (card != null) {
            com.moyun.academy.ui.components.GoldCornerFrame(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(MoyunShapes.Md)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(Strokes.Accent, domainColor(card.domain), MoyunShapes.Md),
                onDark = false,
                cornerLen = 12.dp
            ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DomainTag(card.domain)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        // P26：题型标签前缀能力等级，如「L3 应用 · 代码填空」
                        "${com.moyun.academy.core.domain.AbilityLevelRules.describe(card.type, card.difficulty)} · ${AnswerEvaluator.typeLabel(card.type)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    CountdownRing(ui.timeLeft)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    card.question,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))
                // 作答区（P3 多题型）
                if (card.type == CardType.MATCHING) {
                    MatchArea(card, ui.selectedOptions, ui.matchLeft, ui.pairs, ui.submitting,
                        onSelectLeft = { vm.selectMatchLeft(it) },
                        onAssignRight = { vm.assignMatchRight(it) },
                        onClear = { vm.clearPair(it) })
                } else if (card.type == CardType.ORDERING) {
                    OrderArea(card, ui.order, ui.submitting,
                        onMove = { pos, delta -> vm.moveOrderItem(pos, delta) },
                        onReset = { vm.resetOrder() })
                } else if (AnswerEvaluator.isCodeImpl(card.type)) {
                    CodeAnswerArea(
                        card = card,
                        code = ui.codeAnswer,
                        running = ui.codeRunning,
                        result = ui.codeResult,
                        enabled = !ui.submitting && !ui.codeRunning,
                        onCodeChange = { vm.updateCodeAnswer(it) },
                        onDryRun = { vm.dryRunCode() },
                        onReset = { vm.resetCodeTemplate() }
                    )
                } else if (AnswerEvaluator.needsTextInput(card.type)) {
                    Text(
                        "填空作答：判分忽略大小写、空格与标点，可写多种可接受答案之一",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = ui.textAnswer,
                        onValueChange = { vm.updateTextAnswer(it) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !ui.submitting,
                        singleLine = false,
                        placeholder = { Text("在此输入你的答案") }
                    )
                } else {
                    if (card.type == CardType.MULTIPLE_CHOICE) {
                        Text(
                            "多选：全部选对才得分（漏选/多选均判错）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    card.options.forEachIndexed { index, opt ->
                        val selected = index in ui.selectedOptions
                        Button(
                            onClick = { vm.selectOption(index) },
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .then(
                                    if (selected) Modifier.border(
                                        Strokes.Accent, Gold, MoyunShapes.Sm
                                    ) else Modifier
                                )
                                .semantics {
                                    contentDescription = if (card.type == CardType.TRUE_FALSE) {
                                        "判断：$opt"
                                    } else {
                                        "选项 ${'A' + index}：$opt"
                                    }
                                },
                            enabled = !ui.submitting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Gold else MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = if (selected) InkBlack else MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            shape = MoyunShapes.Sm
                        ) {
                            Text(
                                if (card.type == CardType.TRUE_FALSE) opt else "${'A' + index}. $opt",
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            }
        }

        // 底部操作
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val canUlt = s.team.any { it.canUltimate }
            MoyunButton(
                text = if (canUlt) "怒气技" else "蓄气中",
                onClick = { vm.useUltimate() },
                enabled = canUlt,
                kind = BtnKind.GOLD,
                modifier = Modifier.weight(1f),
                leading = { Icon(MoyunIcons.Flame, contentDescription = null, tint = if (canUlt) InkBlack else TextTertiary) }
            )
            val canSubmit = !ui.submitting && !ui.codeRunning && when {
                card == null -> false
                AnswerEvaluator.isCodeImpl(card.type) -> ui.codeAnswer.isNotBlank()
                AnswerEvaluator.needsTextInput(card.type) -> ui.textAnswer.isNotBlank()
                card.type == CardType.MATCHING -> ui.pairs.isNotEmpty() && ui.pairs.size == card.matchPairs.size
                card.type == CardType.ORDERING -> ui.order.isNotEmpty()
                else -> ui.selectedOptions.isNotEmpty()
            }
            MoyunButton(
                text = when {
                    ui.codeRunning -> "判题中…"
                    ui.submitting -> "判定中…"
                    else -> "确认出招"
                },
                onClick = { vm.submitAnswer() },
                enabled = canSubmit,
                kind = BtnKind.PRIMARY,
                modifier = Modifier.weight(1f)
            )
        }
    }
    }

    // 自评降级（P3 / TC-P2-04）：文本类题 AI 不可用时，由答题者判定作答是否等价
    val pending = ui.pendingSelfAssess
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { vm.resolveSelfAssess(false) },
            title = { Text("自评这道题") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pending.question, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "参考答案：${pending.correctText}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        "${pending.reason}，无法自动判定。你的作答是否与参考答案等价？",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "（自评会计入战绩与掌握度，请如实选择）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.resolveSelfAssess(true) }) { Text("我答对了") }
            },
            dismissButton = {
                TextButton(onClick = { vm.resolveSelfAssess(false) }) { Text("我答错了") }
            }
        )
    }

    // P32 / 设计 20.2：退出二次确认。BattleStateStore 每步 commit=true 落盘，
    // 退出不会丢进度——下次从同一入口进入自动恢复（modeKey 指纹防止串场）。
    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("退出战斗？") },
            text = {
                Text(
                    "当前进度已自动保存，下次从同一入口进入可继续作答。" +
                        "本场需打完结算，战绩与奖励才会入账。"
                )
            },
            confirmButton = {
                TextButton(onClick = { showExitConfirm = false; onExit() }) { Text("退出战斗") }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("继续答题") }
            }
        )
    }
}

/**
 * C5 匹配（点击式，不依赖拖拽）：先点左项、再点右项完成配对；已配对可点击解除。
 * 相比拖拽，点击式在长列表、单手操作、TalkBack 下都更可用。
 */
@Composable
private fun MatchArea(
    card: com.moyun.academy.core.model.Card,
    selected: Set<Int>,
    matchLeft: Int?,
    pairs: Map<Int, Int>,
    submitting: Boolean,
    onSelectLeft: (Int) -> Unit,
    onAssignRight: (Int) -> Unit,
    onClear: (Int) -> Unit
) {
    val lefts = card.matchPairs.mapNotNull { it.getOrNull(0) }
    val rights = card.matchPairs.mapNotNull { it.getOrNull(1) }

    Text(
        "匹配：先点左侧一项，再点右侧对应项；点击已配对项可解除（${pairs.size}/${card.matchPairs.size}）",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(6.dp))

    lefts.forEach { li ->
        val pairedRight = pairs[li]
        val isActive = matchLeft == li
        val leftText = card.options.getOrNull(li).orEmpty()
        Button(
            onClick = { if (pairedRight != null) onClear(li) else onSelectLeft(li) },
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "左项：$leftText"
                    stateDescription = when {
                        pairedRight != null -> "已配对到 ${card.options.getOrNull(pairedRight).orEmpty()}，点击可解除"
                        isActive -> "已选中，请点击右侧对应项"
                        else -> "未配对"
                    }
                },
            enabled = !submitting,
            colors = ButtonDefaults.buttonColors(
                containerColor = when {
                    isActive -> Gold
                    pairedRight != null -> JadeLight
                    else -> MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = if (isActive || pairedRight != null) InkBlack else MaterialTheme.colorScheme.onSecondaryContainer
            ),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                buildString {
                    append(card.options.getOrNull(li).orEmpty())
                    if (pairedRight != null) append("  →  ${card.options.getOrNull(pairedRight).orEmpty()}")
                },
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(6.dp))
    }

    Spacer(Modifier.height(4.dp))
    Text("右侧候选", style = MaterialTheme.typography.labelLarge)
    rights.forEach { ri ->
        val used = pairs.containsValue(ri)
        val enabled = matchLeft != null && !used && !submitting
        OutlinedButton(
            onClick = { onAssignRight(ri) },
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "右项：${card.options.getOrNull(ri).orEmpty()}"
                    stateDescription = when {
                        used -> "已被占用"
                        matchLeft == null -> "请先选择左侧一项"
                        else -> "可配对"
                    }
                },
            enabled = enabled
        ) {
            Text(
                card.options.getOrNull(ri).orEmpty() + if (used) "（已用）" else "",
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}

/**
 * C10 代码实现（P4）：等宽多行编辑器 + 「试运行」+ 逐条用例结果。
 * 设计意图：代码题不能只给「对/错」，要让人看到哪条用例挂了、实际输出是什么——
 * 这是「答题即出招」在代码题上的等价物（出招前先看到伤害预估）。
 */
@Composable
private fun CodeAnswerArea(
    card: com.moyun.academy.core.model.Card,
    code: String,
    running: Boolean,
    result: com.moyun.academy.core.domain.CodeJudgeResult?,
    enabled: Boolean,
    onCodeChange: (String) -> Unit,
    onDryRun: () -> Unit,
    onReset: () -> Unit
) {
    Text(
        "用 JavaScript 实现 ${card.codeEntry}()；判题会真实运行代码并比对 ${card.codeTests.size} 条用例，全通过才算答对",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(6.dp))
    OutlinedTextField(
        value = code,
        onValueChange = onCodeChange,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "代码编辑器：用 JavaScript 实现 ${card.codeEntry} 函数"
            },
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            fontSize = 13.sp
        ),
        minLines = 5,
        maxLines = 12,
        placeholder = { Text("在此编写代码") }
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onDryRun, enabled = enabled && code.isNotBlank()) {
            Text(if (running) "运行中…" else "试运行")
        }
        TextButton(onClick = onReset, enabled = enabled) { Text("恢复模板") }
    }

    if (result != null) {
        Spacer(Modifier.height(4.dp))
        Text(
            result.summary,
            color = if (result.allPassed) JadeGreen else Cinnabar,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Spacer(Modifier.height(4.dp))
        result.cases.forEach { c ->
            Text(
                (if (c.passed) "✓ " else "✗ ") + c.name +
                    if (c.passed) "" else "　实际：${c.actual.ifBlank { "（无返回值）" }.take(60)}",
                style = MaterialTheme.typography.labelSmall,
                color = if (c.passed) JadeGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                // 结果行必须一行放下：卡片高度有限，换行会把后面的用例顶出可视区
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

/** C6 排序（上下移，不依赖拖拽）。 */
@Composable
private fun OrderArea(
    card: com.moyun.academy.core.model.Card,
    order: List<Int>,
    submitting: Boolean,
    onMove: (Int, Int) -> Unit,
    onReset: () -> Unit
) {
    Text(
        "排序：用 ↑ ↓ 调整顺序，从上到下即最终答案",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(6.dp))
    order.forEachIndexed { pos, optIndex ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${pos + 1}. ${card.options.getOrNull(optIndex).orEmpty()}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = "第 ${pos + 1} 位：${card.options.getOrNull(optIndex).orEmpty()}"
                    }
            )
            TextButton(
                onClick = { onMove(pos, -1) },
                enabled = !submitting && pos > 0,
                modifier = Modifier.semantics { contentDescription = "上移第 ${pos + 1} 位" }
            ) { Text("↑") }
            TextButton(
                onClick = { onMove(pos, 1) },
                enabled = !submitting && pos < order.size - 1,
                modifier = Modifier.semantics { contentDescription = "下移第 ${pos + 1} 位" }
            ) { Text("↓") }
        }
    }
    TextButton(onClick = onReset, enabled = !submitting) { Text("恢复初始顺序") }
}
