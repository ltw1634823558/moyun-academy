package com.moyun.academy.ui.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.SessionStore
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.domain.AnswerEvaluator
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.StudySession
import com.moyun.academy.core.model.StudyResult
import com.moyun.academy.core.usecase.SettleSessionUseCase
import com.moyun.academy.core.usecase.StartSessionUseCase
import com.moyun.academy.core.usecase.SubmitAnswerUseCase
import com.moyun.academy.core.usecase.WrongBookUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 答题反馈（用于选项高亮与正误提示）。 */
data class AnswerFeedback(
    val cardId: String,
    val correct: Boolean,
    val correctIndexes: List<Int>,
    val explanation: String,
    val selected: List<Int>
)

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
        selected = emptyList()
    )
}

/** 结算数据（携带回炉结果，供结算页展示）。 */
data class SettleUi(
    val result: StudyResult,
    val practice: Boolean,
    val remediatedTitles: List<String> = emptyList()
)

data class StudyUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val session: StudySession? = null,
    val feedback: AnswerFeedback? = null,
    val settle: SettleUi? = null,
    /** 代码题试运行输出（C10）。 */
    val codeOutput: List<String> = emptyList(),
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
    private val submitAnswer: SubmitAnswerUseCase,
    private val settleSession: SettleSessionUseCase,
    private val sessionStore: SessionStore,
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

    private fun fingerprintOf(params: StartSessionUseCase.Params): String = buildString {
        append(params.strategy.name)
        append('|').append(if (params.practice) 1 else 0)
        append('|').append(params.limit)
        append('|').append(params.domainFilter?.name ?: "-")
        append('|').append(params.deckKpIds.sorted().joinToString(","))
        append('|').append(params.deckCardIds.sorted().joinToString(","))
    }

    /**
     * 供界面侧计算「当前页面的意图指纹」，与 [start] 里保存的算法必须逐字节一致。
     *
     * 两侧各算一遍而不是把串从 UI 传进来：UI 只知道自己的 params，
     * ViewModel 只在开局时才算得出完整 [StartSessionUseCase.Params]。
     */
    fun modeKeyOf(
        practice: Boolean,
        strategy: StartSessionUseCase.PickStrategy,
        deckKpIds: List<String> = emptyList(),
        deckCardIds: List<String> = emptyList(),
        limit: Int = 5,
        domainFilter: com.moyun.academy.core.model.Domain? = null
    ): String = fingerprintOf(
        StartSessionUseCase.Params(
            limit = limit,
            strategy = strategy,
            deckKpIds = deckKpIds,
            deckCardIds = deckCardIds,
            practice = practice,
            domainFilter = domainFilter
        )
    )

    /** 启动一次日常复习（SRS 到期优先 + 补练）。 */
    fun startDaily(limit: Int = 5) = start(StartSessionUseCase.Params(limit = limit))

    /** 启动专项练习（练习局不落库）。 */
    fun startPractice(
        strategy: StartSessionUseCase.PickStrategy,
        limit: Int = 5,
        domain: com.moyun.academy.core.model.Domain? = null,
        type: CardType? = null
    ) = start(
        StartSessionUseCase.Params(
            limit = limit,
            strategy = strategy,
            domainFilter = domain,
            typeFilter = type,
            practice = true
        )
    )

    /** 启动自选卡组（默认自测，不落库）。 */
    fun startDeck(
        deckKpIds: List<String>,
        deckCardIds: List<String> = emptyList(),
        practice: Boolean = true,
        limit: Int = 5
    ) = start(
        StartSessionUseCase.Params(
            limit = limit,
            strategy = StartSessionUseCase.PickStrategy.DECK,
            deckKpIds = deckKpIds,
            deckCardIds = deckCardIds,
            practice = practice
        )
    )

    /**
     * 按策略开局（答题页唯一入口）。
     *
     * 练习类策略（WEAK_KP / BY_TYPE / NEMESIS）固定 practice=true：自测不写 SRS；
     * DECK 由调用方显式决定是否计入复习；SRS_DUE 恒为真实复习。
     */
    fun startFor(
        practice: Boolean,
        strategy: StartSessionUseCase.PickStrategy,
        deckKpIds: List<String> = emptyList(),
        deckCardIds: List<String> = emptyList(),
        limit: Int = 5,
        domainFilter: com.moyun.academy.core.model.Domain? = null
    ) {
        val params = StartSessionUseCase.Params(
            limit = limit,
            strategy = strategy,
            deckKpIds = deckKpIds,
            deckCardIds = deckCardIds,
            practice = practice,
            domainFilter = domainFilter
        )
        start(params)
    }

    /** 错误页返回后重新开一局。 */
    private fun start(params: StartSessionUseCase.Params) {
        viewModelScope.launch {
            _ui.value = StudyUiState(loading = true)
            modeKey = fingerprintOf(params)
            startSession(params)
                .onSuccess { session ->
                    cardStartAt = System.currentTimeMillis()
                    sessionStore.save(session, modeKey)
                    _ui.value = StudyUiState(loading = false, session = session)
                }
                .onFailure { e ->
                    _ui.value = StudyUiState(loading = false, error = e.message ?: "开局失败")
                }
        }
    }

    /**
     * 退出重进：尝试恢复上次未完成的会话。
     *
     * 恢复 RESOLVE 态必须把 feedback 一起还原：界面靠 `feedback == null` 决定
     * 底部按钮是「提交」还是「下一题」。本题已答过（phase=RESOLVE）却给 null
     * feedback，界面会显示「提交」，而 [answer] 首行就因 phase 不符直接 return——
     * 用户点多少次都没反应（真机上就是这个表现）。
     * 历史答案在 session.logs 里，缺的解析文本用当前卡的 explanation 补。
     */
    fun restore(expectedModeKey: String = ""): Boolean {
        val restored = sessionStore.load() ?: return false
        // 意图不符 → 丢弃旧快照，让调用方按用户此刻的意图重新开局。
        // 旧快照（空 modeKey）只在调用方也没指定意图时才会被接受，保持向后兼容。
        if (restored.modeKey != expectedModeKey) {
            sessionStore.clear()
            return false
        }
        cardStartAt = System.currentTimeMillis()
        modeKey = restored.modeKey
        val state = restored.state
        _ui.value = StudyUiState(
            loading = false,
            session = state,
            feedback = feedbackForRestored(state)
        )
        return true
    }

    /**
     * 提交本题作答。
     *
     * 判分统一走 [AnswerEvaluator]：此前这里有一份独立实现的 `when (card.type)` 简化分支，
     * 与引擎规则并存且结论不同（匹配/排序永远判错、情景题点一下就得分、
     * 填空题不识别斜杠分隔的多写法）。规则只有一份，才不会出现「引擎说对、界面说错」。
     *
     * @param selected 选择/判断题的选项下标；匹配/排序题为 UI 组装的点击序列
     * @param pairs    匹配题：左下标 → 右下标
     * @param order    排序题：点击出来的顺序
     */
    fun answer(
        card: Card,
        selected: List<Int>,
        text: String = "",
        pairs: Map<Int, Int> = emptyMap(),
        order: List<Int> = emptyList()
    ) {
        val state = _ui.value.session ?: return
        if (state.phase != StudySession.Phase.QUESTION_SHOW) return

        // C10 代码实现：答案靠真实运行判定，不能走文本比对（抄参考答案不能算过）。
        // 交给沙箱后经 judgeCodeImpl 回调再落库，故这里提前返回。
        if (card.type == CardType.CODE_IMPL) {
            val code = text.ifBlank { card.codeTemplate }
            judgeCodeImpl(card, code) { passed, summary ->
                commitAnswer(card, passed, text, selected, summary)
            }
            return
        }

        val response = AnswerEvaluator.Response(
            selected = selected.toSet(),
            text = text,
            pairs = pairs,
            order = order
        )
        val verdict = AnswerEvaluator.evaluate(card, response)
        commitAnswer(card, verdict.correct, text, selected, verdict.correctText)
    }

    /**
     * 判分结论落库 + 生成反馈（选择题与 C10 共用）。
     *
     * 抽出来的原因：C10 的结论是异步拿到的（要等沙箱跑完），
     * 落库逻辑必须只有一份，否则两条路径迟早会出现「结算数和反馈不一致」。
     */
    private fun commitAnswer(
        card: Card,
        correct: Boolean,
        text: String,
        selected: List<Int>,
        extraNote: String = ""
    ) {
        val state = _ui.value.session ?: return
        val costMs = System.currentTimeMillis() - cardStartAt
        val next = submitAnswer(state, SubmitAnswerUseCase.Answer(card.cardId, correct, costMs))
        sessionStore.save(next, modeKey)
        // C10 的说明文案由判题结果给出（通过 x/y 用例 / 超时 / 沙箱不可用），
        // 卡片自带的 explanation 通常只是题目背景，补在后面。
        val explanation = if (extraNote.isNotBlank() && card.type == CardType.CODE_IMPL) {
            extraNote
        } else {
            card.explanation
        }
        _ui.value = _ui.value.copy(
            session = next,
            feedback = AnswerFeedback(
                cardId = card.cardId,
                correct = correct,
                // 文本类题型没有「正确选项下标」这回事（答案就是一段参考文本），
                // 硬塞 correctOptionIndexes 会让反馈卡把整段答案标成选中项。
                correctIndexes = if (AnswerEvaluator.needsTextInput(card.type)) {
                    emptyList()
                } else {
                    card.correctOptionIndexes
                },
                explanation = explanation,
                selected = selected
            )
        )
    }

    /** 进入下一题；最后一题则结算。 */
    fun advance() {
        val state = _ui.value.session ?: return
        val next = submitAnswer(state)
        sessionStore.save(next, modeKey)
        _ui.value = _ui.value.copy(session = next, feedback = null, codeOutput = emptyList())
        if (next.isFinished) settle()
    }

    /** 结算：写 SRS / 战绩 / 掌握度 / 回炉。练习局自动跳过落库。 */
    private fun settle() {
        val state = _ui.value.session ?: return
        viewModelScope.launch {
            val outcome = runCatching { settleSession(SettleSessionUseCase.Params(state)) }.getOrNull()
            sessionStore.clear()
            refresh.notifyChanged()
            _ui.value = _ui.value.copy(
                settle = SettleUi(
                    result = state.toResult(),
                    practice = state.practice,
                    remediatedTitles = outcome?.remediated?.groups?.map { it.kpTitle }.orEmpty()
                )
            )
        }
    }

    /**
     * 手动加入错题本（v10）。
     *
     * 落地在 ViewModel 而不是导航层：写入要 notifyChanged，错题本页才会跟着刷新；
     * 这个信号已经在 ViewModel 里用过（结算后刷新），在这里用同一套。
     */
    fun addToWrongBook(cardId: String) {
        viewModelScope.launch { runCatching { wrongBook.add(cardId) } }
    }

    /** 放弃本场（不结算）。 */
    fun abandon() {
        sessionStore.clear()
        _ui.value = StudyUiState(loading = false, error = "已退出本场")
    }

    /** 代码题试运行结果回填。 */
    fun setCodeOutput(lines: List<String>, running: Boolean = false) {
        _ui.value = _ui.value.copy(codeOutput = lines, codeRunning = running)
    }

    /**
     * C10：跑用户写的代码，把逐条用例结果回填到 [StudyUiState.codeOutput]。
     *
     * 只负责「试运行给人看」，不在这里判分——判分由 [judgeCodeImpl] 在提交时做，
     * 两者共用同一套用例，但试运行不该因为失败就扣分（学习允许试错）。
     */
    fun runCode(card: Card, code: String) {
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
            val lines = buildList {
                add(result.summary)
                result.cases.forEach { c ->
                    add((if (c.passed) "✓ " else "✗ ") + c.name + "  实际：" + c.actual)
                }
            }
            setCodeOutput(lines, running = false)
        }
    }

    /**
     * C10 提交：真实运行判分，并把结论交给会话状态机。
     *
     * 降级原则（见 CodeJudgeResult.Status 注释）：
     * - OK        → 全通过才算对
     * - TIMEOUT   → 你的代码有问题，判错，不允许自评绕过
     * - UNAVAILABLE → 沙箱起不来，明确告知「本题不计分」，**不静默判错**
     */
    fun judgeCodeImpl(card: Card, code: String, onVerdict: (Boolean, String) -> Unit) {
        if (card.codeTests.isEmpty()) {
            onVerdict(false, "这道题没有判题用例，无法判定")
            return
        }
        viewModelScope.launch {
            _ui.value = _ui.value.copy(codeRunning = true)
            val result = runCatching {
                codeJudge.judge(code, card.codeEntry, card.codeTests)
            }.getOrElse {
                com.moyun.academy.core.domain.CodeJudgeResult.unavailable(
                    "判题沙箱启动失败：${it.message ?: it.javaClass.simpleName}"
                )
            }
            _ui.value = _ui.value.copy(codeRunning = false)
            when (result.status) {
                com.moyun.academy.core.domain.CodeJudgeResult.Status.OK ->
                    onVerdict(result.allPassed, result.summary)
                com.moyun.academy.core.domain.CodeJudgeResult.Status.TIMEOUT ->
                    onVerdict(false, result.summary)
                com.moyun.academy.core.domain.CodeJudgeResult.Status.UNAVAILABLE ->
                    onVerdict(false, "无法运行判题（${result.message}），本题不计分，换下一题继续")
            }
        }
    }
}

