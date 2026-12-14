package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.domain.HabitDay
import com.moyun.academy.core.domain.HabitEngine
import com.moyun.academy.core.domain.HabitResult
import java.time.ZoneId
import javax.inject.Inject

/**
 * P15 研习台账装配：从真实逐题作答（battle_answers.answeredAt）聚合出习惯数据。
 *
 * 只读：不改 SRS / 战绩 / 任何持久化数据。作答时间戳按设备本地时区归到 epochDay，
 * 再交给纯领域 [HabitEngine] 计算——本 UseCase 只负责「时间 → 日」的换算与聚合。
 */
class GetHabitUseCase @Inject constructor(
    private val gameDao: GameDao
) {
    suspend operator fun invoke(
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        history: List<com.moyun.academy.core.data.room.entity.HistoryRow>? = null
    ): HabitResult {
        val days = (history ?: gameDao.history()).map { HabitDay(epochDayOf(it.answeredAt, zone), 1) }
        val todayEpochDay = epochDayOf(now, zone)
        return HabitEngine.evaluate(days, todayEpochDay)
    }

    companion object {
        /** epoch 毫秒 → 本地时区的 epochDay；与 P37 学习曲线共用同一换算口径。 */
        internal fun epochDayOf(timestampMs: Long, zone: ZoneId): Long =
            EpochDays.of(timestampMs, zone)
    }
}
