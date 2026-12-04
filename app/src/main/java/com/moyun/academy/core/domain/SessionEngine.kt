package com.moyun.academy.core.domain

import com.moyun.academy.core.model.AnswerLog
import com.moyun.academy.core.model.Card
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

    /** 创建初始会话。练习局由 practice 标记，结算时不落库。 */
    fun start(cards: List<Card>, practice: Boolean, now: Long): StudySession {
        require(cards.isNotEmpty()) { "会话至少需要一道题" }
        return StudySession(
            phase = StudySession.Phase.QUESTION_SHOW,
            cards = cards,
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
        is SessionEvent.Answer -> onAnswer(state, event.cardId, event.correct, event.costMs)
        SessionEvent.Timeout -> {
            val card = state.currentCard
            if (card == null) state else onAnswer(state, card.cardId, correct = false, costMs = -1L)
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
    private fun onAnswer(state: StudySession, cardId: String, correct: Boolean, costMs: Long): StudySession {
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
            logs = state.logs + log
        )
    }

    /** RESOLVE → 下一题；已是最后一题则 FINISHED。 */
    private fun onAdvance(state: StudySession): StudySession {
        if (state.phase != StudySession.Phase.RESOLVE) return state
        val next = state.currentIndex + 1
        return if (next >= state.cards.size) {
            state.copy(phase = StudySession.Phase.FINISHED)
        } else {
            state.copy(phase = StudySession.Phase.QUESTION_SHOW, currentIndex = next)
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
            state.copy(phase = StudySession.Phase.FINISHED)
        } else {
            state.copy(currentIndex = next)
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
