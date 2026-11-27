package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.DomainQuestStore
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.RealmEngine
import com.moyun.academy.core.domain.RealmResult
import com.moyun.academy.core.domain.RealmSnapshot
import javax.inject.Inject

/**
 * P12：学者境界数据装配。
 *
 * 只做一件事：从四张已有的真实数据源汇总快照，交给纯函数 [RealmEngine] 算境界。
 * 不写库、不新增存储——备份恢复/清空进度后随数据源实时重算，永不与战绩脱节。
 */
class GetRealmUseCase @Inject constructor(
    private val gameDao: GameDao,
    private val learningDao: LearningDao,
    private val questStore: DomainQuestStore
) {
    suspend operator fun invoke(): RealmResult {
        val logs = gameDao.observeBattleLogsOnce()
        val kps = learningDao.allKps()
        val achievements = gameDao.achievementsOnce()
        val questStars = questStore.load().values.sum()
        val snapshot = RealmSnapshot(
            masteredKps = kps.count { it.mastery >= 0.8f },
            totalKps = kps.size,
            totalCorrect = logs.sumOf { it.correctCount },
            wins = logs.count { it.result == 1 },
            questStars = questStars,
            unlockedAchievements = achievements.count { it.unlocked }
        )
        return RealmEngine.evaluate(snapshot)
    }
}
