package com.moyun.academy.core.usecase

import com.moyun.academy.core.domain.BattleEngine
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.model.BattleEvent
import com.moyun.academy.core.model.BattleState

/**
 * SubmitAnswer（P1-8）：把一次作答交给战斗引擎推进状态，并按 17.1 映射 grade 供 SRS 使用。
 * 纯逻辑（不写库），便于单测；落库由 SettleBattle 统一处理。
 */
class SubmitAnswerUseCase(private val engine: BattleEngine) {

    data class Answer(
        val cardId: String,
        val scholarId: String,
        val correct: Boolean,
        val costMs: Long,
        val selfReportedKnows: Boolean = false
    )

    data class Result(val state: BattleState, val grade: Int)

    operator fun invoke(state: BattleState, answer: Answer): Result {
        val event = BattleEvent.Answer(
            cardId = answer.cardId,
            scholarId = answer.scholarId,
            correct = answer.correct,
            costMs = answer.costMs
        )
        val next = engine.reduce(state, event)
        return Result(next, gradeOf(answer))
    }

    companion object {
        /** grade 映射（设计方案 17.1）：答对<3s=5 / 3-8s=4 / >8s=3 / 答错自评会=2 / 完全不会或超时=0-1。 */
        fun gradeOf(a: Answer): Int = when {
            a.correct && a.costMs < 3_000L -> 5
            a.correct && a.costMs in 3_000L..8_000L -> 4
            a.correct -> 3
            a.selfReportedKnows -> 2
            else -> 1
        }
    }
}
