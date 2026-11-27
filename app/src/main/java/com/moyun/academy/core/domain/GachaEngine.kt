package com.moyun.academy.core.domain

import com.moyun.academy.core.model.*
import kotlin.random.Random

/**
 * 抽卡引擎（设计方案 11A.5 + 17.5，Q8 调整值）：
 * 纯函数，注入 RNG 便于复现与测试；引擎只算结果，不读写库、不判断卡池开放时间
 * （卡池 is_open 是数据属性，恒 true）。
 *
 * 规则优先级（11A.5）：
 *  1) 新手池前 10 抽必得 1 名 SSR、前 20 抽必得 1 名 UR（仅新手池）
 *  2) 连续 20 抽未出 SSR，第 21 抽必出 SSR（全池）
 *  3) 十连至少 1 名 SSR 及以上（全池）
 *  4) 其余按 UR4/SSR16/SR32/R48 权重
 * 重复抽取转碎片。
 */
class GachaEngine(private val configProvider: () -> BalanceConfig) {

    /** 固定配置构造（单测）；DI 走函数式构造以支持 P2-6 运行时重载配置。 */
    constructor(config: BalanceConfig = BalanceConfig.Default) : this({ config })

    private val config: BalanceConfig get() = configProvider()

    /**
     * 纯函数：给定池、抽数、保底状态与随机源，返回结果；不访问数据库。
     * @param owned 当前已拥有名士 id 集合，用于判定重复转碎片。
     */
    fun draw(
        pool: GachaPool,
        count: Int,
        pity: PityCounter,
        rng: Random,
        owned: Set<String> = pity.ownedScholarIds
    ): DrawResult {
        require(count > 0) { "抽数必须为正" }
        val pulled = mutableListOf<String>()
        val items = mutableListOf<DrawItem>()
        var sinceSsr = pity.sinceSsr
        var newbiePulls = pity.newbiePulls
        var newbieGotSsr = pity.newbieGotSsr
        var newbieGotUr = pity.newbieGotUr
        val ownedNow = owned.toMutableSet()
        var batchHasSsrPlus = false

        repeat(count) { i ->
            val totalPullIndex = newbiePulls // 抽之前的累计次数（新手池保底用）
            val rarity = resolveRarity(
                pool = pool,
                rng = rng,
                sinceSsr = sinceSsr,
                batchIndex = i,
                batchSize = count,
                batchHasSsrPlus = batchHasSsrPlus,
                newbiePullIndex = totalPullIndex,
                newbieGotSsr = newbieGotSsr,
                newbieGotUr = newbieGotUr
            )
            val scholarId = pickScholarByRarity(pool, rarity, rng)
            // isNew 基于「抽到之前」的拥有集合判定；随后无论新旧都加入集合，
            // 这样同一次十连内再次抽到同一名士也能正确转碎片。
            val isNew = scholarId !in ownedNow
            val fragment = if (isNew) 0 else config.fragmentByRarity[rarity] ?: 0
            ownedNow.add(scholarId)

            pulled += scholarId
            items += DrawItem(scholarId, rarity, isNew, fragment)

            // 更新保底计数
            val isSsrPlus = rarity == Rarity.SSR || rarity == Rarity.UR
            sinceSsr = if (isSsrPlus) 0 else sinceSsr + 1
            batchHasSsrPlus = batchHasSsrPlus || isSsrPlus
            if (pool.isNewbie) {
                newbiePulls += 1
                if (isSsrPlus) newbieGotSsr = true
                if (rarity == Rarity.UR) newbieGotUr = true
            }
        }

        val duplicates = items.filter { !it.isNew }.map { it.scholarId }
        val newPity = pity.copy(
            sinceSsr = sinceSsr,
            newbiePulls = newbiePulls,
            newbieGotSsr = newbieGotSsr,
            newbieGotUr = newbieGotUr,
            ownedScholarIds = ownedNow
        )
        return DrawResult(pulled, duplicates, newPity, items)
    }

    /** 判定本次稀有度。保底优先级见类注释。 */
    private fun resolveRarity(
        pool: GachaPool,
        rng: Random,
        sinceSsr: Int,
        batchIndex: Int,
        batchSize: Int,
        batchHasSsrPlus: Boolean,
        newbiePullIndex: Int,
        newbieGotSsr: Boolean,
        newbieGotUr: Boolean
    ): Rarity {
        // 1) 新手池保底：第 10 抽必得 SSR（index 9），第 20 抽必得 UR（index 19）
        if (pool.isNewbie) {
            if (newbiePullIndex == config.newbieUrGuarantee - 1 && !newbieGotUr) {
                return Rarity.UR
            }
            if (newbiePullIndex == config.newbieSsrGuarantee - 1 && !newbieGotSsr) {
                return Rarity.SSR
            }
        }
        // 2) SSR 软/硬保底：连续 20 抽未出 SSR，下一抽必出
        if (sinceSsr >= config.ssrPityThreshold) return Rarity.SSR
        // 3) 十连保底：批量最后一抽仍无 SSR+，强制 SSR
        if (batchSize == config.tenPullGuaranteeCount &&
            batchIndex == config.tenPullGuaranteeCount - 1 && !batchHasSsrPlus) {
            return Rarity.SSR
        }
        // 4) 权重抽取
        return rollRarity(rng)
    }

    /** 按 UR4/SSR16/SR32/R48 权重掷一次。public 便于大样本分布单测。 */
    fun rollRarity(rng: Random): Rarity {
        val r = rng.nextFloat()
        return when {
            r < config.rateUr -> Rarity.UR
            r < config.rateUr + config.rateSsr -> Rarity.SSR
            r < config.rateUr + config.rateSsr + config.rateSr -> Rarity.SR
            else -> Rarity.R
        }
    }

    /** 在池内按稀有度筛选成员，再按 weight 加权选一名。 */
    private fun pickScholarByRarity(pool: GachaPool, rarity: Rarity, rng: Random): String {
        val candidates = pool.members.filter { it.rarity == rarity }
        require(candidates.isNotEmpty()) {
            "卡池 ${pool.id} 缺少 $rarity 稀有度名士，无法完成抽取（请补齐内容配置）"
        }
        val total = candidates.sumOf { it.weight }
        var roll = rng.nextInt(total)
        for (m in candidates) {
            if (roll < m.weight) return m.scholarId
            roll -= m.weight
        }
        return candidates.last().scholarId // 兜底：浮点/边界误差
    }
}
