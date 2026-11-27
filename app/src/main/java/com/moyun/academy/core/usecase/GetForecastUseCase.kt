package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.DueEntry
import com.moyun.academy.core.domain.ForecastEngine
import com.moyun.academy.core.domain.ForecastResult
import java.util.Calendar
import javax.inject.Inject

/** 本地「今日零点」epoch 毫秒；抽出以便单测验证时区/跨日边界。 */
internal fun localDayStart(now: Long): Long = Calendar.getInstance().apply {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * P13：复习负荷预测数据装配。
 *
 * 只读 allSrs() 的真实排期，交给纯函数 [ForecastEngine] 投影；
 * 不写库、不新增存储——分摊/答题后 SRS 变化会随 DataRefreshSignal 自动反映到曲线上。
 */
class GetForecastUseCase @Inject constructor(
    private val learningDao: LearningDao
) {
    suspend operator fun invoke(
        now: Long = System.currentTimeMillis(),
        days: Int = ForecastEngine.DEFAULT_DAYS
    ): ForecastResult {
        val entries = learningDao.allSrs().map {
            DueEntry(
                cardId = it.cardId,
                dueAt = it.dueDate,
                lapses = it.lapses
            )
        }
        return ForecastEngine.evaluate(entries, localDayStart(now), days)
    }
}
