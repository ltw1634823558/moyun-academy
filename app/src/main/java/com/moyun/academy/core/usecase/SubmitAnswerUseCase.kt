package com.moyun.academy.core.usecase

import com.moyun.academy.core.domain.SessionEngine
import com.moyun.academy.core.model.SavedAnswer
import com.moyun.academy.core.model.SessionEvent
import com.moyun.academy.core.model.StudySession

/**
 * SubmitAnswer（重构：原 SubmitAnswerUseCase）：
 * 把一次作答交给会话引擎推进状态。
 *
 * 与原版差异：原版要把答案交给 BattleEngine 算伤害、怒气、连击加成，
 * 再由 grade 供 SRS 使用；现在直接推进会话状态，grade 由 SessionEngine 统一派生。
 * 纯逻辑不写库，落库由 SettleSessionUseCase 统一处理。
 */
class SubmitAnswerUseCase(private val engine: SessionEngine) {

    data class Answer(
        val cardId: String,
        val correct: Boolean,
        val costMs: Long,
        /** 界面给出的原始作答；随会话快照保存，重建后用来还原选项 / 输入 / 配对。 */
        val answer: SavedAnswer? = null
    )

    /** 返回推进后的会话状态。 */
    operator fun invoke(state: StudySession, answer: Answer): StudySession =
        engine.reduce(
            state,
            SessionEvent.Answer(
                cardId = answer.cardId,
                correct = answer.correct,
                costMs = answer.costMs,
                answer = answer.answer
            )
        )

    /** 进入下一题（RESOLVE → 下一题 / FINISHED）。UI 在反馈展示完后调用。 */
    operator fun invoke(state: StudySession): StudySession =
        engine.reduce(state, SessionEvent.Advance)

    /** 超时未答，按答错记。 */
    fun timeout(state: StudySession): StudySession =
        engine.reduce(state, SessionEvent.Timeout)

    /** 跳过当前题（判题沙箱不可用等「无法判定」的情况），不计入对错。 */
    fun skip(state: StudySession): StudySession = engine.skip(state)
}
