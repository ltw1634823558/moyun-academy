package com.moyun.academy.ui.battle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.ai.AiResult
import com.moyun.academy.core.data.BattleStateStore
import com.moyun.academy.core.data.TeamStore
import com.moyun.academy.core.domain.AnswerEvaluator
import com.moyun.academy.core.domain.AnswerFlow
import com.moyun.academy.core.domain.BattleEngine
import com.moyun.academy.core.domain.CodeJudge
import com.moyun.academy.core.domain.CodeJudgeResult
import com.moyun.academy.core.domain.DomainQuest
import com.moyun.academy.core.model.*
import com.moyun.academy.core.usecase.AchievementService
import com.moyun.academy.core.usecase.AiGateway
import com.moyun.academy.core.usecase.DailyQuestService
import com.moyun.academy.core.usecase.JudgeAnswerUseCase
import com.moyun.academy.core.usecase.SettleBattleUseCase
import com.moyun.academy.core.usecase.StartBattleUseCase
import com.moyun.academy.core.usecase.SubmitAnswerUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 战斗页 UI 状态。P3 起支持多选/判断/填空，故用集合与文本双通道承载作答。 */
data class BattleUiState(
    val state: BattleState? = null,
    val selectedOptions: Set<Int> = emptySet(),   // 单选/判断为 1 个，多选可多个
    val textAnswer: String = "",                   // 填空/简答作答
    val matchLeft: Int? = null,                    // C5：当前选中的左项（等待配右项）
    val pairs: Map<Int, Int> = emptyMap(),         // C5：leftIndex -> rightIndex
    val order: List<Int> = emptyList(),            // C6：当前排序（options 下标序列）
    val codeAnswer: String = "",                   // C10：代码实现题的作答（预填模板）
    val codeResult: CodeJudgeResult? = null,       // C10：最近一次判题结果（试运行或提交前）
    val codeRunning: Boolean = false,              // C10：判题进行中（WebView 沙箱在跑）
    val submitting: Boolean = false,               // AI 判定进行中：禁用按钮防重复提交
    val timeLeft: Float = 1f,                      // 倒计时比例 1→0
    val showFeedback: Boolean = false,
    val lastCorrect: Boolean = false,
    // 刚作答的题快照：引擎 reduce 后立即推进到下一题，反馈文案必须引用本题而非新题。
    val answeredQuestion: String? = null,
    val answeredCorrectText: String? = null,
    val aiJudged: Boolean = false,                 // 本题最终结论来自 AI 判定
    val aiReason: String = "",                     // AI 判定的简短依据（P3：让结论可解释）
    val pendingSelfAssess: PendingSelfAssess? = null, // 等待答题者自评（AI/沙箱不可用时的降级）
    val loading: Boolean = true,
    val message: String? = null,
    val settledBattleId: String? = null,
    val settleDone: Boolean = false,               // 落库完成才跳结算页，避免读不到数据
    val newAchievements: List<String> = emptyList(), // 本场新解锁成就（P2-5）
    val remediation: RemediationUi? = null,          // P18 回炉补漏（真实战斗才有）
    /** P21 书院入账：本场经验/金币已入账、是否升级、升级补了多少体力；练习模式为 null。 */
    val academy: AcademyAwardUi? = null,
    /** 领域闯关（P8）结算信息：关卡 id / BOSS 名 / 星级 / 是否刷新纪录；null=非闯关。 */
    val questClear: QuestClearUi? = null,
    /** P25：检定结算结果（通过/未通过 + 前后等级）；null = 非检定战斗。 */
    val examResult: ExamUi? = null
)

/**
 * 检定结算展示模型（P25）：结算页据此显示「检定通过 Lv.1 → Lv.2」或「未通过，等级不变」。
 */
data class ExamUi(
    val title: String,
    val passed: Boolean,
    val levelBefore: Int,
    val levelAfter: Int,
    val detail: String
)

/** 闯关结算快照，随战斗结果带到结算页。 */data class QuestClearUi(
    val levelId: String,
    val bossName: String,
    val stars: Int,
    val newRecord: Boolean,
    /** P10：BOSS 胜负台词（来自 BattleState，随结算带到 ResultScreen）。 */
    val winLine: String = "",
    val loseLine: String = ""
)

/**
 * P18 回炉补漏的展示模型：随结算带到 ResultScreen，
 * 让用户看见「为什么待复习变多了」——因答错哪些题、哪些前置 KP 被提前补漏。
 */
data class RemediationUi(
    val pulledCount: Int,
    /** 每条一行：「前置『XX』掌握度 N% · 提前 M 张卡」。 */
    val lines: List<String>
)

/**
 * P21 书院入账展示模型：结算页据此显示「晋升 Lv.X」（升级时）或经验进度（未升级时）。
 * 金币不再是「显示 +N 但没入账」——[totalGold] 是入账后的真实余额，可直接对上门头。
 */
data class AcademyAwardUi(
    val leveledUp: Boolean,
    val levelBefore: Int,
    val levelAfter: Int,
    val staminaBonus: Int,
    val expGained: Int,
    val goldGained: Int,
    val expIntoLevel: Int,
    val expToNext: Int,
    val totalGold: Int,
    /** P23：每位出战名士获得的经验（整队同额）；0 = 本场没有产生名士经验。 */
    val scholarExpGained: Int = 0,
    /** P23：升级的出战名士（如「网络学士 Lv.2」）；空串 = 本场无人升级。 */
    val scholarLevelUps: String = "",
    /** P24：本场入账的金叶子（胜利 +1，掌握度里程碑每个 +1）；0 = 没产出。 */
    val leafGained: Int = 0,
    /** P24：其中来自「知识点首次达 80%」的个数，用于把来源说清楚。 */
    val leafMilestones: Int = 0,
    /** P25：本场名士好感入账摘要（如「网络学士 +4、操作系统学士 +2」）；空串 = 本场无好感产出。 */
    val affinityGained: String = ""
)

/** 待自评的作答快照：先不落库，等用户给出结论（P3 / TC-P2-04 降级路径）。 */data class PendingSelfAssess(
    val cardId: String,
    val question: String,
    val correctText: String,
    val costMs: Long,
    val actorId: String,
    val reason: String
)

/**
 * 战斗 ViewModel：
 *  - 出题：StartBattleUseCase（SRS 到期优先 + 已解锁范围补练）
 *  - 作答：AnswerEvaluator（多题型判分）→ SubmitAnswerUseCase（引擎 reduce + grade）
 *  - AI 判定：仅填空类且本地判错时兜底（P2-10），开关关闭时零请求
 *  - 结算：SettleBattleUseCase → 成就/每日任务刷新
 *  - 持久化：BattleStateStore（退出重进恢复）
 */
@HiltViewModel
class BattleViewModel @Inject constructor(
    private val engine: BattleEngine,
    private val startBattle: StartBattleUseCase,
    private val submitAnswer: SubmitAnswerUseCase,
    private val settleBattle: SettleBattleUseCase,
    private val achievements: AchievementService,
    private val dailyQuests: DailyQuestService,
    private val aiGateway: AiGateway,
    private val judgeAnswer: JudgeAnswerUseCase,
    private val store: BattleStateStore,
    private val teamStore: TeamStore,
    private val codeJudge: CodeJudge,
    private val practiceStore: com.moyun.academy.core.data.PracticeConfigStore,
    private val questStore: com.moyun.academy.core.data.DomainQuestStore,
    private val examUseCase: com.moyun.academy.core.usecase.ExamUseCase
) : ViewModel() {

    private val _ui = MutableStateFlow(BattleUiState())
    val ui: StateFlow<BattleUiState> = _ui.asStateFlow()

    private var timerJob: Job? = null
    private var questionStartMs = 0L
    private var grades = mutableMapOf<String, Int>()   // cardId -> grade
    private var aiEnabled = false                       // 开局读取一次，避免每题查库
    /** P25：本场意图指纹，随快照落盘；重进时用来判断「是不是同一场」。 */
    private var modeKey: String = DEFAULT_MODE_KEY

    companion object {
        /** 普通题 15s：逼出记忆提取而不是翻书；代码题必须给足时间，否则「写代码」变成手速测试。 */
        const val QUESTION_MS = 15_000L
        const val CODE_QUESTION_MS = 120_000L

        fun durationFor(type: CardType?): Long =
            if (type == CardType.CODE_IMPL) CODE_QUESTION_MS else QUESTION_MS

        /** 无配置（主页「开始战斗」）时的意图指纹。 */
        const val DEFAULT_MODE_KEY = "SRS_DUE|HOME"
    }

    fun startBattle() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, message = null)
            aiEnabled = runCatching { aiGateway.config().enabled }.getOrDefault(false)
            // P6：专项练习/错题重练/闯关/检定的配置由发起页写入 PracticeConfigStore。
            // 必须先取走：以前是「先尝试恢复、恢复成功就 return」，配置会留在原地，
            // 等下一次开战时突然生效（点过练习却没练，下一场日常莫名其妙变练习）。
            val cfg = practiceStore.consume()
            val requestedKey = cfg?.modeKey() ?: DEFAULT_MODE_KEY

            // P25：只有「同一场」才恢复。此前只要库里有快照就恢复，完全不管本次从哪个入口进来——
            // 从日常战斗退出后点「升级检定」，拿到的还是上一场日常复习，新意图被静默丢弃。
            val restored = store.load()
            val sameBattle = restored != null && (cfg == null || restored.modeKey == requestedKey)
            if (sameBattle) {
                modeKey = restored!!.modeKey.ifBlank { DEFAULT_MODE_KEY }
                grades = restored.grades.toMutableMap()
                _ui.value = BattleUiState(
                    state = restored.state, timeLeft = 1f, loading = false,
                    answeredQuestion = restored.answeredQuestion,
                    answeredCorrectText = restored.answeredCorrectText,
                    codeAnswer = codeDraft(restored.state.currentCard)
                )
                startTimer()
                return@launch
            }
            if (restored != null) store.clear()   // 意图不同：丢弃旧快照，按本次入口重新开局
            modeKey = requestedKey

            val savedTeam = teamStore.load()
            val result = startBattle(
                StartBattleUseCase.Params(
                    teamSlots = savedTeam.ifEmpty { null },
                    strategy = cfg?.strategy ?: StartBattleUseCase.PickStrategy.SRS_DUE,
                    domainFilter = cfg?.domainFilter,
                    typeFilter = cfg?.typeFilter,
                    practice = cfg?.practice ?: false,
                    limit = cfg?.limit ?: 5,
                    chapterFilter = cfg?.boss?.let { DomainQuest.parseLevelId(cfg.questLevelId)?.second },
                    boss = cfg?.boss,
                    questLevelId = cfg?.questLevelId.orEmpty(),
                    // P22：自选卡组 —— 组成员知识点直接带进选卡
                    deckKpIds = cfg?.deckKpIds.orEmpty(),
                    // P25：检定战斗 —— 出题范围 + 规格（结算时按真实对错推进等级/星级）
                    examKpIds = cfg?.examKpIds.orEmpty(),
                    examRotation = cfg?.examRotation ?: 0,
                    examLevel = cfg?.exam?.level ?: cfg?.examLevel ?: 1,
                    exam = cfg?.exam
                )
            )
            if (result.isFailure) {
                _ui.value = BattleUiState(
                    loading = false,
                    message = result.exceptionOrNull()?.message ?: "开始战斗失败"
                )
                return@launch
            }
            grades = mutableMapOf()
            val initial = result.getOrThrow()
            _ui.value = BattleUiState(
                state = initial,
                timeLeft = 1f,
                loading = false,
                codeAnswer = codeDraft(initial.currentCard)
            )
            persist()
            startTimer()
        }
    }

    /** 选项点击：单选题替换选择，多选题切换选择。 */
    fun selectOption(index: Int) {
        val card = _ui.value.state?.currentCard ?: return
        if (_ui.value.submitting) return
        val cur = _ui.value.selectedOptions
        _ui.value = _ui.value.copy(
            selectedOptions = when (card.type) {
                CardType.MULTIPLE_CHOICE -> if (index in cur) cur - index else cur + index
                else -> setOf(index)
            }
        )
    }

    fun updateTextAnswer(text: String) {
        if (_ui.value.submitting) return
        _ui.value = _ui.value.copy(textAnswer = text)
    }

    // ---------- C10 代码实现（P4） ----------

    fun updateCodeAnswer(code: String) {
        if (_ui.value.submitting || _ui.value.codeRunning) return
        _ui.value = _ui.value.copy(codeAnswer = code)
    }

    /** 恢复预填模板：改坏了可以一键回到起点，避免手抖删掉函数签名后无从下手。 */
    fun resetCodeTemplate() {
        val ui = _ui.value
        if (ui.submitting || ui.codeRunning) return
        val card = ui.state?.currentCard ?: return
        if (card.type != CardType.CODE_IMPL) return
        _ui.value = ui.copy(codeAnswer = card.codeTemplate, codeResult = null)
    }

    /**
     * 试运行：只跑判题、不提交，让你看到每条用例的实际输出。
     * 判题期间暂停倒计时，跑完按剩余时间续上（不白送时间）。
     */
    fun dryRunCode() {
        val ui = _ui.value
        val card = ui.state?.currentCard ?: return
        if (card.type != CardType.CODE_IMPL) return
        if (ui.submitting || ui.codeRunning || ui.codeAnswer.isBlank()) return
        val remaining = (ui.timeLeft * durationFor(card.type)).toLong()
        viewModelScope.launch {
            timerJob?.cancel()
            _ui.value = _ui.value.copy(codeRunning = true, codeResult = null)
            val result = codeJudge.judge(ui.codeAnswer, card.codeEntry, card.codeTests)
            _ui.value = _ui.value.copy(codeRunning = false, codeResult = result)
            // 卡还没换（判题期间没有超时/提交）才续时，否则会把上一题的计时套到下一题
            if (_ui.value.state?.currentCard?.cardId == card.cardId) startTimer(remaining)
        }
    }

    /** C5：选左项（再点一次取消）。 */
    fun selectMatchLeft(index: Int) {
        if (_ui.value.submitting) return
        _ui.value = _ui.value.copy(matchLeft = if (_ui.value.matchLeft == index) null else index)
    }

    /** C5：把当前左项配到某个右项；右项已被占用时先解绑，保证一对一。 */
    fun assignMatchRight(rightIndex: Int) {
        val ui = _ui.value
        val left = ui.matchLeft ?: return
        if (ui.submitting) return
        val cleaned = ui.pairs.filterValues { it != rightIndex } + (left to rightIndex)
        _ui.value = ui.copy(pairs = cleaned, matchLeft = null)
    }

    fun clearPair(leftIndex: Int) {
        if (_ui.value.submitting) return
        _ui.value = _ui.value.copy(pairs = _ui.value.pairs - leftIndex)
    }

    /** C6：上移/下移（点击式，比拖拽更稳、对无障碍更友好）。 */
    fun moveOrderItem(position: Int, delta: Int) {
        val ui = _ui.value
        if (ui.submitting) return
        val target = position + delta
        if (position !in ui.order.indices || target !in ui.order.indices) return
        val list = ui.order.toMutableList()
        val item = list.removeAt(position)
        list.add(target, item)
        _ui.value = ui.copy(order = list)
    }

    /** C6：恢复初始乱序（放弃调整）。 */
    fun resetOrder() {
        val card = _ui.value.state?.currentCard ?: return
        _ui.value = _ui.value.copy(order = initialOrder(card))
    }

    /** 反馈横幅自动收起（P2-1）：避免「上一题的对错」长时间挂在新题上造成误读。 */
    fun dismissFeedback() {
        if (_ui.value.showFeedback) _ui.value = _ui.value.copy(showFeedback = false)
    }

    /** 当前题是否可提交（多选至少选一项；填空/代码非空）。 */
    fun canSubmit(): Boolean {
        val card = _ui.value.state?.currentCard ?: return false
        val ui = _ui.value
        if (ui.submitting || ui.codeRunning) return false
        return when {
            AnswerEvaluator.isCodeImpl(card.type) -> ui.codeAnswer.isNotBlank()
            AnswerEvaluator.needsTextInput(card.type) -> ui.textAnswer.isNotBlank()
            card.type == CardType.MATCHING -> ui.pairs.size == card.matchPairs.size && ui.pairs.isNotEmpty()
            card.type == CardType.ORDERING -> ui.order.isNotEmpty()
            else -> ui.selectedOptions.isNotEmpty()
        }
    }

    fun submitAnswer() {
        val ui = _ui.value
        val s = ui.state ?: return
        val card = s.currentCard ?: return
        if (!canSubmit()) return
        val actor = s.team.firstOrNull { !it.isDown }?.scholarId ?: return
        val costMs = System.currentTimeMillis() - questionStartMs
        // C10：结论只能来自真实运行，走判题分支而不是文本比对
        if (AnswerEvaluator.isCodeImpl(card.type)) {
            submitCode(s, card, actor, costMs, ui.codeAnswer)
            return
        }
        val verdict = AnswerEvaluator.evaluate(
            card,
            AnswerEvaluator.Response(
                selected = ui.selectedOptions,
                text = ui.textAnswer,
                pairs = ui.pairs,
                order = ui.order
            )
        )
        val answeredText = verdict.correctText.ifBlank { "—" }

        viewModelScope.launch {
            var aiVerdict: Boolean? = null
            var aiReason = ""

            // 文本类题目本地判错时，若开启 AI 则再判一次（P2-10）；失败则交给下面的自评降级
            if (!verdict.correct && AnswerEvaluator.needsTextInput(card.type) && aiEnabled) {
                _ui.value = _ui.value.copy(submitting = true)
                val judged = judgeAnswer(
                    cardType = AnswerEvaluator.typeLabel(card.type),
                    question = card.question,
                    reference = answeredText,
                    userAnswer = ui.textAnswer
                )
                if (judged is AiResult.Ok) {
                    aiVerdict = judged.value.correct
                    aiReason = judged.value.reason
                }
            }

            when (val decision = AnswerFlow.decide(card.type, verdict.correct, aiEnabled, aiVerdict)) {
                is AnswerFlow.Decision.Commit -> commit(
                    state = s, card = card, actorId = actor, costMs = costMs,
                    correct = decision.correct, answeredText = answeredText,
                    viaAi = decision.viaAi, aiReason = if (decision.viaAi) aiReason else ""
                )

                is AnswerFlow.Decision.AskSelfAssess -> {
                    // 自评期间暂停倒计时，避免用户思考时被判超时
                    timerJob?.cancel()
                    _ui.value = _ui.value.copy(
                        submitting = false,
                        answeredCorrectText = answeredText,
                        pendingSelfAssess = PendingSelfAssess(
                            cardId = card.cardId, question = card.question,
                            correctText = answeredText, costMs = costMs,
                            actorId = actor, reason = decision.reason
                        )
                    )
                }
            }
        }
    }

    /**
     * C10 判题提交：真实执行 → 全用例通过才算答对。
     *
     * 三种结局：
     *  - 跑完（OK）：全通过=答对，否则=答错（判题结果是客观事实，不给自评）；
     *  - 超时：同样判错（死循环不是「说不定对」，不能让人用自评绕过）；
     *  - 沙箱不可用（WebView 起不来）：降级自评，至少不把学习者卡死在题上。
     */
    private fun submitCode(state: BattleState, card: Card, actorId: String, costMs: Long, code: String) {
        viewModelScope.launch {
            // 判题期间不计时：运行耗时不该算作答时间
            timerJob?.cancel()
            _ui.value = _ui.value.copy(submitting = true, codeRunning = true, codeResult = null)
            val result = codeJudge.judge(code, card.codeEntry, card.codeTests)
            _ui.value = _ui.value.copy(submitting = false, codeRunning = false, codeResult = result)

            if (result.status == CodeJudgeResult.Status.UNAVAILABLE) {
                _ui.value = _ui.value.copy(
                    answeredCorrectText = card.options.firstOrNull().orEmpty(),
                    pendingSelfAssess = PendingSelfAssess(
                        cardId = card.cardId, question = card.question,
                        correctText = card.options.firstOrNull().orEmpty(), costMs = costMs,
                        actorId = actorId, reason = result.summary
                    )
                )
                return@launch
            }
            commit(
                state = state, card = card, actorId = actorId, costMs = costMs,
                correct = result.allPassed, answeredText = result.summary, viaAi = false
            )
        }
    }

    /** 用户自评结论：true=算答对（可解释的同义表达），false=维持答错。 */
    fun resolveSelfAssess(correct: Boolean) {
        val pending = _ui.value.pendingSelfAssess ?: return
        val s = _ui.value.state ?: return
        val card = s.cards.firstOrNull { it.cardId == pending.cardId } ?: return
        _ui.value = _ui.value.copy(pendingSelfAssess = null)
        commit(
            state = s, card = card, actorId = pending.actorId, costMs = pending.costMs,
            correct = correct, answeredText = pending.correctText, viaAi = false
        )
    }

    private fun commit(
        state: BattleState,
        card: Card,
        actorId: String,
        costMs: Long,
        correct: Boolean,
        answeredText: String,
        viaAi: Boolean,
        aiReason: String = ""
    ) {
        val outcome = submitAnswer(
            state, SubmitAnswerUseCase.Answer(card.cardId, actorId, correct, costMs)
        )
        grades[card.cardId] = outcome.grade
        applyEvent(
            next = outcome.state,
            correct = correct,
            answeredQuestion = card.question,
            answeredCorrectText = answeredText,
            aiJudged = viaAi,
            aiReason = aiReason
        )
    }

    fun useUltimate() {
        val s = _ui.value.state ?: return
        val actor = s.team.firstOrNull { it.canUltimate }?.scholarId ?: return
        applyEvent(engine.reduce(s, BattleEvent.UseUltimate(actor)), correct = null)
    }

    private fun applyEvent(
        next: BattleState,
        correct: Boolean?,
        answeredQuestion: String? = null,
        answeredCorrectText: String? = null,
        aiJudged: Boolean = false,
        aiReason: String = ""
    ) {
        timerJob?.cancel()
        _ui.value = BattleUiState(
            state = next,
            selectedOptions = emptySet(),
            textAnswer = "",
            matchLeft = null,
            pairs = emptyMap(),
            order = next.currentCard?.let { initialOrder(it) } ?: emptyList(),
            codeAnswer = codeDraft(next.currentCard),
            submitting = false,
            timeLeft = 1f,
            showFeedback = correct != null,
            lastCorrect = correct ?: false,
            answeredQuestion = answeredQuestion,
            answeredCorrectText = answeredCorrectText,
            aiJudged = aiJudged,
            aiReason = aiReason,
            pendingSelfAssess = null,
            loading = false
        )
        if (next.phase in setOf(BattlePhase.BATTLE_WIN, BattlePhase.BATTLE_LOSE)) {
            store.clear()      // 终态交由结算页；防止重进恢复到已结束战斗
            settle(next)
            return
        }
        persist()
        startTimer()
    }

    /**
     * 结算落库：SRS 重排 + mastery 更新 + battle_logs（P1-15/8.1），随后刷新成就（P2-5）。
     * 练习模式（P6）整体跳过：练习是自测，不消耗复习排期、不掺进真实统计。
     */
    private fun settle(state: BattleState) {
        // P8：闯关是真实战斗（practice=false），照常走落库；仅在胜利时额外写星级。
        // 星级在发奖/成就刷新之前算好，失败也不影响结算页跳转。
        // P10：BOSS 战无论胜负都带台词快照到结算页（失败也要有 BOSS 的收尾台词），
        // 但只有胜利且算出星级时才写进度——「仅胜利写星级」的语义不变。
        val clearInfo = if (state.isBossBattle) {
            val stars = if (state.result?.win == true) {
                DomainQuest.starsFor(true, state.result.total, state.result.correct)
            } else 0
            val newRecord = if (stars > 0) {
                runCatching { questStore.markCleared(state.questLevelId, stars) }.getOrDefault(false)
            } else false
            QuestClearUi(
                state.questLevelId, state.bossName, stars, newRecord,
                winLine = state.bossWinLine, loseLine = state.bossLoseLine
            )
        } else null

        if (state.practice) {
            // P25：检定战斗也是 practice（不写 SRS/战绩），但必须按**真实作答**结算等级/星级。
            // 此前这条链路根本不存在——名士「掌握度进化」在 UI 里把 examAllCorrect 硬编码成 true。
            val examSpec = state.exam
            if (examSpec == null) {
                _ui.value = _ui.value.copy(
                    settledBattleId = null, settleDone = true, newAchievements = emptyList(),
                    questClear = clearInfo, remediation = null, academy = null
                )
                return
            }
            viewModelScope.launch {
                val outcome = runCatching {
                    examUseCase.finish(
                        spec = examSpec,
                        correct = state.result?.correct ?: state.correctCount,
                        total = state.result?.total ?: state.total
                    )
                }.getOrNull()
                _ui.value = _ui.value.copy(
                    settledBattleId = null, settleDone = true, newAchievements = emptyList(),
                    questClear = null, remediation = null, academy = null,
                    examResult = outcome?.let {
                        ExamUi(
                            title = it.title, passed = it.passed,
                            levelBefore = it.levelBefore, levelAfter = it.levelAfter, detail = it.detail
                        )
                    }
                )
            }
            return
        }
        viewModelScope.launch {
            val outcome = runCatching {
                settleBattle(SettleBattleUseCase.Params(state = state, grades = grades.toMap()))
            }.getOrNull()
            // 成就与每日任务都依赖刚写入的战斗数据，必须在落库之后刷新；失败不影响结算页跳转
            val unlocked = runCatching { achievements.refresh().newlyUnlocked.map { it.title } }
                .getOrDefault(emptyList())
            runCatching { dailyQuests.refresh() }
            _ui.value = _ui.value.copy(
                settledBattleId = outcome?.battleId,
                settleDone = true,
                newAchievements = unlocked,
                questClear = clearInfo,
                // P18：回炉补漏结果（无可回炉时为 null，结算页不显示横幅）
                remediation = outcome?.remediated?.toUi(),
                // P21：书院入账结果（练习模式已在上面短路，不会到这里）
                academy = outcome?.academy?.toUi(
                    scholars = outcome.scholars,
                    leafGained = outcome.leafGained,
                    leafMilestones = outcome.leafMilestones,
                    affinity = outcome.affinity
                )
            )
        }
    }

    /** P21/P23/P25：把书院入账结果转成结算页展示模型（含出战名士经验与好感）。 */
    private fun com.moyun.academy.core.usecase.AcademyProgressUseCase.Award.toUi(
        scholars: List<com.moyun.academy.core.usecase.ScholarExpGain> = emptyList(),
        leafGained: Int = 0,
        leafMilestones: Int = 0,
        affinity: List<com.moyun.academy.core.usecase.AffinityGain> = emptyList()
    ) = AcademyAwardUi(
        leveledUp = leveledUp,
        levelBefore = levelBefore,
        levelAfter = levelAfter,
        staminaBonus = staminaBonus,
        expGained = expGained,
        goldGained = goldGained,
        expIntoLevel = snapshot.expIntoLevel,
        expToNext = snapshot.expToNext,
        totalGold = snapshot.gold,
        scholarExpGained = scholars.firstOrNull()?.expGained ?: 0,
        scholarLevelUps = scholars.filter { it.leveledUp }
            .joinToString("、") { "${it.name} Lv.${it.levelAfter}" },
        leafGained = leafGained,
        leafMilestones = leafMilestones,
        affinityGained = affinity.joinToString("、") { "${it.name} +${it.amount}" }
    )

    /** P18：把回炉引擎结果转成结算页展示模型。 */
    private fun com.moyun.academy.core.domain.RemediationResult.toUi(): RemediationUi? {
        if (groups.isEmpty()) return null
        return RemediationUi(
            pulledCount = pulledCount,
            lines = groups.map { g ->
                val title = g.kpTitle.ifBlank { g.kpId }
                "前置「$title」掌握度 ${(g.mastery * 100).toInt()}% · 提前 ${g.cardIds.size} 张卡"
            }
        )
    }

    /**
     * 倒计时（P4 改为按绝对时间推进）。
     * 原实现「30 次 delay」有两个问题：delay 抖动会累积误差；试运行/判题后无法接着剩余时间跑。
     * 现在按 endAt 计算进度，并支持传入 remainingMs 续时（试运行时暂停用）。
     */
    private fun startTimer(remainingMs: Long? = null) {
        timerJob?.cancel()
        val state = _ui.value.state ?: return
        val card = state.currentCard ?: return
        val full = durationFor(card.type)
        val remaining = (remainingMs ?: full).coerceIn(0L, full)
        // costMs 仍按「本题开始」计：续时不能把作答耗时清零
        questionStartMs = System.currentTimeMillis() - (full - remaining)
        val endAt = System.currentTimeMillis() + remaining
        val cardId = card.cardId

        timerJob = viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val left = (endAt - now).coerceAtLeast(0L)
                // 卡已换（提交/超时/退出）就不再写状态，避免覆盖下一题的倒计时
                if (_ui.value.state?.currentCard?.cardId != cardId) return@launch
                if (_ui.value.state?.phase in setOf(BattlePhase.BATTLE_WIN, BattlePhase.BATTLE_LOSE)) return@launch
                _ui.value = _ui.value.copy(timeLeft = (left.toFloat() / full).coerceIn(0f, 1f))
                if (left <= 0L) break
                delay(100)
            }
            // 超时 → 按答错处理（快照当前题，避免反馈引用到下一题）
            val s = _ui.value.state ?: return@launch
            val timedOutCard = s.currentCard ?: return@launch
            if (timedOutCard.cardId != cardId) return@launch
            val actor = s.team.firstOrNull { !it.isDown }?.scholarId ?: return@launch
            val outcome = submitAnswer(
                s, SubmitAnswerUseCase.Answer(timedOutCard.cardId, actor, false, Long.MAX_VALUE)
            )
            grades[timedOutCard.cardId] = outcome.grade
            applyEvent(
                next = outcome.state, correct = false,
                answeredQuestion = timedOutCard.question,
                answeredCorrectText = AnswerEvaluator.correctTextOf(timedOutCard)
            )
        }
    }

    /** C10 的初始草稿就是预填模板；其它题型为空。 */
    private fun codeDraft(card: Card?): String =
        if (card?.type == CardType.CODE_IMPL) card.codeTemplate else ""

    /**
     * C6 初始乱序：按 cardId 做确定性洗牌（同一题每次进入顺序一致，避免「刷新换运气」），
     * 若恰好等于正确顺序则整体左移一位，保证一进来就有活干。
     */
    private fun initialOrder(card: Card): List<Int> {
        if (card.type != CardType.ORDERING) return emptyList()
        val indices = card.options.indices.toList()
        val shuffled = indices.shuffled(kotlin.random.Random(card.cardId.hashCode().toLong()))
        return if (card.correctOrder.isNotEmpty() && shuffled == card.correctOrder) {
            shuffled.drop(1) + shuffled.first()
        } else shuffled
    }

    private fun persist() {
        val ui = _ui.value
        val s = ui.state ?: return
        store.save(s, grades.toMap(), ui.answeredQuestion, ui.answeredCorrectText, modeKey)
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
    }
}
