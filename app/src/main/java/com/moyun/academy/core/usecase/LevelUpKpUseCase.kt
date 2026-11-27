package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.LearningDao

/**
 * LevelUpKp（P1-8 / 第 5 节升级判定）：KP 升级检定——
 * 连续答对 N 次 + mastery 达阈值 + 抽该级 2-3 题全对，才提升 currentLevel。
 * 检定失败不降级（防练习波动）。 mastery 由 SettleBattle 持续累积。
 */
class LevelUpKpUseCase(private val learningDao: LearningDao) {
    data class Params(
        val kpId: String,
        val consecutiveCorrect: Int,
        val examAllCorrect: Boolean,
        val masteryThreshold: Float = 0.8f,
        val requiredStreak: Int = 3
    )

    /** 返回是否升级成功。 */
    suspend operator fun invoke(params: Params): Boolean {
        val kp = learningDao.kp(params.kpId) ?: return false
        if (kp.currentLevel >= kp.targetLevel) return false
        if (kp.mastery < params.masteryThreshold) return false
        if (params.consecutiveCorrect < params.requiredStreak) return false
        if (!params.examAllCorrect) return false
        learningDao.updateKpProgress(kp.kpId, kp.mastery, kp.currentLevel + 1)
        return true
    }
}
