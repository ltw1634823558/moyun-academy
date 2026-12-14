package com.moyun.academy.core.model

import kotlinx.serialization.Serializable

/**
 * 答题会话（重构：替代原 BattleState）。
 *
 * 原 BattleState 是「战斗状态机」：六人编队、敌方血条、怒气、暴击、连击加成、
 * 守关 BOSS、检定规格……伤害必乘 mastery 系数。裁剪后游戏层全部移除，
 * 只保留学习闭环真正需要的东西：
 *  - 本场题目队列与当前进度；
 *  - 逐题作答结果（对错/耗时）；
 *  - 连击与正确数（用于结算页展示与诊断）；
 *  - practice 标记（练习局不写 SRS 排期、不回炉；作答与掌握度照常记录）。
 *
 * 不可变：reduce(state, event) 返回新状态，便于单测与退出重进恢复。
 */
@Serializable
data class StudySession(
    val phase: Phase,
    val cards: List<Card>,
    val currentIndex: Int,
    val combo: Int,
    val maxCombo: Int,
    val correctCount: Int,
    val logs: List<AnswerLog>,
    /** 练习局：结算不改排期、不回炉。 */
    val practice: Boolean = false,
    val startedAt: Long = 0L,
    /**
     * RESOLVE 态下用户在本题提交的原始作答，供退出重进 / 进程重建后还原界面痕迹
     * （选了哪些、输了什么、怎么配的）。其余状态为 null；旧快照没有这个字段，反序列化为 null。
     */
    val lastAnswer: SavedAnswer? = null,
    val sessionId: String = java.util.UUID.randomUUID().toString(),
    val generation: Long = 0,
    val drafts: Map<String, AnswerDraft> = emptyMap(),
    val skipped: Map<String, String> = emptyMap()
) {
    @Serializable
    enum class Phase {
        /** 出题中（等待作答）。 */
        QUESTION_SHOW,

        /** 本题已判、等待进入下一题。 */
        RESOLVE,

        /** 全部题目已答完，可结算。 */
        FINISHED
    }

    val currentCard: Card? get() = cards.getOrNull(currentIndex)
    val total: Int get() = cards.size
    val accuracy: Float get() = if (logs.isEmpty()) 0f else correctCount.toFloat() / logs.size
    val answeredCount: Int get() = logs.size
    val isFinished: Boolean get() = phase == Phase.FINISHED

    /** 结算数据（20.3）：正确率、连击、逐题明细。 */
    fun toResult(): StudyResult = StudyResult(
        total = logs.size,
        correct = correctCount,
        maxCombo = maxCombo,
        logs = logs,
        skipped = skipped
    )
}

/**
 * 用户在一次提交里给出的原始作答。只用于还原界面，不参与判分（判分结论在 [AnswerLog.correct]）。
 *
 * - selected：选择题选项下标；判断题为单元素
 * - text：文本类题（填空 / 代码填空 / 代码输出 / 情景 / 代码实现）的输入
 * - pairs：匹配题，左下标 → 右下标
 * - order：排序题的点击顺序
 */
@Serializable
data class SavedAnswer(
    val selected: List<Int> = emptyList(),
    val text: String = "",
    val pairs: Map<Int, Int> = emptyMap(),
    val order: List<Int> = emptyList()
)

@Serializable
data class AnswerDraft(val answer: SavedAnswer, val elapsed: Long, val editedAt: Long)

/** 逐题作答明细（不写库的会话内日志；落库走 battle_answers）。 */
@Serializable
data class AnswerLog(
    val cardId: String,
    val correct: Boolean,
    val costMs: Long,
    /** 0..5，映射见 SubmitAnswer.gradeOf；驱动 SRS 与掌握度增量。 */
    val grade: Int,
    val answeredAt: Long = 0L
)

/** 结算数据（20.3）。 */
@Serializable
data class StudyResult(
    val total: Int,
    val correct: Int,
    val maxCombo: Int,
    val logs: List<AnswerLog>,
    val skipped: Map<String, String> = emptyMap()
) {
    val accuracy: Float get() = if (total == 0) 0f else correct.toFloat() / total
}

/** 会话事件。 */
sealed interface SessionEvent {
    /** 提交一道题的答案（已判对错）。[answer] 是界面给出的原始作答，随快照保存以便重建后还原。 */
    data class Answer(
        val cardId: String,
        val correct: Boolean,
        val costMs: Long,
        val answer: SavedAnswer? = null
    ) : SessionEvent

    /** 超时未答，按答错计。 */
    data object Timeout : SessionEvent

    /** 进入下一题（RESOLVE → QUESTION_SHOW，或最后一题 → FINISHED）。 */
    data object Advance : SessionEvent

    /** 主动放弃本场（不结算）。 */
    data object Abandon : SessionEvent
}
