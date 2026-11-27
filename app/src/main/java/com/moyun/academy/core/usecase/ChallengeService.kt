package com.moyun.academy.core.usecase

import com.moyun.academy.core.domain.ItemEconomy
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.ChallengeEntity
import com.moyun.academy.core.data.room.entity.CurrencyEntity
import com.moyun.academy.core.domain.ChallengeCatalog
import com.moyun.academy.core.domain.ChallengeEngine
import com.moyun.academy.core.domain.ChallengeMetrics
import com.moyun.academy.core.domain.ChallengeThemeEngine
import com.moyun.academy.core.model.Challenge
import com.moyun.academy.core.model.Domain

/**
 * 周/月挑战（设计 11 节，P30）：主题化周期目标的生成、进度回填与领取。
 *
 * 职责（与 [DailyQuestService] 同构）：
 *  ① [ensurePeriod]：当前周/月挑战不存在则生成——**周主题在建行时冻结**
 *     （选平均掌握度最弱领域，定向补齐薄弱领域；中途变强不换题，避免换题抹进度）；
 *  ② [refresh]：用真实答题记录（`battle_answers`）回填进度，不自动发奖；
 *  ③ [claim]：达标后显式领取花诏令，幂等（claimed 后不重复发）。
 *
 * 反作弊底线（设计 11 节）：奖励入口必须经过答题——进度只认 battle_answers
 * （战斗/复习写入；专项练习/自测/检定不留记录，不计进度，与每日任务/连对同口径）。
 * 周期行按 periodKey 保留为历史（同 achievements 周行），无需重置逻辑。
 */
class ChallengeService(
    private val gameDao: GameDao,
    private val learningDao: LearningDao
) {

    /** 当前周期（周 + 月）的挑战行。 */
    data class Outcome(val challenges: List<Challenge>, val tokenGranted: Int = 0) {
        val claimableCount: Int get() = challenges.count { it.claimable }
    }

    /** 只补齐当前周/月的挑战行（不动进度），供启动引导调用。幂等。 */
    suspend fun ensurePeriod(now: Long = System.currentTimeMillis()): List<Challenge> {
        val weekKey = Week.key(now)
        val monthKey = monthKey(now)

        if (gameDao.challengesOf(weekKey).isEmpty()) {
            val theme = ChallengeThemeEngine.pickTheme(weekKey, domainMastery())
            val defs = ChallengeCatalog.themedWeekly(weekKey, theme)
            // 建行时不带进度；createdAt 落在本周期起点（历史行可追溯归属）
            gameDao.upsertChallenges(
                ChallengeEngine.evaluate(defs, emptyMap(), emptyList(), now = weekStart(now))
                    .map { it.toEntity() }
            )
        }
        if (gameDao.challengesOf(monthKey).isEmpty()) {
            val defs = ChallengeCatalog.monthly(monthKey)
            gameDao.upsertChallenges(
                ChallengeEngine.evaluate(defs, emptyMap(), emptyList(), now = monthStart(now))
                    .map { it.toEntity() }
            )
        }
        return current(now)
    }

    /**
     * 补齐 + 用真实答题记录回填进度（不自动发奖）。
     * 战斗结算与主页刷新时调用；进度以 battle_answers 为唯一真相源。
     */
    suspend fun refresh(now: Long = System.currentTimeMillis()): Outcome {
        val weekKey = Week.key(now)
        val monthKey = monthKey(now)
        val rows = ensurePeriod(now)

        val cardDomain = learningDao.allCards().associate { it.cardId to it.kpId.take(2) }
        val weekAnswers = gameDao.answersSince(weekStart(now))
            .map { ChallengeMetrics.Answer(it.battleId, it.cardId, it.correct) }
        val monthAnswers = gameDao.answersSince(monthStart(now))
            .map { ChallengeMetrics.Answer(it.battleId, it.cardId, it.correct) }

        val metrics = mutableMapOf<String, Int>()
        rows.forEach { row ->
            metrics[row.id] = when {
                row.id.startsWith("wch_") && row.themeDomain != null && row.id.endsWith("_correct") ->
                    ChallengeMetrics.themeCorrect(weekAnswers, cardDomain, row.themeDomain)
                row.id.startsWith("wch_") && row.themeDomain != null && row.id.endsWith("_battles") ->
                    ChallengeMetrics.themeBattles(weekAnswers, cardDomain, row.themeDomain)
                row.id == "mch_${monthKey}_correct" ->
                    ChallengeMetrics.monthCorrect(monthAnswers)
                row.id == "mch_${monthKey}_breadth" ->
                    ChallengeMetrics.monthDomains(monthAnswers, cardDomain)
                else -> row.progress
            }
        }

        // evaluate 会把 metrics 封顶到 target、继承 claimed/createdAt
        val updated = ChallengeEngine.evaluate(
            defsFromRows(rows), metrics, rows, now
        )
        gameDao.upsertChallenges(updated.map { it.toEntity() })
        return Outcome(updated)
    }

    /**
     * 领取已达标挑战的花诏令 + 随发道具（P39：周挑战发诗经、月度攻坚发乐府、博闻发金纹）。
     * @return 实际发放花诏令数量；未达标或已领取返回 0（调用方据此给提示）。
     */
    suspend fun claim(id: String): Int {
        val row = gameDao.challenge(id) ?: return 0
        if (row.claimed || row.progress < row.target || row.target <= 0) return 0
        gameDao.upsertChallenges(listOf(row.copy(claimed = true)))
        val currency = gameDao.currency() ?: CurrencyEntity()
        gameDao.upsertCurrency(currency.copy(token = currency.token + row.rewardToken))
        // P31 金纹（博闻之月）+ P39 诗经/乐府（周挑战/月度攻坚）：设计 9.2 经验书来源表收口
        runCatching { gameDao.grantItems(ItemEconomy.challengeDrop(id)) }
        return row.rewardToken
    }

    /** 当前周 + 当前月的挑战行（历史周期不出现在日常 UI）。 */
    suspend fun current(now: Long = System.currentTimeMillis()): List<Challenge> =
        (gameDao.challengesOf(Week.key(now)) + gameDao.challengesOf(monthKey(now)))
            .sortedBy { it.id }
            .map { it.toModel() }

    /** 行 → 定义投影（evaluate 的入参；行本身就是定义的持久化形态）。 */
    private fun defsFromRows(rows: List<Challenge>) = rows.map {
        com.moyun.academy.core.domain.ChallengeDef(
            id = it.id, periodKey = it.periodKey, periodType = it.periodType,
            title = it.title, description = it.description, themeDomain = it.themeDomain,
            target = it.target, rewardToken = it.rewardToken
        )
    }

    /** 各领域平均掌握度（0..1；无 KP 的领域缺项=0，主题选取视为最弱优先补白）。 */
    private suspend fun domainMastery(): Map<Domain, Float> =
        learningDao.allKps()
            .groupBy { Domain.from(it.kpId.take(2)) }
            .mapValues { (_, kps) -> kps.map { it.mastery }.average().toFloat() }

    private fun ChallengeEntity.toModel() = Challenge(
        id = id, periodKey = periodKey, periodType = periodType,
        title = title, description = description, themeDomain = themeDomain,
        target = target, progress = progress, rewardToken = rewardToken,
        claimed = claimed, createdAt = createdAt
    )

    private fun Challenge.toEntity() = ChallengeEntity(
        id = id, periodKey = periodKey, periodType = periodType,
        title = title, description = description, themeDomain = themeDomain,
        target = target, progress = progress, rewardToken = rewardToken,
        claimed = claimed, createdAt = createdAt
    )

    companion object {
        /** 月键 yyyy-MM（跟随系统时区）。 */
        fun monthKey(now: Long): String {
            val c = java.util.Calendar.getInstance()
            c.timeInMillis = now
            return "%04d-%02d".format(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1)
        }

        /** 本地时区本月 1 日 00:00 时间戳。 */
        fun monthStart(now: Long): Long {
            val c = java.util.Calendar.getInstance()
            c.timeInMillis = now
            c.set(java.util.Calendar.DAY_OF_MONTH, 1)
            c.set(java.util.Calendar.HOUR_OF_DAY, 0)
            c.set(java.util.Calendar.MINUTE, 0)
            c.set(java.util.Calendar.SECOND, 0)
            c.set(java.util.Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }

        /** 周起点（ISO 周，周一）。与 AchievementService.Week 同口径。 */
        fun weekStart(now: Long): Long = Week.startMillis(now)
    }
}
