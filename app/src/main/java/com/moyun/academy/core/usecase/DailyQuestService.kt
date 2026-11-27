package com.moyun.academy.core.usecase

import com.moyun.academy.core.domain.ItemEconomy
import com.moyun.academy.core.data.StaticContent
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.entity.CurrencyEntity
import com.moyun.academy.core.data.room.entity.DailyQuestEntity

/**
 * 每日任务（第 8 节：全部绑定真实复习行为，不做「登录即领」）。
 *
 * 修复 P1 遗留缺陷：
 *  ① 任务只在首次启动生成 → 跨天后主页显示「任务生成中」；
 *  ② 进度从未写入 → 永远 0/N；
 *  ③ 达标没有发奖入口。
 * 现在统一由 [refresh] 负责：确保当天任务存在 → 用真实战斗/答题数据回填进度 → 达标即发花诏令。
 * 幂等：已 claimed 的任务不会二次发奖。
 */
class DailyQuestService(private val gameDao: GameDao) {

    data class Outcome(
        val quests: List<DailyQuestEntity>,
        val tokenGranted: Int
    )

    /** 只补齐当天任务行（不动进度），供启动引导调用。 */
    suspend fun ensureToday(now: Long = System.currentTimeMillis()): List<DailyQuestEntity> {
        val today = dayStart(now)
        val existing = gameDao.questsOf(today)
        if (existing.isNotEmpty()) return existing
        val quests = catalog(today)
        gameDao.upsertQuests(quests)
        return quests
    }

    /**
     * 补齐 + 回填真实进度（不自动发奖）。战斗结算与主页刷新时调用。
     *
     * 改动（P3 学习闭环）：过去达标即静默发奖，用户看不到「我完成了什么」；
     * 现在达标只把任务标记为「可领取」，由 [claim] 显式领取，主页给出可见的反馈按钮。
     * 幂等性不变：claimed 为真后 [claim] 不会重复发奖。
     */
    suspend fun refresh(now: Long = System.currentTimeMillis()): Outcome {
        val today = dayStart(now)
        val current = ensureToday(now)

        val answers = gameDao.answersSince(today)
        val todayLogs = gameDao.observeBattleLogsOnce().filter { it.endedAt >= today }

        val reviewedCards = answers.map { it.cardId }.distinct().size
        val bestCombo = todayLogs.maxOfOrNull { it.maxCombo } ?: 0
        val enemyCards = answers.filter { !it.correct }.map { it.cardId }.distinct().size

        val updated = current.map { q ->
            val actual = when {
                q.id.startsWith(PREFIX_REVIEW) -> reviewedCards
                q.id.startsWith(PREFIX_COMBO) -> bestCombo
                q.id.startsWith(PREFIX_ENEMY) -> enemyCards
                else -> q.progress
            }
            val progress = actual.coerceAtMost(q.target)
            q.copy(progress = progress)
        }
        gameDao.upsertQuests(updated)
        return Outcome(updated, tokenGranted = 0)
    }

    /**
     * 领取已达标任务的花诏令。
     * @return 实际发放数量；未达标或已领取返回 0（调用方据此给提示）。
     */
    suspend fun claim(questId: String, now: Long = System.currentTimeMillis()): Int {
        val today = dayStart(now)
        val quest = gameDao.questsOf(today).firstOrNull { it.id == questId } ?: return 0
        if (quest.claimed || quest.progress < quest.target) return 0
        gameDao.upsertQuests(listOf(quest.copy(claimed = true)))
        val currency = gameDao.currency() ?: CurrencyEntity()
        gameDao.upsertCurrency(currency.copy(token = currency.token + quest.rewardToken))
        // P31：任务随发养成道具（设计 9.2「经验书/玉樱来源=任务」）——
        // 每条达标任务发礼记 ×1，「宿敌卡」任务额外发银纹玉樱 ×1。
        runCatching { gameDao.grantItems(ItemEconomy.questDrop(questId.startsWith(PREFIX_ENEMY))) }
        return quest.rewardToken
    }

    private fun catalog(day: Long): List<DailyQuestEntity> = listOf(
        DailyQuestEntity(
            id = "$PREFIX_REVIEW$day", title = "完成 5 张到期卡复习",
            target = 5, rewardToken = StaticContent.TOKEN_PER_DRAW * 5,
            rewardGold = 0, questDate = day
        ),
        DailyQuestEntity(
            id = "$PREFIX_COMBO$day", title = "单场达成 3 连击",
            target = 3, rewardToken = StaticContent.TOKEN_PER_DRAW * 3,
            rewardGold = 0, questDate = day
        ),
        DailyQuestEntity(
            id = "$PREFIX_ENEMY$day", title = "复习 2 张宿敌卡（易错项）",
            target = 2, rewardToken = StaticContent.TOKEN_PER_DRAW * 2,
            rewardGold = 0, questDate = day
        )
    )

    companion object {
        const val PREFIX_REVIEW = "q_review_"
        const val PREFIX_COMBO = "q_combo_"
        const val PREFIX_ENEMY = "q_enemy_"

        /** 本地时区当天 00:00 时间戳。 */
        fun dayStart(now: Long): Long {
            val c = java.util.Calendar.getInstance()
            c.timeInMillis = now
            c.set(java.util.Calendar.HOUR_OF_DAY, 0)
            c.set(java.util.Calendar.MINUTE, 0)
            c.set(java.util.Calendar.SECOND, 0)
            c.set(java.util.Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
    }
}
