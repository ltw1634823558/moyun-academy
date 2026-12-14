package com.moyun.academy.ui.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.SessionStore
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.domain.AnswerEvaluator
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.SavedAnswer
import com.moyun.academy.core.model.StudySession
import com.moyun.academy.core.model.StudyResult
import com.moyun.academy.core.usecase.SettleSessionUseCase
import com.moyun.academy.core.usecase.StartSessionUseCase
import com.moyun.academy.core.domain.SessionNavigator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.moyun.academy.core.usecase.WrongBookUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.moyun.academy.core.domain.CodeJudgeResult
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

/** 答题反馈（用于选项高亮与正误提示）。 */
data class AnswerFeedback(
    val cardId: String,
    val correct: Boolean,
    val correctIndexes: List<Int>,
    val explanation: String,
    val selected: List<Int>,
    /**
     * 参考答案的可读文本。选择题为空串（正确项直接在选项上高亮）；
     * 文本 / 匹配 / 排序 / 代码题必须给出——内容库里 154 道文本题有 45 道的解析并不包含参考答案，
     * 旧反馈卡只显示解析，答错后无处可看正确答案。
     */
    val referenceAnswer: String = "",
    /** 用户本题的原始作答：恢复会话时据此还原选项 / 输入 / 配对，不然重建后一片空白。 */
    val answer: SavedAnswer? = null
)

/**
 * 反馈卡上的「参考答案」文本。
 *
 * 文本类题的 `options[0]` 就是参考答案（多个可接受写法用 `/`、`、` 分隔）；
 * C10 代码实现的 `options[0]` 是参考实现；匹配 / 排序用可读的对应关系 / 顺序。
 */
internal fun referenceAnswerOf(card: Card): String = when (card.type) {
    CardType.SINGLE_CHOICE, CardType.MULTIPLE_CHOICE, CardType.TRUE_FALSE -> ""
    CardType.MATCHING -> AnswerEvaluator.matchingTextOf(card)
    CardType.ORDERING -> AnswerEvaluator.orderingTextOf(card)
    else -> card.options.firstOrNull().orEmpty()
}

/**
 * 从恢复的会话推导出「本题已答、等待进入下一题」时应有的反馈态。
 *
 * 抽成纯函数是为了能 JVM 单测：这条规则曾经错得很隐蔽——界面靠
 * `feedback == null` 决定底部按钮显示「提交」还是「下一题」，而恢复
 * RESOLVE 态时忘了还原 feedback，于是按钮显示"提交"却永远点不动
 * （answer() 首行因 phase 不符直接 return）。真机上表现为"提交按钮失效"。
 *
 * @return phase=RESOLVE 且能对上当前卡的历史作答时返回反馈；否则 null。
 */
internal fun feedbackForRestored(state: StudySession): AnswerFeedback? {
    if (state.phase != StudySession.Phase.RESOLVE) return null
    val card = state.currentCard ?: return null
    val log = state.logs.lastOrNull() ?: return null
    if (log.cardId != card.cardId) return null
    return AnswerFeedback(
        cardId = card.cardId,
        correct = log.correct,
        correctIndexes = card.correctOptionIndexes,
        explanation = card.explanation,
        // 旧快照没有保存原始作答：按「无痕迹」处理，不伪造
        selected = state.lastAnswer?.selected.orEmpty(),
        referenceAnswer = referenceAnswerOf(card),
        answer = state.lastAnswer
    )
}

/** 结算页逐题回看用的一条明细（只带展示需要的文本，不带代码模板与用例）。 */
@Serializable
data class QuestionReview(
    val cardId: String,
    val typeLabel: String,
    val question: String,
    val correct: Boolean,
    val referenceAnswer: String,
    val explanation: String,
    val submitted: String = ""
)

/** 结算数据（携带回炉结果与逐题明细，供结算页展示）。 */
@Serializable
data class SettleUi(
    val result: StudyResult,
    val practice: Boolean,
    val remediatedTitles: List<String> = emptyList(),
    /** 写库失败时的提示；null = 已成功落库。 */
    val error: String? = null,
    /** 逐题明细（题干 / 参考答案 / 解析），供结算页点开回看。旧版本没有该字段 → 空列表。 */
    val reviews: List<QuestionReview> = emptyList()
)

data class StudyUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val session: StudySession? = null,
    val settle: SettleUi? = null,
    /** 代码题试运行输出（C10）。 */
    val codeOutput: List<String> = emptyList(),
    val message: String? = null,
    val busy: Boolean = false,
    val codeRunning: Boolean = false
)

/**
 * 答题页 ViewModel（替代原 BattleViewModel）。
 *
 * 与原版差异：不再有名士编队、怒气、绝杀、BOSS 演出；只负责
 * 取题 → 判分 → 显示反馈 → 下一题 → 结算落库。
 */
@HiltViewModel
class StudyViewModel @Inject constructor(
    private val startSession: StartSessionUseCase,
    private val settleSession: SettleSessionUseCase,
    private val sessionStore: SessionStore,
    private val bootstrap: com.moyun.academy.core.data.BootstrapState,
    private val refresh: DataRefreshSignal,
    private val wrongBook: WrongBookUseCase,
    /** C10 代码实现题：结论只能由真实运行给出（此前沙箱零调用，代码题恒判错）。 */
    private val codeJudge: com.moyun.academy.core.domain.CodeJudge
) : ViewModel() {

    private val _ui = MutableStateFlow(StudyUiState())
    val ui: StateFlow<StudyUiState> = _ui.asStateFlow()

    private var cardStartAt: Long = System.currentTimeMillis()

    /**
     * 当前会话的意图指纹（策略 + 范围 + 题量 + 练习标记）。
     *
     * 用于回答「这条持久化会话还是用户此刻要的那一场吗」。没有它时，
     * 退出日常复习后再点「卡组/专项练习」，[restore] 会把旧快照顶上来——
     * 用户点的是新入口，拿到的却是上一场没打完的题（真机走查坐实：
     * 讲解页开了鸭子类型 6 题局未做完，进卡组点「开始」出的仍是鸭子类型）。
     */
    private var modeKey: String = ""

    private val writes = Mutex()
    private var saveJob: Job? = null

    private fun fingerprintOf(params: StartSessionUseCase.Params): String = buildString {
        append(params.strategy.name)
        append('|').append(if (params.practice) 1 else 0)
        append('|').append(params.limit)
        append('|').append(params.domainFilter?.name ?: "-")
        append('|').append(params.typeFilter?.name ?: "-")
        append('|').append(params.deckKpIds.sorted().joinToString(","))
        append('|').append(params.deckCardIds.sorted().joinToString(","))
    }

    fun startFor(
        practice: Boolean,
        strategy: StartSessionUseCase.PickStrategy,
        deckKpIds: List<String> = emptyList(),
        deckCardIds: List<String> = emptyList(),
        limit: Int = 5,
        domainFilter: com.moyun.academy.core.model.Domain? = null,
        typeFilter: CardType? = null
    ) {
        val params = StartSessionUseCase.Params(
            limit = limit,
            strategy = strategy,
            deckKpIds = deckKpIds,
            deckCardIds = deckCardIds,
            practice = practice,
            typeFilter = typeFilter,
            domainFilter = domainFilter
        )
        modeKey = fingerprintOf(params)
        launchChecked {
            bootstrap.ready.first { it }
            val old = sessionStore.load()
            val restored = old?.takeIf { it.modeKey == modeKey || it.state.isFinished }
            val state = if (restored != null) {
                modeKey = restored.modeKey
                restored.state
            } else {
                val generation = sessionStore.generation()
                val fresh = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    startSession(params).getOrThrow().copy(generation = generation)
                }
                sessionStore.save(fresh, modeKey)
                fresh
            }
            cardStartAt = System.currentTimeMillis()
            _ui.value = StudyUiState(loading = false, session = state)
            if (state.isFinished) settle(state)
        }
    }

    private fun launchChecked(block: suspend () -> Unit) {
        if (_ui.value.busy || _ui.value.settle != null) return
        _ui.value = _ui.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.message ?: "操作失败，请重试"
                _ui.value = if (_ui.value.session == null) StudyUiState(loading = false, error = message)
                else _ui.value.copy(message = message)
            } finally {
                _ui.value = _ui.value.copy(busy = false)
            }
        }
    }

    fun edit(card: Card, answer: SavedAnswer) {
        val s = _ui.value.session ?: return
        if (s.isFinished || s.currentCard != card || _ui.value.busy || _ui.value.codeRunning) return
        val now = System.currentTimeMillis()
        val next = SessionNavigator.edit(s, answer, now - cardStartAt, now)
        cardStartAt = now
        _ui.value = _ui.value.copy(session = next, message = null, codeOutput = emptyList())
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(250)
            try {
                writes.withLock { sessionStore.save(next, modeKey) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(message = "草稿未保存 · ${e.message}")
            }
        }
    }

    private suspend fun persist(s: StudySession) {
        saveJob?.cancel()
        writes.withLock { sessionStore.save(s, modeKey) }
    }

    fun exit(onExit: () -> Unit) = launchChecked {
        _ui.value.session?.let { persist(it) }
        onExit()
    }

    fun navigate(card: Card, forward: Boolean) {
        val state = _ui.value.session ?: return
        if (state.currentCard != card || _ui.value.codeRunning) return
        launchChecked {
            if (state.isFinished) {
                settle(state)
                return@launchChecked
            }
            val last = state.currentIndex == state.cards.lastIndex
            if (last && forward) {
                val missing = SessionNavigator.unanswered(state)
                if (missing >= 0) {
                    val next = state.copy(currentIndex = missing)
                    persist(next)
                    cardStartAt = System.currentTimeMillis()
                    _ui.value = _ui.value.copy(session = next, message = "请完成第 ${missing + 1} 题", codeOutput = emptyList())
                    return@launchChecked
                }
                persist(state)
                val final = SessionNavigator.finish(state, codeJudge)
                persist(final)
                _ui.value = _ui.value.copy(session = final)
                settle(final)
            } else {
                val next = SessionNavigator.move(state, if (forward) 1 else -1)
                persist(next)
                cardStartAt = System.currentTimeMillis()
                _ui.value = _ui.value.copy(session = next, codeOutput = emptyList())
            }
        }
    }

    private suspend fun settle(state: StudySession) {
        _ui.value = _ui.value.copy(busy = true)
        val outcome = settleSession(SettleSessionUseCase.Params(state))
        refresh.notifyChanged()
        _ui.value = _ui.value.copy(settle = SettleUi(
            result = state.toResult(),
            practice = state.practice,
            remediatedTitles = outcome.remediated.groups.map { it.kpTitle },
            reviews = reviewsOf(state)
        ))
    }

    /** 结算页逐题回看的数据：题干 / 参考答案 / 解析都取自会话里的卡，不回表。 */
    private fun reviewsOf(state: StudySession): List<QuestionReview> {
        val byId = state.cards.associateBy { it.cardId }
        return state.logs.map { log ->
            val card = byId[log.cardId]
            QuestionReview(
                cardId = log.cardId,
                typeLabel = AnswerEvaluator.typeLabel(card?.type ?: CardType.SINGLE_CHOICE),
                question = card?.question.orEmpty(),
                correct = log.correct,
                referenceAnswer = card?.let { referenceAnswerOf(it).ifBlank { AnswerEvaluator.correctTextOf(it) } }.orEmpty(),
                explanation = card?.explanation.orEmpty(),
                submitted = if (card == null) "" else state.drafts[log.cardId]?.answer?.let { a ->
                    when (card.type) {
                        CardType.MATCHING -> a.pairs.toSortedMap().entries.joinToString("；") { (i, j) ->
                            "${card.options.getOrNull(i).orEmpty()} → ${card.options.getOrNull(j).orEmpty()}"
                        }
                        CardType.ORDERING -> a.order.mapNotNull(card.options::getOrNull).joinToString(" → ")
                        CardType.SINGLE_CHOICE, CardType.TRUE_FALSE, CardType.MULTIPLE_CHOICE ->
                            a.selected.mapNotNull(card.options::getOrNull).joinToString(" / ")
                        else -> a.text.take(500)
                    }
                }.orEmpty()
            )
        }
    }

    fun addToWrongBook(cardId: String) = launchChecked {
        wrongBook.add(cardId)
        _ui.value = _ui.value.copy(message = "已加入错题本")
    }

    /** 代码题试运行结果回填。 */
    fun setCodeOutput(lines: List<String>, running: Boolean = false) {
        _ui.value = _ui.value.copy(codeOutput = lines, codeRunning = running)
    }

    /**
     * C10：跑用户写的代码，把逐条用例结果回填到 [StudyUiState.codeOutput]。
     *
     * 试运行用于查看输出，最终成绩由 [SessionNavigator.finish] 计算，
     * 两者共用同一套用例，但试运行不该因为失败就扣分（学习允许试错）。
     */
    fun runCode(card: Card, code: String) {
        if (_ui.value.busy || _ui.value.codeRunning) return
        if (card.codeTests.isEmpty()) {
            setCodeOutput(listOf("这道题没有判题用例，无法运行"))
            return
        }
        viewModelScope.launch {
            setCodeOutput(listOf("运行中…"), running = true)
            val result = runCatching {
                codeJudge.judge(code, card.codeEntry, card.codeTests)
            }.getOrElse {
                com.moyun.academy.core.domain.CodeJudgeResult.unavailable(
                    "判题沙箱启动失败：${it.message ?: it.javaClass.simpleName}"
                )
            }
            setCodeOutput(resultLines(result), running = false)
        }
    }

    /** 判题结果 → 代码输出区的文本行（试运行与提交共用，两处看到的内容一致）。 */
    private fun resultLines(result: CodeJudgeResult): List<String> = buildList {
        add(result.summary)
        result.cases.forEach { c ->
            add((if (c.passed) "✓ " else "✗ ") + c.name + "  实际：" + c.actual)
        }
    }

}
