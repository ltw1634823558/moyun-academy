package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import com.moyun.academy.core.model.SrsState

/**
 * 把当前到期卡分摊到未来 N 天（默认 7 天），缓解复习债堆积。
 * 只改 dueDate，不动掌握度与 lapses，因此不影响学习底线的判定。
 */
class RescheduleUseCase(private val learningDao: LearningDao) {

    data class Outcome(val rescheduled: Int, val days: Int)

    suspend operator fun invoke(now: Long = System.currentTimeMillis(), days: Int = 7): Outcome {
        val dueStates = learningDao.allSrs().filter { it.dueDate <= now }
        if (dueStates.isEmpty()) return Outcome(0, days)

        val kpByCard = learningDao.allCards().associate { it.cardId to it.kpId }
        val masteryByKp = learningDao.allKps().associate { it.kpId to it.mastery }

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
}
