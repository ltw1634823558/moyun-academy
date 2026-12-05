package com.moyun.academy.core.domain

import com.moyun.academy.core.model.AnswerLog
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.SavedAnswer
import com.moyun.academy.core.model.SessionEvent
import com.moyun.academy.core.model.StudySession

/**
 * 答题会话引擎（重构：替代原 BattleEngine）。
 *
 * 纯函数：reduce(state, event) 返回新状态，不读写库、无副作用。
 * 去掉原战斗引擎的全部战斗语义——敌方血量、怒气、暴击、先手、技能、守关倍率——
 * 只保留「推进题目 + 记录作答」这一件事。
 *
 * 设计要点：
 *  - 答错不中断会话（原战斗会因血量归零提前结束），学完本场所有题才结算；
 *  - combo 仅用于结算页展示与诊断，不影响任何数值；
 *  - practice 标记随状态走，退出重进不丢语义。
 */
class SessionEngine {

    /**
     * 创建初始会话。练习局由 practice 标记，结算时不落库。
     *
     * @param optionSeed 非 null 时把选择题的选项顺序按「这一局」乱序（种子不同顺序不同）。
     *   题库里四选一的答案 82% 落在 A/B、判断题固定「正确」在前，固定顺序等于送分。
     *   卡片随会话快照持久化，所以退出重进 / 进程重建后顺序不变；传 null（单测）保持原顺序。
     */
    fun start(
        cards: List<Card>,
        practice: Boolean,
        now: Long,
        optionSeed: Long? = null
    ): StudySession {
        require(cards.isNotEmpty()) { "会话至少需要一道题" }
        return StudySession(
            phase = StudySession.Phase.QUESTION_SHOW,
            cards = if (optionSeed == null) cards else cards.map { it.withShuffledOptions(optionSeed) },
            currentIndex = 0,
            combo = 0,
            maxCombo = 0,
            correctCount = 0,
            logs = emptyList(),
            practice = practice,
            startedAt = now
        )
    }

    fun reduce(state: StudySession, event: SessionEvent): StudySession = when (event) {
        is SessionEvent.Answer -> onAnswer(state, event.cardId, event.correct, event.costMs, event.answer)
        SessionEvent.Timeout -> {
            val card = state.currentCard
            if (card == null) state else onAnswer(state, card.cardId, correct = false, costMs = -1L, answer = null)
        }
        SessionEvent.Advance -> onAdvance(state)
        SessionEvent.Abandon -> state.copy(phase = StudySession.Phase.FINISHED)
    }

    /**
     * 记录一次作答。
     *
     * 幂等保护：只在 QUESTION_SHOW 且 cardId 与当前题一致时接受，避免
     * 重复点击/延迟回调把同一道题记两次（原战斗引擎同类问题的修法）。
     */
    private fun onAnswer(
        state: StudySession,
        cardId: String,
        correct: Boolean,
        costMs: Long,
        answer: SavedAnswer?
    ): StudySession {
        if (state.phase != StudySession.Phase.QUESTION_SHOW) return state
        val card = state.currentCard ?: return state
        if (card.cardId != cardId) return state

        val combo = if (correct) state.combo + 1 else 0
        val log = AnswerLog(
            cardId = cardId,
            correct = correct,
            costMs = costMs,
            grade = gradeOf(correct, costMs)
        )
        return state.copy(
            phase = StudySession.Phase.RESOLVE,
            combo = combo,
            maxCombo = maxOf(state.maxCombo, combo),
            correctCount = state.correctCount + if (correct) 1 else 0,
            logs = state.logs + log,
            // 只保留与当前题对应的作答；对不上（不应发生）就不留，界面按「无痕迹」处理
            lastAnswer = answer?.takeIf { cardId == state.currentCard?.cardId }
        )
    }

    /** RESOLVE → 下一题；已是最后一题则 FINISHED。上一题的作答痕迹随之清掉。 */
    private fun onAdvance(state: StudySession): StudySession {
        if (state.phase != StudySession.Phase.RESOLVE) return state
        val next = state.currentIndex + 1
        return if (next >= state.cards.size) {
            state.copy(phase = StudySession.Phase.FINISHED, lastAnswer = null)
        } else {
            state.copy(phase = StudySession.Phase.QUESTION_SHOW, currentIndex = next, lastAnswer = null)
        }
    }

    /**
     * 跳过当前题：不计对错、不进 logs、不动连击。
     *
     * 用于「无法判定也不该判错」的场景（典型是 C10 判题沙箱不可用）。这类题若按答错落库，
     * 会让 SRS 间隔打回 1 天、lapses+1、进错题本并污染统计——而题根本没答。
     */
    fun skip(state: StudySession): StudySession {
        if (state.phase != StudySession.Phase.QUESTION_SHOW) return state
        val next = state.currentIndex + 1
        return if (next >= state.cards.size) {
            state.copy(phase = StudySession.Phase.FINISHED, lastAnswer = null)
        } else {
            state.copy(currentIndex = next, lastAnswer = null)
        }
    }

    companion object {
        /**
         * grade 映射（设计方案 17.1）：答对<3s=5 / 3-8s=4 / >8s=3 / 答错超时=1。
         *
         * 原映射里「答错但自评会=2」一档属于自评降级（AI 主观题），已随 AI 模块移除；
         * 现保留 5/4/3/1 四档，SrsScheduler 按 grade 决定间隔增幅。
         */
        fun gradeOf(correct: Boolean, costMs: Long): Int = when {
            !correct -> 1
            costMs in 0..2_999L -> 5
            costMs in 3_000L..8_000L -> 4
            else -> 3
        }
    }
}

/**
 * 打乱选择题的选项顺序，并同步搬动正确项下标。
 *
 * 四选一 / 多选 / 判断题都乱序。判断题以前固定「正确 / 错误」，而题库里 85% 的判断题答案
 * 就是「正确」，闭着眼点第一项就能过；顺序随机之后至少得看一眼题干。
 * 文本类题不动：它们的 `options[0]` 是参考答案本身，动了判分就错。
 */
internal fun Card.withShuffledOptions(seed: Long): Card {
    val shufflable = when (type) {
        CardType.SINGLE_CHOICE, CardType.MULTIPLE_CHOICE -> options.size >= 3
        CardType.TRUE_FALSE -> options.size >= 2
        else -> false
    }
    if (!shufflable) return this
    // 每张卡各自的种子：同一场里不同卡的排列互不相同
    val order = options.indices.shuffled(kotlin.random.Random(seed + cardId.hashCode().toLong() * 31L))
    return copy(
        options = order.map { options[it] },
        correctOptionIndexes = correctOptionIndexes.map { old -> order.indexOf(old) }.sorted()
    )
}
