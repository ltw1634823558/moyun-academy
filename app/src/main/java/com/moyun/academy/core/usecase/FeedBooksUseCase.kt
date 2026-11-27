package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.room.entity.PlayerItemEntity
import com.moyun.academy.core.domain.BalanceConfig
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.ItemCatalog
import com.moyun.academy.core.model.ScholarGrowth

/**
 * 喂经验书（设计 9.1「经验书作为道具由任务发放」+ 9.2 材料体系，P31）。
 *
 * 吃礼记/诗经/乐府给名士加经验，走 [GrowthEngine.addExp] 同一条经验曲线自动升级。
 * 底线不变：**升级只加属性，绝不碰 mastery**（8.1）——经验书是成长加速器，不是学习的替代品。
 * 战斗结算自动入账的经验（P23）与喂书并存：结算管日常、喂书管补课。
 */
class FeedBooksUseCase(
    private val scholarDao: ScholarDao,
    private val gameDao: GameDao,
    private val engine: GrowthEngine,
    private val configProvider: () -> BalanceConfig = { BalanceConfig.Default }
) {
    data class Outcome(
        val expGained: Int,
        val levelsGained: Int,
        val bookRemaining: Int,
        val growth: ScholarGrowth?
    )

    /**
     * 喂 [count] 本 [itemId] 经验书给名士。
     * @throws IllegalStateException 非经验书 / 持有不足 / 名士不存在（调用方 runCatching 转提示）
     */
    suspend fun feed(scholarId: String, itemId: String, count: Int = 1): Result<Outcome> = runCatching {
        val n = count.coerceIn(1, 99)
        if (!ItemCatalog.isBook(itemId)) error("只能喂经验书")
        val expEach = ItemCatalog.expOf(itemId, configProvider())
        if (expEach <= 0) error("无效的经验书")

        val owned = gameDao.item(itemId)?.count ?: 0
        if (owned < n) error("道具不足（${ItemCatalog.nameOf(itemId)} 持有 $owned，需 $n）")

        val p = scholarDao.progress(scholarId) ?: error("名士进度不存在")
        val before = ScholarGrowth(
            scholarId = p.scholarId, owned = p.owned, level = p.level,
            rank = p.rank, breakthrough = p.breakthrough, skillLevel = p.skillLevel,
            affinity = p.affinity, fragments = p.fragments, starLevel = p.starLevel,
            exp = p.exp, equippedCount = p.equippedCount
        )

        // 先扣书再落盘：扣道具失败时名士经验一行不改，不会出现「免费喂书」。
        gameDao.upsertItems(listOf(PlayerItemEntity(itemId, owned - n)))

        val r = engine.addExp(before, expEach * n)
        scholarDao.upsertProgressOne(p.copy(level = r.growth.level, exp = r.growth.exp))
        Outcome(
            expGained = expEach * n,
            levelsGained = r.growth.level - before.level,
            bookRemaining = owned - n,
            growth = r.growth
        )
    }
}
