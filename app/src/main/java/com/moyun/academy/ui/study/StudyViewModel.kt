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
import com.moyun.academy.core.usecase.SubmitAnswerUseCase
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
    val explanation: String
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

    /** 结算只允许跑一次（双击「查看结果」/恢复重试都不能重复写库）。 */
    private var settling: Boolean = false

    private fun fingerprintOf(params: StartSessionUseCase.Params): String = buildString {
        append(params.strategy.name)
        append('|').append(if (params.practice) 1 else 0)
        append('|').append(params.limit)
        append('|').append(params.domainFilter?.name ?: "-")
        append('|').append(params.typeFilter?.name ?: "-")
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
        domainFilter: com.moyun.academy.core.model.Domain? = null,
        typeFilter: CardType? = null
    ): String = fingerprintOf(
        StartSessionUseCase.Params(
            limit = limit,
            strategy = strategy,
            deckKpIds = deckKpIds,
            deckCardIds = deckCardIds,
            practice = practice,
            typeFilter = typeFilter,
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
        // 上次结算写库失败时快照会被保留（见 settle()）：恢复后立刻重试，
        // 事务保证「全写或全不写」，重试不会产生重复记录。
        if (state.isFinished) settle()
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
            // 判题是异步的：跑的时候再点提交会重复执行，且迟到的回调可能落到下一题上
            if (_ui.value.codeRunning) return
            val code = text.ifBlank { card.codeTemplate }
            val saved = SavedAnswer(selected = selected, text = text, pairs = pairs, order = order)
            judgeCodeImpl(card, code) { result ->
                when (result.status) {
                    // 沙箱不可用 = 无法判定，既不记对也不记错（旧实现按答错落库：
                    // SRS 打回 1 天、lapses+1、进错题本，而题根本没答）
                    CodeJudgeResult.Status.UNAVAILABLE -> skipUnavailable(card, result.summary)
                    else -> {
                        // 提交也要回填逐用例结果：没先点「试运行」就提交时，
                        // 这是唯一能看到「哪条用例失败、实际返回什么」的地方（提交后试运行按钮已禁用）。
                        setCodeOutput(resultLines(result))
                        commitAnswer(card, result.allPassed, text, selected, result.summary, saved)
                    }
                }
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
        commitAnswer(
            card, verdict.correct, text, selected, verdict.correctText,
            SavedAnswer(selected = selected, text = text, pairs = pairs, order = order)
        )
    }

    /**
     * 判分结论落库 + 生成反馈（选择题与 C10 共用）。
     *
     * 抽出来的原因：C10 的结论是异步拿到的（要等沙箱跑完），
     * 落库逻辑必须只有一份，否则两条路径迟早会出现「结算数和反馈不一致」。
     *
     * @param saved 用户本题的原始作答，写进会话快照以便重建后还原
     */
    private fun commitAnswer(
        card: Card,
        correct: Boolean,
        text: String,
        selected: List<Int>,
        extraNote: String = "",
        saved: SavedAnswer? = null
    ) {
        val state = _ui.value.session ?: return
        // 迟到的异步判题回调：phase 或当前题已变就丢弃，否则会把旧题的反馈贴到新题上
        if (state.phase != StudySession.Phase.QUESTION_SHOW) return
        if (state.currentCard?.cardId != card.cardId) return
        val costMs = System.currentTimeMillis() - cardStartAt
        val next = submitAnswer(
            state,
            SubmitAnswerUseCase.Answer(card.cardId, correct, costMs, saved)
        )
        sessionStore.save(next, modeKey)
        // C10 的判题结论（通过 x/y 用例 / 超时 / 沙箱不可用）放最前面，卡片自带的 explanation 紧随其后：
        // 只显示「通过 2/5 个用例」等于没解释。其余题型直接用卡片解析。
        val explanation = if (extraNote.isNotBlank() && card.type == CardType.CODE_IMPL) {
            extraNote + "\n\n" + card.explanation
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
                selected = selected,
                referenceAnswer = referenceAnswerOf(card),
                answer = saved
            )
        )
    }

    /** 进入下一题；最后一题则结算。 */
    fun advance() {
        val state = _ui.value.session ?: return
        val next = submitAnswer(state)
        sessionStore.save(next, modeKey)
        // 计时起点必须跟着换题重置，否则第 2 题起 costMs 是从开局累计的时长
        cardStartAt = System.currentTimeMillis()
        _ui.value = _ui.value.copy(session = next, feedback = null, codeOutput = emptyList())
        if (next.isFinished) settle()
    }

    /** 结算：复习局写 SRS / 战绩 / 掌握度 / 回炉；练习局写作战与掌握度、不动排期。 */
    private fun settle() {
        val state = _ui.value.session ?: return
        if (settling) return
        settling = true
        viewModelScope.launch {
            val outcome = runCatching { settleSession(SettleSessionUseCase.Params(state)) }
            if (outcome.isSuccess) {
                // 只有真正落库成功才清快照：失败时保留快照，下次进入答题页会重试（见 restore）
                sessionStore.clear()
                refresh.notifyChanged()
                _ui.value = _ui.value.copy(
                    settle = SettleUi(
                        result = state.toResult(),
                        practice = state.practice,
                        remediatedTitles = outcome.getOrNull()?.remediated?.groups?.map { it.kpTitle }.orEmpty(),
                        reviews = reviewsOf(state)
                    )
                )
            } else {
                // 旧实现把异常吞成「无回炉」，用户看到正常结算页却什么都没写
                val e = outcome.exceptionOrNull()
                _ui.value = _ui.value.copy(
                    settle = SettleUi(
                        result = state.toResult(),
                        practice = state.practice,
                        error = "本场结算写入失败：" +
                            (e?.message ?: e?.javaClass?.simpleName ?: "未知错误") +
                            "。数据未落库，可退出后重新进入本场重试。",
                        reviews = reviewsOf(state)
                    )
                )
            }
        }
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
                referenceAnswer = card?.let(::referenceAnswerOf).orEmpty(),
                explanation = card?.explanation.orEmpty()
            )
        }
    }

    /**
     * 判题沙箱不可用：跳过本题（不计对错、不写库），只把原因提示在代码输出区。
     * 这样 SRS / 掌握度 / 错题本 / 统计都不会把「没答的题」记成「答错」。
     */
    private fun skipUnavailable(card: Card, reason: String) {
        val state = _ui.value.session ?: return
        if (state.phase != StudySession.Phase.QUESTION_SHOW) return
        if (state.currentCard?.cardId != card.cardId) return
        val next = submitAnswer.skip(state)
        sessionStore.save(next, modeKey)
        // 跳过后换到了下一题，计时起点要跟着重置
        cardStartAt = System.currentTimeMillis()
        _ui.value = _ui.value.copy(
            session = next,
            feedback = null,
            codeRunning = false,
            codeOutput = listOf(reason + "（本题不计分，已跳过）")
        )
        if (next.isFinished) settle()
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

    /**
     * C10 提交：真实运行判分，并把结论交给会话状态机。
     *
     * 降级原则（见 CodeJudgeResult.Status 注释）：
     * - OK        → 全通过才算对
     * - TIMEOUT   → 你的代码有问题，判错，不允许自评绕过
     * - UNAVAILABLE → 沙箱起不来，明确告知「本题不计分」，**不静默判错**
     */
    fun judgeCodeImpl(card: Card, code: String, onVerdict: (CodeJudgeResult) -> Unit) {
        if (card.codeTests.isEmpty()) {
            onVerdict(CodeJudgeResult.unavailable("这道题没有判题用例，无法判定"))
            return
        }
        viewModelScope.launch {
            _ui.value = _ui.value.copy(codeRunning = true)
            val result = runCatching {
                codeJudge.judge(code, card.codeEntry, card.codeTests)
            }.getOrElse {
                CodeJudgeResult.unavailable(
                    "判题沙箱启动失败：${it.message ?: it.javaClass.simpleName}"
                )
            }
            _ui.value = _ui.value.copy(codeRunning = false)
            onVerdict(result)
        }
    }
}

