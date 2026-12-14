package com.moyun.academy.ui.study

import androidx.activity.compose.BackHandler
import com.moyun.academy.core.model.SavedAnswer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.StudySession
import com.moyun.academy.core.usecase.StartSessionUseCase
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.PillButton
import com.moyun.academy.ui.components.Pressable
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular

/** 每题可回看改答，统一在末题提交。 */
@Composable
fun StudyScreen(
    onExit: () -> Unit,
    onFinished: (SettleUi) -> Unit,
    practice: Boolean = false,
    strategy: StartSessionUseCase.PickStrategy = StartSessionUseCase.PickStrategy.SRS_DUE,
    deckKpIds: List<String> = emptyList(),
    deckCardIds: List<String> = emptyList(),
    limit: Int = 5,
    domainFilter: com.moyun.academy.core.model.Domain? = null,
    /** 题型专练（BY_TYPE）的题型；null 表示不限。 */
    typeFilter: com.moyun.academy.core.model.CardType? = null,
    /** 本场范围标签（如「D1.4」「栈与队列」）；空串表示日常复习。 */
    sourceLabel: String = "",
    /**
     * 手动加入错题本，由答题页顶栏触发。
     *
     * 默认实现必须留空而不是 `{ vm.addToWrongBook(it) }`——Kotlin 默认参数
     * 不允许引用后面声明的参数（`vm` 在下一行才出现），那是编译期报错。
     * 真正的落库在下方 [onAddToWrongBook] 的解析处回落到 ViewModel。
     */
    onAddToWrongBook: ((String) -> Unit)? = null,
    vm: StudyViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()

    // 进入页面即开局：优先恢复未完成的会话（退出重进接着答），否则按策略新开一局。
    // 参数变化（如从练习页带不同策略进来）时也要重新开局，故把它们放进 key。
    LaunchedEffect(practice, strategy, deckKpIds, deckCardIds, limit, domainFilter, typeFilter) {
        if (vm.ui.value.session != null || vm.ui.value.error != null) return@LaunchedEffect
        vm.startFor(practice, strategy, deckKpIds, deckCardIds, limit, domainFilter, typeFilter)
    }

    BackHandler(enabled = ui.session != null) { vm.exit(onExit) }
    // 结算完成 → 跳结算页
    LaunchedEffect(ui.settle) {
        ui.settle?.let { onFinished(it) }
    }

    when {
        ui.loading -> CenterMessage("正在出题…")
        ui.error != null -> ErrorState(ui.error!!, onExit)
        ui.session != null -> {
            val session = ui.session!!
            val card = session.currentCard
            if (card == null) {
                CenterMessage("本场已结束", onExit)
            } else {
                key(card.cardId) {
                    QuestionContent(
                        session = session,
                        sourceLabel = sourceLabel,
                        card = card,
                        feedback = feedbackForRestored(session),
                        busy = ui.busy,
                        message = ui.message,
                        codeOutput = ui.codeOutput,
                        codeRunning = ui.codeRunning,
                        onEdit = { vm.edit(card, it) },
                        onRunCode = { code -> vm.runCode(card, code) },
                        onMove = { vm.navigate(card, it) },
                        onExit = { vm.exit(onExit) },
                        onAddToWrongBook = onAddToWrongBook ?: { vm.addToWrongBook(it) }
                    )
                }
            }
        }
        else -> CenterMessage("暂无题目", onExit)
    }
}

@Composable
private fun QuestionContent(
    session: StudySession,
    sourceLabel: String,
    card: Card,
    feedback: AnswerFeedback?,
    codeOutput: List<String>,
    codeRunning: Boolean,
    onEdit: (SavedAnswer) -> Unit,
    busy: Boolean,
    message: String?,
    onRunCode: (String) -> Unit,
    onMove: (Boolean) -> Unit,
    onExit: () -> Unit,
    onAddToWrongBook: (String) -> Unit
) {
    val saved = session.drafts[card.cardId]?.answer ?: feedback?.answer ?: SavedAnswer(
        text = if (card.type == CardType.CODE_IMPL) card.codeTemplate else ""
    )
    val selected = saved.selected
    val textInput = saved.text
    val pairs = saved.pairs

    // imePadding：edge-to-edge 下系统不会再因为键盘缩小窗口，不处理的话
    // 文本题弹出键盘后正好盖住底部的「提交」按钮。
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp)) {
        // 顶栏：进度与题型在左，退出在右（安静动作；一屏只有一个主按钮）
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${session.currentIndex + 1} / ${session.total}",
                style = MaterialTheme.typography.labelMedium.tabular,
                color = LocalMoyunSurfaces.current.textTertiary
            )
            Spacer(Modifier.width(10.dp))
            Text(
                card.typeLabel(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.weight(1f))
            TextButton(enabled = !busy, onClick = { onAddToWrongBook(card.cardId) }) {
                Text("加入错题本")
            }
            Pressable(onClick = onExit) {
                Box(
                    Modifier.height(36.dp).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "退出",
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalMoyunSurfaces.current.textTertiary
                    )
                }
            }
        }
        LinearProgressIndicator(
            progress = { (session.currentIndex + 1f) / session.total },
            modifier = Modifier.fillMaxWidth().height(3.dp).clip(MShape.pill),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
        if (sourceLabel.isNotBlank()) {
            Text(
                "正在练：$sourceLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            Text(card.question, style = MaterialTheme.typography.titleMedium)

            Spacer(Modifier.height(16.dp))

            // 题干区：选择题 / 填空题分开处理
            when (card.type) {
                CardType.SINGLE_CHOICE, CardType.MULTIPLE_CHOICE,
                CardType.TRUE_FALSE ->
                    ChoiceOptions(card, selected, feedback) { idx ->
                        if (feedback != null) return@ChoiceOptions
                        val updated = if (card.type == CardType.MULTIPLE_CHOICE) {
                            if (idx in selected) selected - idx else selected + idx
                        } else {
                            listOf(idx)
                        }
                        onEdit(saved.copy(selected = updated))
                    }

                CardType.FILL_BLANK, CardType.CODE_FILL, CardType.CODE_OUTPUT, CardType.SCENARIO ->
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { onEdit(saved.copy(text = it)) },
                        label = {
                            Text(if (card.type == CardType.SCENARIO) "写出你的思路/答案" else "请输入答案")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = feedback == null,
                        singleLine = false,
                        // 情景题要展开论述，给足行数；代码输出次之
                        minLines = when (card.type) {
                            CardType.SCENARIO -> 4
                            CardType.CODE_OUTPUT -> 3
                            else -> 1
                        }
                    )

                CardType.CODE_IMPL -> Column {
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { onEdit(saved.copy(text = it)) },
                        label = { Text("函数体（${card.codeEntry}）") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
                        enabled = feedback == null && !codeRunning && !busy,
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                onRunCode(textInput.ifBlank { card.codeTemplate })
                            },
                            enabled = feedback == null && !codeRunning && !busy
                        ) {
                            Text(if (codeRunning) "运行中…" else "试运行")
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "共 ${card.codeTests.size} 个用例，全部通过才算答对",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                CardType.MATCHING ->
                    MatchingCard(card, pairs, feedback) { onEdit(saved.copy(pairs = it)) }

                CardType.ORDERING ->
                    SimpleOrdering(card, selected, feedback) { onEdit(saved.copy(selected = it, order = it)) }
            }

            // 代码题试运行输出
            if (codeOutput.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        codeOutput.forEach { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

        }

        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = { onMove(false) },
                enabled = session.currentIndex > 0 && !session.isFinished && !busy && !codeRunning,
                modifier = Modifier.weight(1f).height(52.dp)
            ) { Text("上一题") }
            PillButton(
                text = when {
                    busy -> "处理中…"
                    session.isFinished -> "重试提交"
                    session.currentIndex == session.cards.lastIndex -> "提交"
                    else -> "下一题"
                },
                modifier = Modifier.weight(1f),
                enabled = !busy && !codeRunning,
                onClick = { onMove(true) }
            )
        }
    }
}

@Composable
private fun ChoiceOptions(
    card: Card,
    selected: List<Int>,
    feedback: AnswerFeedback?,
    onPick: (Int) -> Unit
) {
    val s = LocalMoyunSurfaces.current
    Column(verticalArrangement = Arrangement.spacedBy(MSpace.sm.dp)) {
        card.options.forEachIndexed { idx, option ->
            val isSelected = idx in selected
            val isCorrect = feedback != null && idx in feedback.correctIndexes
            // 反馈态：正确项淡主色、选错项淡错误色；未作答时选中项为主色描边卡片
            val bg = when {
                feedback == null -> if (isSelected) MaterialTheme.colorScheme.primaryContainer else s.cardFill
                isCorrect -> MaterialTheme.colorScheme.primaryContainer
                isSelected -> MaterialTheme.colorScheme.errorContainer
                else -> s.cardFill
            }
            Surface(
                color = bg,
                shape = MShape.lg,
                border = androidx.compose.foundation.BorderStroke(0.5.dp, s.hairline),
                modifier = Modifier.fillMaxWidth().selectable(
                    selected = isSelected,
                    enabled = feedback == null,
                    onClick = { onPick(idx) }
                )
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${'A' + idx}.",
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else s.textTertiary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(option, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/** 匹配/排序的简化交互：按点击顺序排列。 */
@Composable
private fun SimpleOrdering(card: Card, selected: List<Int>, feedback: AnswerFeedback?, onChange: (List<Int>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "按正确顺序依次点击：",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        card.options.forEachIndexed { idx, option ->
            val order = selected.indexOf(idx)
            // 反馈态：这一项放错了就标出它该在第几位（旧实现只是把芯片禁用，正确顺序只能靠解析文字里找）
            val correctPos = card.correctOrder.indexOf(idx)
            val misplaced = feedback != null && correctPos >= 0 && order != correctPos
            Surface(
                color = if (order >= 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = order >= 0, enabled = feedback == null) {
                        onChange(if (order >= 0) selected - idx else selected + idx)
                    }
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (order >= 0) {
                        Text("${order + 1}", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(option, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (misplaced) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "应为第 ${correctPos + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

/**
 * 匹配题：左列点一个、右列点一个，成一对。
 *
 * 为什么不能沿用 [SimpleOrdering]：那个组件产出的是「点击顺序」的下标序列，
 * 而匹配题的正确答案是 `matchPairs` 的**左→右对应关系**，两者语义不同。
 * 之前共用一套交互，导致匹配题拿不到 pairs，判题永远判错（真机已复现）。
 *
 * 约定（与内容包一致）：`options` 前一半是左项、后一半是右项。
 */
@Composable
private fun MatchingCard(
    card: Card,
    pairs: Map<Int, Int>,
    feedback: AnswerFeedback?,
    onChange: (Map<Int, Int>) -> Unit
) {
    val half = card.options.size / 2
    val lefts = card.options.take(half)
    val rights = card.options.drop(half)

    // 当前选中的左项（等待配右项）；右项也可先选，故两个方向都记一笔
    var pendingLeft by remember(card.cardId) { mutableStateOf<Int?>(null) }
    var pendingRight by remember(card.cardId) { mutableStateOf<Int?>(null) }

    val usedRights = pairs.values.toSet()

    // 反馈态：配错的左项下面标出它该连哪个右项
    fun correctionOf(left: Int): String? {
        if (feedback == null) return null
        val right = card.matchPairs.firstOrNull { it.getOrNull(0) == left }?.getOrNull(1) ?: return null
        if (pairs[left] == right) return null
        val label = rights.getOrNull(right - half) ?: return null
        return "正确 → $label"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "点左边一项、再点右边对应项，配成一对。已配 ${pairs.size} / $half",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // 左列
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lefts.forEachIndexed { i, label ->
                    val paired = pairs.containsKey(i)
                    val active = pendingLeft == i
                    MatchChip(
                        text = label,
                        paired = paired,
                        active = active,
                        pairedWith = pairs[i]?.let { r -> (r - half).let { rights.getOrNull(it) } },
                        correction = correctionOf(i),
                        enabled = feedback == null,
                        onClick = {
                            if (paired) {
                                // 取消已有配对
                                onChange(pairs - i)
                                pendingLeft = null
                            } else if (pendingRight != null) {
                                // 先点了右项：现在配左项
                                onChange(pairs + (i to pendingRight!!))
                                pendingRight = null
                            } else {
                                pendingLeft = if (pendingLeft == i) null else i
                            }
                        }
                    )
                }
            }
            // 右列
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rights.forEachIndexed { j, label ->
                    val idx = half + j
                    val paired = usedRights.contains(idx)
                    val active = pendingRight == idx
                    MatchChip(
                        text = label,
                        paired = paired,
                        active = active,
                        pairedWith = null,
                        enabled = feedback == null,
                        onClick = {
                            if (paired) {
                                // 解除占用这一右项的配对
                                val owner = pairs.entries.firstOrNull { it.value == idx }?.key
                                if (owner != null) onChange(pairs - owner)
                                pendingRight = null
                            } else if (pendingLeft != null) {
                                onChange(pairs + (pendingLeft!! to idx))
                                pendingLeft = null
                            } else {
                                pendingRight = if (pendingRight == idx) null else idx
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchChip(
    text: String,
    paired: Boolean,
    active: Boolean,
    pairedWith: String?,
    /** 反馈态下的更正提示（「正确 → 某某」）；不需要更正时为 null */
    correction: String? = null,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bg = when {
        active -> MaterialTheme.colorScheme.primary
        paired -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        active -> MaterialTheme.colorScheme.onPrimary
        paired -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = fg)
            if (pairedWith != null) {
                Text(
                    "→ $pairedWith",
                    style = MaterialTheme.typography.labelSmall,
                    color = fg
                )
            }
            if (correction != null) {
                Text(
                    correction,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun ErrorState(message: String, onExit: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onExit) { Text("返回") }
    }
}

@Composable
private fun CenterMessage(text: String, onExit: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        if (onExit != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onExit) { Text("返回") }
        }
    }
}

/** 题型中文标签。 */
private fun CardType.label(): String = when (this) {
    CardType.SINGLE_CHOICE -> "单选"
    CardType.MULTIPLE_CHOICE -> "多选"
    CardType.TRUE_FALSE -> "判断"
    CardType.FILL_BLANK -> "填空"
    CardType.MATCHING -> "匹配"
    CardType.ORDERING -> "排序"
    CardType.CODE_FILL -> "代码填空"
    CardType.CODE_OUTPUT -> "代码输出"
    CardType.SCENARIO -> "情景分析"
    CardType.CODE_IMPL -> "代码实现"
}

private fun Card.typeLabel(): String = type.label()
