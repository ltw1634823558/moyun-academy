package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.room.entity.DrawRecordEntity
import com.moyun.academy.core.data.room.entity.PityCounterEntity
import com.moyun.academy.core.domain.GachaEngine
import com.moyun.academy.core.domain.LeafEconomy
import com.moyun.academy.core.model.DrawResult
import com.moyun.academy.core.model.GachaPool
import com.moyun.academy.core.model.PityCounter
import com.moyun.academy.core.model.Rarity
import kotlin.random.Random

/**
 * Draw（P1-8 / 17.5 / TC-P1-12）：抽卡事务。
 * 纯引擎算结果 → 在 ScholarDao 的一个 Room 事务内完成「扣货币 + 写记录 + 更新保底 + 碎片入账」；
 * 余额不足时整笔回滚，不落任何数据。
 *
 * P24：货币分工按设计方案 11A.4 / 20.2A 落地——单抽花诏令、十连金叶子，
 * 两种货币在同一次事务里一起校验一起扣。
 */
class DrawUseCase(
    private val scholarDao: ScholarDao,
    private val gachaEngine: GachaEngine
) {
    /** 缺的是哪种货币——文案要说得清楚，否则用户拿着 300 花诏令被告知「不足」会以为是 bug。 */
    enum class CurrencyKind { TOKEN, LEAF }

    data class Params(
        val pool: GachaPool,
        val count: Int,
        val tokenCost: Int,                 // 单抽/十连的花诏令消耗（十连为 0）
        val leafCost: Int = LeafEconomy.tenPullCost(count), // 十连的金叶子消耗（单抽为 0）
        val now: Long = System.currentTimeMillis(),
        val rng: Random = Random.Default
    )

    sealed class Result {
        data class Success(val draw: DrawResult) : Result()
        data class InsufficientCurrency(
            val required: Int,
            val kind: CurrencyKind = CurrencyKind.TOKEN
        ) : Result()
    }

    suspend operator fun invoke(params: Params): Result {
        val poolId = params.pool.id
        // 读取保底并注入已拥有集合（用于重复判定）
        val pityEntity = scholarDao.pity(poolId)
        val ownedIds = scholarDao.ownedProgressOnce().map { it.scholarId }.toSet()
        val pity = PityCounter(
            sinceSsr = pityEntity?.sinceSsr ?: 0,
            newbiePulls = pityEntity?.newbiePulls ?: 0,
            newbieGotSsr = pityEntity?.newbieGotSsr ?: false,
            newbieGotUr = pityEntity?.newbieGotUr ?: false,
            ownedScholarIds = ownedIds
        )
        val draw = gachaEngine.draw(params.pool, params.count, pity, params.rng)

        val records = draw.items.map { item ->
            DrawRecordEntity(
                poolId = poolId, scholarId = item.scholarId,
                isDuplicate = !item.isNew, drawnAt = params.now
            )
        }
        // 重复名士的碎片增量
        val fragments = draw.items.filter { !it.isNew }
            .groupingBy { it.scholarId }.eachCount()
            .mapValues { (scholarId, times) -> times * fragmentPerDup(rarityOf(scholarId, params.pool)) }
        val newPity = PityCounterEntity(
            poolId = poolId, sinceSsr = draw.pity.sinceSsr,
            newbiePulls = draw.pity.newbiePulls,
            newbieGotSsr = draw.pity.newbieGotSsr,
            newbieGotUr = draw.pity.newbieGotUr
        )
        val committed = scholarDao.commitDraw(
            tokenCost = params.tokenCost,
            leafCost = params.leafCost,
            records = records,
            newPity = newPity,
            fragmentGains = fragments
        )
        // 事务只有「货币充足 / 不足」两种结局；至于是哪一种不足，调用方按本次消耗自行判定。
        return if (committed) Result.Success(draw)
        else if (params.leafCost > 0) Result.InsufficientCurrency(params.leafCost, CurrencyKind.LEAF)
        else Result.InsufficientCurrency(params.tokenCost, CurrencyKind.TOKEN)
    }

    private fun rarityOf(scholarId: String, pool: GachaPool): Rarity =
        pool.members.firstOrNull { it.scholarId == scholarId }?.rarity ?: Rarity.R

    /** 重复转碎片（11A.5，自定设计值；UR120/SSR80 等为量级参考，集中可调）。 */
    private fun fragmentPerDup(rarity: Rarity): Int = when (rarity) {
        Rarity.UR -> 120
        Rarity.SSR -> 80
        Rarity.SR -> 30
        Rarity.R -> 10
    }
}
