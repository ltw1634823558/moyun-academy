package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.ManualWrongEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 错题本读写（v10：自动收集 + 手动加入两个来源）。
 *
 * 单独成用例而不是塞进 ViewModel 的理由：答题页（加题）与错题本页（移出）是
 * 两个 ViewModel，两边各自写一份就会漂移——比如一边忘了 notifyChanged，
 * 错题本列表就不会刷新。
 */
@Singleton
class WrongBookUseCase @Inject constructor(
    private val learningDao: LearningDao,
    private val refresh: DataRefreshSignal
) {
    /**
     * 手动加入错题本。
     *
     * 幂等：同一张卡重复加只是刷新 addedAt（主键 REPLACE），不会出现两行。
     * 返回 true 表示这是一次新加入（界面上「已加入」与实际状态不会说谎）。
     */
    suspend fun add(cardId: String, now: Long = System.currentTimeMillis()): Boolean {
        if (cardId.isBlank()) return false
        val existed = learningDao.isManualWrong(cardId) > 0
        learningDao.addManualWrong(ManualWrongEntity(cardId, now))
        if (!existed) refresh.notifyChanged()
        return !existed
    }

    /** 手动移出。只对手动项生效——自动项（lapses>0）仍只能靠重练答对移出。 */
    suspend fun removeManual(cardId: String): Boolean {
        val removed = learningDao.removeManualWrong(cardId) > 0
        if (removed) refresh.notifyChanged()
        return removed
    }

    /** 卡是否已被手动钉住（答题页可据此显示正确状态，而不是只靠本地点击记忆）。 */
    suspend fun isPinned(cardId: String): Boolean = learningDao.isManualWrong(cardId) > 0
}