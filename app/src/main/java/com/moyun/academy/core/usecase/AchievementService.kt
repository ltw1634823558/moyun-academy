package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.room.entity.CurrencyEntity
import com.moyun.academy.core.data.toEntity
import com.moyun.academy.core.data.toModel
import com.moyun.academy.core.domain.AchievementCatalog
import com.moyun.academy.core.domain.AchievementEngine
import com.moyun.academy.core.domain.AchievementSnapshot
import com.moyun.academy.core.model.Achievement
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.WeekFields

/**
 * 成就刷新与发奖（P2-5）。
 *
 * 职责：① 从 Room 汇总统计快照；② 调纯函数引擎判定；③ 写回 achievements；
 * ④ 对新解锁项发放花诏令。**幂等**：重复调用不会重复发奖（unlocked 标记为真后不再计入 newlyUnlocked）。
 */
class AchievementService(
    private val gameDao: GameDao,
    private val learningDao: LearningDao,
    private val scholarDao: ScholarDao,
    private val getHabit: GetHabitUseCase   // P16：连续复习成就的历史最长连续天数来源
) {
    data class Outcome(
        val newlyUnlocked: List<Achievement> = emptyList(),
        val tokenGranted: Int = 0
    ) {
        val isEmpty: Boolean get() = newlyUnlocked.isEmpty()
    }

    suspend fun refresh(now: Long = System.currentTimeMillis()): Outcome {
        val logs = gameDao.observeBattleLogsOnce()
        val kps = learningDao.allKps()
        val progresses = scholarDao.observeProgressOnce()
        val weekStart = Week.startMillis(now)

        // P16：连续复习成就里程碑取历史最长连续（曾达成即算，断签不回退进度）。
        // 装配失败不影响其余成就；longestStreak=0 时该成就停在 0/7。
        val longestStreak = runCatching { getHabit(now).longestStreak }.getOrDefault(0)

        val snapshot = AchievementSnapshot(
            totalBattles = logs.size,
            wins = logs.count { it.result == 1 },
            totalCorrect = logs.sumOf { it.correctCount },
            bestCombo = logs.maxOfOrNull { it.maxCombo } ?: 0,
            perfectBattles = logs.count {
                it.result == 1 && it.cardCount > 0 && it.correctCount >= it.cardCount
            },
            totalDraws = scholarDao.drawCount(),
            masteredKps = kps.count { it.mastery >= 0.8f },
            maxStar = progresses.maxOfOrNull { it.starLevel } ?: 0,
            longestStreak = longestStreak,
            weekCorrect = logs.filter { it.endedAt >= weekStart }.sumOf { it.correctCount },
            weekBattles = logs.count { it.endedAt >= weekStart },
            // P30：设计 11 节「首次点亮 L4 / 单域 100 KP」+ 图鉴收集完成度
            maxKpLevel = kps.maxOfOrNull { it.currentLevel } ?: 0,
            maxDomainLit = kps.filter { it.mastery >= 0.8f }
                .groupBy { it.kpId.take(2) }.maxOfOrNull { it.value.size } ?: 0,
            // 收录 = battle_answers 中答过 ≥1 次的卡（与挑战/连对同口径：只认真实答题）
            cardsCollected = gameDao.answersSince(0L).map { it.cardId }.toSet().size
        )

        val defs = AchievementCatalog.all(Week.key(now))
        val update = AchievementEngine.evaluate(
            defs = defs,
            snapshot = snapshot,
            existing = gameDao.achievementsOnce().map { it.toModel() },
            now = now
        )
        gameDao.upsertAchievements(update.items.map { it.toEntity() })

        val rewardById = defs.associate { it.id to it.rewardToken }
        val granted = update.newlyUnlocked.sumOf { rewardById[it.id] ?: 0 }
        if (granted > 0) {
            val currency = gameDao.currency() ?: CurrencyEntity()
            gameDao.upsertCurrency(currency.copy(token = currency.token + granted))
        }
        return Outcome(update.newlyUnlocked, granted)
    }
}

/** 周键与周起点（ISO 周，周一为起点，跟随系统时区）。 */
internal object Week {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun key(now: Long): String {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val fields = WeekFields.ISO
        val year = date.get(fields.weekBasedYear())
        val week = date.get(fields.weekOfWeekBasedYear())
        return "${year}W%02d".format(week)
    }

    fun startMillis(now: Long): Long {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return date.with(DayOfWeek.MONDAY).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}
