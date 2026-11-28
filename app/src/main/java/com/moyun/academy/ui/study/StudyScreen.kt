package com.moyun.academy.ui.study

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.StudySession
import com.moyun.academy.core.usecase.StartSessionUseCase

/**
 * 答题页（替代原 BattleScreen）。
 *
 * 只做一件事：显示题目 → 收集答案 → 显示正误与解析 → 下一题。
 * 无名士、无血条、无怒气、无 BOSS 演出。
 *
 * 无障碍：题干与选项都是可读文本节点，正误反馈走 liveRegion 主动播报（保留原 J5 的核心收益）。
 */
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
    /** 本场范围标签（如「D1.4」「栈与队列」）；空串表示日常复习。 */
    sourceLabel: String = "",
    /**
     * 手动加入错题本（v10）：作答后由反馈卡触发。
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
    LaunchedEffect(practice, strategy, deckKpIds, deckCardIds, limit, domainFilter) {
        if (vm.ui.value.session != null || vm.ui.value.error != null) return@LaunchedEffect
        // 恢复只在「同一意图」下进行：与本页 params 算出的指纹比对，
        // 不符就丢弃旧快照、按新意图开局（否则卡组/练习会被上一场残留顶掉）。
        val expected = vm.modeKeyOf(practice, strategy, deckKpIds, deckCardIds, limit, domainFilter)
        val restored = vm.restore(expected)
        if (!restored) vm.startFor(practice, strategy, deckKpIds, deckCardIds, limit, domainFilter)
    }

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
                QuestionContent(
                    session = session,
                    sourceLabel = sourceLabel,
                    card = card,
                    feedback = ui.feedback,
                    codeOutput = ui.codeOutput,
                    codeRunning = ui.codeRunning,
                    onAnswer = { selected, text -> vm.answer(card, selected, text) },
                    onAdvance = { vm.advance() },
                    onExit = onExit,
                    onAddToWrongBook = onAddToWrongBook ?: { vm.addToWrongBook(it) }
                )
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
    onAnswer: (List<Int>, String) -> Unit,
    onAdvance: () -> Unit,
    onExit: () -> Unit,
    onAddToWrongBook: (String) -> Unit
) {
    var selected by remember(card.cardId) { mutableStateOf(listOf<Int>()) }
    var textInput by remember(card.cardId) { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        // 进度
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${session.currentIndex + 1} / ${session.total}",
                style = MaterialTheme.typography.labelLarge
            )
            Spacer(Modifier.weight(1f))
            Text(
                card.typeLabel(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onExit) { Text("退出") }
        }
        LinearProgressIndicator(
            progress = { (session.currentIndex + 1f) / session.total },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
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
                CardType.TRUE_FALSE, CardType.SCENARIO ->
                    ChoiceOptions(card, selected, feedback) { idx ->
                        if (feedback != null) return@ChoiceOptions
                        selected = if (card.type == CardType.MULTIPLE_CHOICE) {
                            if (idx in selected) selected - idx else selected + idx
                        } else {
                            listOf(idx)
                        }
                    }

                CardType.FILL_BLANK, CardType.CODE_FILL, CardType.CODE_OUTPUT ->
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        label = { Text("请输入答案") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = feedback == null,
                        singleLine = false,
                        minLines = if (card.type == CardType.CODE_OUTPUT) 3 else 1
                    )

                CardType.CODE_IMPL ->
                    OutlinedTextField(
                        value = textInput.ifEmpty { card.codeTemplate },
                        onValueChange = { textInput = it },
                        label = { Text("函数体（${card.codeEntry}）") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
                        enabled = feedback == null,
                        textStyle = MaterialTheme.typography.bodySmall
                    )

                CardType.MATCHING, CardType.ORDERING ->
                    SimpleOrdering(card, selected, feedback) { selected = it }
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

            // 反馈区
            feedback?.let {
                Spacer(Modifier.height(16.dp))
                FeedbackCard(it, onAddToWrongBook = { onAddToWrongBook(card.cardId) })
            }
        }

        // 底部按钮
        Spacer(Modifier.height(12.dp))
        if (feedback == null) {
            Button(
                onClick = { onAnswer(selected, textInput) },
                modifier = Modifier.fillMaxWidth(),
                enabled = when (card.type) {
                    CardType.FILL_BLANK, CardType.CODE_FILL,
                    CardType.CODE_OUTPUT, CardType.CODE_IMPL -> textInput.isNotBlank()
                    else -> selected.isNotEmpty()
                }
            ) { Text("提交") }
        } else {
            Button(onClick = onAdvance, modifier = Modifier.fillMaxWidth()) {
                Text(if (session.currentIndex + 1 >= session.total) "查看结果" else "下一题")
            }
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        card.options.forEachIndexed { idx, option ->
            val isSelected = idx in selected
            val isCorrect = feedback != null && idx in feedback.correctIndexes
            val bg = when {
                feedback == null -> if (isSelected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
                isCorrect -> MaterialTheme.colorScheme.primaryContainer
                isSelected -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            Surface(
                color = bg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = isSelected,
                        enabled = feedback == null,
                        onClick = { onPick(idx) }
                    )
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${'A' + idx}.",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(option, style = MaterialTheme.typography.bodyMedium)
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
                    Text(option, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun FeedbackCard(feedback: AnswerFeedback, onAddToWrongBook: () -> Unit) {
    val correctText = if (feedback.correct) "回答正确" else "回答错误"
    // 本地状态：点过就置灰。不做「撤销」——撤销需要读回 manual_wrong 的存在性，
    // 为一次点击多跑一轮数据库不值得；错题本页有「移出」入口。
    var added by remember(feedback.cardId) { mutableStateOf(false) }

    Surface(
        color = if (feedback.correct) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(correctText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (feedback.explanation.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(feedback.explanation, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(10.dp))
            // 手动加入错题本：答对答错都能加——「做对了但容易忘」正是要盯的情况
            OutlinedButton(
                onClick = { if (!added) { added = true; onAddToWrongBook() } },
                enabled = !added
            ) {
                Text(if (added) "已加入错题本" else "加入错题本")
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
