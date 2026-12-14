package com.moyun.academy.core.usecase

import androidx.room.withTransaction
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao

/**
 * 清空学习进度（J2 数据重置，裁剪后）。
 *
 * 清除范围：知识点掌握度与等级、SRS 排期、作答记录、自选卡组。
 * 不清除：题库内容（知识点与卡本身）、内容包导入记录。
 *
 * 已移除：书院状态、货币、成就、每日任务、挑战、道具、名士养成、闯关星级
 * （随游戏层删除）。
 */
class ResetProgressUseCase(
    private val learningDao: LearningDao,
    private val gameDao: GameDao,
    private val decks: DeckUseCase,
    private val database: MoyunDatabase
) {
    data class Outcome(
        val kpsReset: Int,
        val srsReset: Int,
        val answersCleared: Int
    )

    suspend operator fun invoke(): Outcome = decks.exclusive {
        database.withTransaction {
            val kps = learningDao.resetKpProgress()
            val srs = learningDao.resetSrs()
            val answers = gameDao.clearBattleAnswers()
            learningDao.clearAllManualWrong()
            decks.clearAllLocked()
            gameDao.clearSettlements()
            gameDao.invalidateDraft()
            Outcome(kps, srs, answers)
        }
    }
}
