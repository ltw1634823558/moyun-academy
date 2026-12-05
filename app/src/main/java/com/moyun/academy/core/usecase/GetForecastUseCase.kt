package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.UnlockScope
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.DueEntry
import com.moyun.academy.core.domain.ForecastEngine
import com.moyun.academy.core.domain.ForecastResult
import com.moyun.academy.core.domain.QuestionEngine
import com.moyun.academy.core.model.SrsState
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
 *
 * 口径与首页「待复习」一致：只算**学过且取得到**的卡。
 * 从没见过的卡是新卡（每局按节奏放行，不是必须完成的负荷）；
 * 未解锁知识点下的卡当前复习不到。两者混进来时，首装第二天就会显示「逾期一千多」。
 */
class GetForecastUseCase @Inject constructor(
    private val learningDao: LearningDao
) {
    private val engine = QuestionEngine()

    suspend operator fun invoke(
        now: Long = System.currentTimeMillis(),
        days: Int = ForecastEngine.DEFAULT_DAYS
    ): ForecastResult {
        val unlocked = UnlockScope.unlockedKpIds(
            learningDao.allKps(),
            UnlockScope.prereqsByKp(learningDao.allPrereqs())
        )
        val kpOfCard = learningDao.cardKpRows().associate { it.cardId to it.kpId }
        val entries = learningDao.allSrs()
            .filter { kpOfCard[it.cardId] in unlocked }
            .filter { engine.isSeen(SrsState(it.cardId, it.repetitions, it.intervalDays, it.ease, it.lapses, it.dueDate)) }
            .map {
                DueEntry(
                    cardId = it.cardId,
                    dueAt = it.dueDate,
                    lapses = it.lapses
                )
            }
        return ForecastEngine.evaluate(entries, localDayStart(now), days)
    }
}
