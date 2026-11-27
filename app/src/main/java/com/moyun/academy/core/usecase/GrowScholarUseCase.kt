package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.domain.EquipRules
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.model.GrowthEvent
import com.moyun.academy.core.model.ScholarGrowth

/**
 * 四轨养成写库（P1-10 / TC-P1-14，Q10 全做）：
 *  升级 / 升阶 / 突破 / 好感 + 掌握度进化，均由纯 GrowthEngine 决策，结果写回 scholar_progress。
 *  底线：升阶/突破只加属性，绝不提升 mastery；唯一涨战力真路径是「掌握度进化」且需检定通过。
 *
 *  材料口径：
 *  - 升级：经验来自战斗结算（P23 起真实入账，达阈值自动升级，见 [SettleBattleUseCase]）
 *    或喂经验书（P31，[FeedBooksUseCase]，设计 9.1「经验书作为道具由任务发放」）；
 *  - 升阶：满级 + 擅长知识点全部掌握≥50%（装备位）+ **金币**（设计方案 9.1）；
 *  - 突破：同名士碎片 + **玉樱**（P31 纠偏：设计 9.2「R/SR/SSR 用银纹、UR 用金纹」——
 *    此前把 `breakthroughJade` 的成本错当花诏令扣除，花诏令是单抽货币不该挪用）；
 *  - 好感：**只能来自答题**（P25）——结算时答对该名士主领域的题才 +2，见 [SettleBattleUseCase]。
 */
class GrowScholarUseCase(
    private val scholarDao: ScholarDao,
    private val gameDao: GameDao,
    private val learningDao: LearningDao,
    private val engine: GrowthEngine,
    private val academy: AcademyProgressUseCase
) {
    sealed class Result {
        data class Ok(val growth: ScholarGrowth, val events: List<GrowthEvent>) : Result()
        data class Fail(val reason: String, val growth: ScholarGrowth) : Result()
    }

    /** 详情页用的养成快照：装备位与升阶条件都由真实数据算好，UI 不再自己猜。 */
    data class GrowthInfo(
        val level: Int,
        val levelCap: Int,
        val exp: Int,
        val expToNext: Int,
        val rank: Int,
        val breakthrough: Int,
        /** P34：当前技能等级与下次突破后的等级（技能等级由突破派生）。 */
        val skillLevel: Int = 1,
        val nextSkillLevel: Int = 1,
        val equipped: Int,
        val required: Int,
        val goldCost: Int,
        val goldOwned: Int,
        val readiness: EquipRules.Readiness,
        // ---- P31：突破材料（设计 9.2：R/SR/SSR 用银纹、UR 用金纹；数量梯度 1+突破次数）----
        val jadeName: String = "",
        val jadeOwned: Int = 0,
        val jadeCost: Int = 0,
        val fragCost: Int = 0
    ) {
        val isLevelCapped: Boolean get() = level >= levelCap
        val expRatio: Float get() =
            if (expToNext <= 0) 1f else (exp.toFloat() / expToNext).coerceIn(0f, 1f)
    }

    private suspend fun growthOf(id: String): ScholarGrowth? =
        scholarDao.progress(id)?.let { p ->
            ScholarGrowth(
                scholarId = p.scholarId, owned = p.owned, level = p.level,
                rank = p.rank, breakthrough = p.breakthrough, skillLevel = p.skillLevel,
                affinity = p.affinity, fragments = p.fragments, starLevel = p.starLevel,
                exp = p.exp, equippedCount = p.equippedCount
            )
        }

    private suspend fun persist(g: ScholarGrowth) {
        val p = scholarDao.progress(g.scholarId) ?: return
        scholarDao.upsertProgressOne(
            p.copy(
                level = g.level, rank = g.rank, breakthrough = g.breakthrough,
                skillLevel = g.skillLevel, affinity = g.affinity, fragments = g.fragments,
                starLevel = g.starLevel, exp = g.exp, equippedCount = g.equippedCount
            )
        )
    }

    /** 装备位与升阶条件的真实口径（详情页展示 + 升阶判定共用）。 */
    suspend fun info(id: String): GrowthInfo? {
        val g = growthOf(id) ?: return null
        val bound = scholarDao.scholarKpIds(id)
        val masteries = bound.mapNotNull { learningDao.kp(it)?.mastery }
        val equipped = EquipRules.equippedSlots(masteries)
        val required = EquipRules.requiredSlots(bound.size, engine.config.equipSlots)
        val gold = academy.snapshot().gold
        val cap = engine.config.levelCapFor(g.rank)
        val rarity = com.moyun.academy.core.data.rarityIntToEnum(scholarDao.scholar(id)?.rarity ?: 4)
        val jadeId = com.moyun.academy.core.domain.ItemCatalog.jadeFor(rarity)
        return GrowthInfo(
            level = g.level,
            levelCap = cap,
            exp = g.exp,
            expToNext = if (g.level >= cap) 0 else engine.config.expToNext(g.level),
            rank = g.rank,
            breakthrough = g.breakthrough,
            skillLevel = g.skillLevel,
            nextSkillLevel = com.moyun.academy.core.domain.SkillRules.levelFor(
                g.breakthrough + 1, engine.config.maxBreakthrough
            ),
            equipped = equipped,
            required = required,
            goldCost = engine.config.rankUpGoldCost,
            goldOwned = gold,
            readiness = EquipRules.evaluate(
                level = g.level, levelCap = cap, equipped = equipped, required = required,
                goldOwned = gold, goldCost = engine.config.rankUpGoldCost,
                hasBinding = bound.isNotEmpty()
            ),
            jadeName = com.moyun.academy.core.domain.ItemCatalog.nameOf(jadeId),
            jadeOwned = gameDao.item(jadeId)?.count ?: 0,
            jadeCost = engine.config.breakthroughJade(g.breakthrough),
            fragCost = engine.config.breakthroughFragments(g.breakthrough)
        )
    }

    /**
     * 升阶（P23 重写）：满级 + 擅长知识点全部掌握 ≥50% + 金币。
     *
     * 修复的三处问题：
     *  ① `equippedCount` 生产环境零写入（恒 0）→ 装备位改为按绑定 KP 掌握度派生；
     *  ② 装备位固定要求 6 件，但名士只绑 3~4 个 KP → 永远凑不齐；改为 min(6, 绑定数)；
     *  ③ 把「花诏令」当金币传给引擎（引擎要 500、用例只校验 100）→ 统一扣**金币**，
     *     与设计方案 9.1「升阶消耗金币」一致。
     */
    suspend fun rankUp(id: String): Result {
        val p = scholarDao.progress(id) ?: return Result.Fail("名士进度不存在", placeholder(id))
        val info = info(id) ?: return Result.Fail("名士进度不存在", placeholder(id))
        if (!info.readiness.canRankUp) {
            return Result.Fail(info.readiness.hint(), growthOf(id) ?: placeholder(id))
        }
        val g = (growthOf(id) ?: placeholder(id)).copy(equippedCount = info.equipped)
        val r = engine.tryRankUp(g, info.goldOwned, info.required)
        if (!r.success) return Result.Fail("升阶条件未满足", g)
        // 先扣款再落盘：扣款失败（被并发花掉）时名士状态一行不改，不会出现「免费升阶」。
        val paid = academy.spendGold(info.goldCost)
        if (!paid.ok) return Result.Fail("金币不足（需 ${info.goldCost}）", g)
        persist(r.growth)
        return Result.Ok(r.growth, r.events)
    }

    /**
     * 突破（P31 纠偏）：消耗碎片 + **真·玉樱**（设计 9.2：R/SR/SSR 用银纹、UR 用金纹）。
     * 只加属性，mastery/星级不变（TC-P1-13）。数量梯度 1+已突破次数（GrowthConfig.breakthroughJade）。
     */
    suspend fun breakthrough(id: String): Result {
        val g = growthOf(id) ?: return Result.Fail("名士进度不存在", placeholder(id))
        val rarity = com.moyun.academy.core.data.rarityIntToEnum(scholarDao.scholar(id)?.rarity ?: 4)
        val jadeId = com.moyun.academy.core.domain.ItemCatalog.jadeFor(rarity)
        val jadeOwned = gameDao.item(jadeId)?.count ?: 0
        val jadeNeed = engine.config.breakthroughJade(g.breakthrough)
        val r = engine.tryBreakthrough(g, jadeOwned)
        if (!r.success) {
            val blocker = com.moyun.academy.core.domain.ItemEconomy.breakthroughBlocker(
                rarity = rarity, breakthroughCount = g.breakthrough,
                fragmentsOwned = g.fragments, jadeOwned = jadeOwned,
                fragmentsNeeded = engine.config.breakthroughFragments(g.breakthrough),
                jadeNeeded = jadeNeed
            ) ?: "已达突破上限"
            return Result.Fail(blocker, g)
        }
        // 先扣玉樱再落盘：扣材料失败（被并发花掉）时名士状态一行不改，不会出现「免费突破」。
        gameDao.upsertItems(
            listOf(com.moyun.academy.core.data.room.entity.PlayerItemEntity(jadeId, jadeOwned - jadeNeed))
        )
        persist(r.growth)
        return Result.Ok(r.growth, r.events)
    }

    /**
     * 好感不再提供「点一下 +10」的入口（P25 删除）。
     *
     * 设计方案第 11 节的底线是「所有奖励的获取入口都必须经过答题，不存在纯点击领奖路径」，
     * 而这个方法此前直接挂在名士详情页的按钮上：点 10 次即可跨过 100 点传记门槛。
     * 好感现在只由 [SettleBattleUseCase] 按「答对该名士主领域的题」入账。
     */

    /** 掌握度进化：绑定 KP 平均 mastery 达阈值 + 检定全对 → 星级 +1（唯一涨战力真路径）。 */
    suspend fun evolveStar(id: String, examAllCorrect: Boolean): Result {
        val g = growthOf(id) ?: return Result.Fail("名士进度不存在", placeholder(id))
        // 取该名士擅长 KP 的 mastery（scholar_kp 交叉表）
        val kpIds = scholarDao.scholarKpIds(id)
        val masteries = kpIds.mapNotNull { learningDao.kp(it)?.mastery }
        val r = engine.tryEvolveStar(g, masteries, examAllCorrect)
        if (!r.success) {
            val reason = if (masteries.isEmpty()) "该名士尚未绑定知识点"
            else if (masteries.average() < engine.config.evolveMasteryThreshold) "掌握度不足（需相关 KP 平均 ≥ ${engine.config.evolveMasteryThreshold}）"
            else "升级检定未全对"
            return Result.Fail(reason, g)
        }
        persist(r.growth)
        return Result.Ok(r.growth, r.events)
    }

    private fun placeholder(id: String) = ScholarGrowth(scholarId = id)
}
