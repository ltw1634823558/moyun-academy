package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.UnlockScope
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import com.moyun.academy.core.domain.QuestionEngine
import com.moyun.academy.core.model.SrsState

/**
 * 把当前到期卡分摊到未来 N 天（默认 7 天），缓解复习债堆积。
 * 只改 dueDate，不动掌握度与 lapses，因此不影响学习底线的判定。
 *
 * 分摊范围与首页「待复习」、统计页「逾期」同口径：学过且所属知识点已解锁的卡。
 * 新卡与取不到的卡不动——把还没学的卡往后推，等于替用户决定哪天学新内容。
 */
class RescheduleUseCase(private val learningDao: LearningDao) {
    private val engine = QuestionEngine()

    data class Outcome(val rescheduled: Int, val days: Int)

    suspend operator fun invoke(now: Long = System.currentTimeMillis(), days: Int = 7): Outcome {
        val kps = learningDao.allKps()
        val masteryByKp = kps.associate { it.kpId to it.mastery }
        val unlocked = UnlockScope.unlockedKpIds(kps, UnlockScope.prereqsByKp(learningDao.allPrereqs()))
        val kpByCard = learningDao.cardKpRows().associate { it.cardId to it.kpId }

        val dueStates = learningDao.allSrs().filter { st ->
            st.dueDate <= now && kpByCard[st.cardId] in unlocked && isSeen(st)
        }
        if (dueStates.isEmpty()) return Outcome(0, days)

        val cards = dueStates.map { st ->
            val kp = kpByCard[st.cardId]
            st.cardId to (masteryByKp[kp] ?: 0f)
        }
        val slots = ReschedulePlanner.plan(cards, now, days)
        val slotMap = slots.associate { it.cardId to it.dueAt }

        val updated = dueStates.map { st ->
            SrsStateEntity(
                cardId = st.cardId,
                ease = st.ease,
                repetitions = st.repetitions,
                intervalDays = st.intervalDays,
                dueDate = slotMap[st.cardId] ?: st.dueDate,
                lapses = st.lapses
            )
        }
        learningDao.upsertSrsStates(updated)
        return Outcome(updated.size, days)
    }

    private fun isSeen(st: SrsStateEntity): Boolean = engine.isSeen(
        SrsState(st.cardId, st.repetitions, st.intervalDays, st.ease, st.lapses, st.dueDate)
    )
}
