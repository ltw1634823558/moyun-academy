package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.DomainQuestStore
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.room.entity.CurrencyEntity
import com.moyun.academy.core.data.room.entity.PlayerStateEntity

/**
 * 重置学习进度（P3 数据运维）。
 *
 * 语义明确：**只清进度，不删题库**——知识点、卡片、内容包、已拥有名士全部保留，
 * 避免「清空后无题可练/无法编队」的坑；AI 生成的草稿卡一并清理，防止残留脏数据。
 */
class ResetProgressUseCase(
    private val learningDao: LearningDao,
    private val gameDao: GameDao,
    private val scholarDao: ScholarDao,
    private val dailyQuests: DailyQuestService,
    private val questStore: DomainQuestStore,
    private val decks: DeckUseCase
) {
    data class Outcome(
        val kpsReset: Int,
        val srsReset: Int,
        val battlesCleared: Int,
        val scholarsReset: Int
    )

    suspend operator fun invoke(now: Long = System.currentTimeMillis()): Outcome {
        val kps = learningDao.resetKpProgress()
        val srs = learningDao.resetSrs()

        gameDao.clearBattleAnswers()
        val battles = gameDao.clearBattleLogs()
        gameDao.clearAchievements()
        gameDao.clearQuests()
        gameDao.clearChallenges() // P30：周期挑战是答题累计进度，重置一并清（历史行同清，口径同 achievements）
        gameDao.clearItems()      // P31：养成道具是答题产出，重置一并清（口径同货币）
        questStore.clear() // P8：闯关星级一并清空（也是「进度」）

        val scholars = scholarDao.resetScholarGrowth()
        scholarDao.clearPity()

        // 货币回到初始值（与首次启动一致），避免重置后仍有大量花诏令
        gameDao.upsertCurrency(CurrencyEntity())

        // P21：书院状态一并归零——等级由战斗记录累积而来，战斗记录已清空，等级不能留在原处，
        // 否则会出现「0 战绩却有 Lv.20」的自相矛盾。
        gameDao.upsertPlayerState(PlayerStateEntity())

        // P22：卡组是「针对这批知识点的学习计划」，进度清零后留着它只会指着一堆 0% 的组，
        // 跟着一起清（知识点本身不删，重建时照常能选到）。
        decks.clearAll()

        // 当日任务立刻按新状态重建，避免主页出现「昨天的进度」
        dailyQuests.refresh(now)

        return Outcome(kpsReset = kps, srsReset = srs, battlesCleared = battles, scholarsReset = scholars)
    }
}
