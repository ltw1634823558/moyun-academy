package com.moyun.academy.core.domain

import com.moyun.academy.core.model.AnswerDraft
import com.moyun.academy.core.model.AnswerLog
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.SavedAnswer
import com.moyun.academy.core.model.StudySession

/** 导航只编辑草稿，最终提交才根据题目顺序计算本场成绩。 */
object SessionNavigator {
    fun complete(card: Card, answer: SavedAnswer): Boolean = when (card.type) {
        CardType.MATCHING -> answer.pairs.size == card.matchPairs.size && answer.pairs.isNotEmpty()
        CardType.ORDERING -> answer.order.size == card.options.size
        CardType.CODE_IMPL, CardType.CODE_OUTPUT, CardType.CODE_FILL,
        CardType.FILL_BLANK, CardType.SCENARIO -> answer.text.isNotBlank()
        else -> answer.selected.isNotEmpty()
    }

    fun edit(state: StudySession, answer: SavedAnswer, elapsed: Long, now: Long): StudySession {
        val id = requireNotNull(state.currentCard).cardId
        check(!state.isFinished)
        val prior = state.drafts[id]
        if (prior?.answer == answer) return state
        val draft = AnswerDraft(answer, (prior?.elapsed ?: 0L) + elapsed.coerceAtLeast(0), now)
        return state.copy(drafts = state.drafts + (id to draft), logs = state.logs.filterNot { it.cardId == id })
    }

    fun move(state: StudySession, delta: Int): StudySession {
        require(delta == -1 || delta == 1)
        val target = state.currentIndex + delta
        if (state.isFinished || target !in state.cards.indices) return state
        return state.copy(currentIndex = target, phase = StudySession.Phase.QUESTION_SHOW, lastAnswer = null)
    }

    fun unanswered(state: StudySession): Int = state.cards.indexOfFirst { card ->
        state.logs.none { it.cardId == card.cardId } &&
            state.drafts[card.cardId]?.let { complete(card, it.answer) } != true
    }

    suspend fun finish(state: StudySession, judge: CodeJudge): StudySession {
        check(!state.isFinished && state.currentIndex == state.cards.lastIndex)
        require(unanswered(state) == -1) { "请完成所有题目" }
        val previous = state.logs.associateBy { it.cardId }
        val skipped = mutableMapOf<String, String>()
        val logs = state.cards.mapNotNull { card ->
            previous[card.cardId]?.let { return@mapNotNull it } // 兼容升级前已判分的题
            val draft = state.drafts.getValue(card.cardId)
            val a = draft.answer
            val correct = if (card.type == CardType.CODE_IMPL) {
                val result = judge.judge(a.text, card.codeEntry, card.codeTests)
                if (result.status == CodeJudgeResult.Status.UNAVAILABLE) {
                    skipped[card.cardId] = result.summary
                    return@mapNotNull null
                }
                result.allPassed
            } else {
                AnswerEvaluator.evaluate(card, AnswerEvaluator.Response(
                    selected = a.selected.toSet(), text = a.text, pairs = a.pairs, order = a.order
                )).correct
            }
            AnswerLog(card.cardId, correct, draft.elapsed, SessionEngine.gradeOf(correct, draft.elapsed), draft.editedAt)
        }
        var combo = 0
        var best = 0
        for (log in logs) {
            combo = if (log.correct) combo + 1 else 0
            best = maxOf(best, combo)
        }
        return state.copy(phase = StudySession.Phase.FINISHED, logs = logs, combo = combo,
            maxCombo = best, correctCount = logs.count { it.correct }, skipped = skipped)
    }
}
