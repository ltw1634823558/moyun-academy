package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.domain.LearningCurveEngine
import java.time.ZoneId
import javax.inject.Inject

/**
 * P37 学习曲线装配：把真实逐题作答（battle_answers）按本地时区归到自然周。
 *
 * 只读：不写库、不修改 SRS/掌握度；纯领域计算在 [LearningCurveEngine]，
 * 本用例只负责「毫秒时间戳 → epochDay」的换算与 DAO 读取。
 */
class GetLearningCurveUseCase @Inject constructor(
    private val gameDao: GameDao
) {
    suspend operator fun invoke(
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        weeks: Int = LearningCurveEngine.DEFAULT_WEEKS,
        history: List<com.moyun.academy.core.data.room.entity.HistoryRow>? = null
    ): LearningCurveEngine.Result {
        val todayEpochDay = EpochDays.of(now, zone)
        val answers = (history ?: gameDao.history()).map {
            LearningCurveEngine.Answer(
                epochDay = EpochDays.of(it.answeredAt, zone),
                correct = it.correct
            )
        }
        return LearningCurveEngine.evaluate(answers, todayEpochDay, weeks)
    }
}
