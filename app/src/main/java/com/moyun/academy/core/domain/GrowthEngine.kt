package com.moyun.academy.core.domain

import com.moyun.academy.core.model.GrowthEvent
import com.moyun.academy.core.model.GrowthResult
import com.moyun.academy.core.model.ScholarGrowth

/**
 * 养成引擎（设计方案 17.3 + 第 9 节，Q10 四轨全做 + 掌握度进化特色轨）。
 * 纯 Kotlin，无 Android 依赖。
 *
 * 底线（8.1 / 第 30 节）：升级/升阶/突破/好感只提供成长感与属性，
 * 唯一真正提升战力（mastery/starLevel）的路径是「掌握度进化」且必须检定通过；
 * 突破只消耗碎片+玉樱，绝不提升 mastery（TC-P1-13）。
 */
class GrowthEngine(val config: GrowthConfig = GrowthConfig.Default) {

    /** 经验→等级：经验曲线单调递增，达当前阶等级上限则封顶（需升阶突破上限）。 */
    fun addExp(growth: ScholarGrowth, amount: Int): GrowthResult {
        require(amount >= 0) { "经验不可为负" }
        var level = growth.level
        var exp = growth.exp + amount
        val events = mutableListOf<GrowthEvent>()
        val cap = config.levelCapFor(growth.rank)
        while (level < cap && exp >= config.expToNext(level)) {
            exp -= config.expToNext(level)
            level++
            events += GrowthEvent(GrowthEvent.Type.LEVEL_UP, "升至 Lv.$level")
        }
        if (level >= cap) exp = exp.coerceAtMost(config.expToNext(level) - 1) // 封顶不溢出
        return GrowthResult(growth.copy(level = level, exp = exp), true, events)
    }

    /**
     * 升阶：达等级上限 + 集齐装备位 + 金币。成功 rank+1 并解锁新等级上限。
     *
     * @param requiredSlots 本名士实际需要的装备位。默认等于 [GrowthConfig.equipSlots]（6 件），
     *   但名士只绑定 3~4 个擅长知识点，6 件永远凑不齐——调用方按
     *   `min(equipSlots, 绑定 KP 数)` 传入，升阶才真正可达（P23）。
     */
    fun tryRankUp(
        growth: ScholarGrowth,
        gold: Int,
        requiredSlots: Int = config.equipSlots
    ): GrowthResult {
        val cap = config.levelCapFor(growth.rank)
        if (growth.level < cap) return GrowthResult(growth, false)
        if (growth.equippedCount < requiredSlots) return GrowthResult(growth, false)
        if (gold < config.rankUpGoldCost) return GrowthResult(growth, false)
        val next = growth.copy(rank = growth.rank + 1, equippedCount = 0)
        return GrowthResult(
            next, true,
            listOf(GrowthEvent(GrowthEvent.Type.RANK_UP, "升至 ${growth.rank + 1} 阶，等级上限提升"))
        )
    }

    /**
     * 突破：消耗碎片 + 玉樱提升突破次数（技能等级/属性上限）。
     * 关键：不修改 mastery、starLevel、level（TC-P1-13 不能跳级学习）。
     */
    fun tryBreakthrough(growth: ScholarGrowth, jade: Int): GrowthResult {
        if (growth.breakthrough >= config.maxBreakthrough) return GrowthResult(growth, false)
        val fragCost = config.breakthroughFragments(growth.breakthrough)
        val jadeCost = config.breakthroughJade(growth.breakthrough)
        if (growth.fragments < fragCost || jade < jadeCost) return GrowthResult(growth, false)
        val nextBreakthrough = growth.breakthrough + 1
        // P34：设计 9.1「突破提升技能等级与属性」——此前只加计数，技能等级为零实现。
        val nextSkillLevel = SkillRules.levelFor(nextBreakthrough, config.maxBreakthrough)
        val events = mutableListOf(
            GrowthEvent(GrowthEvent.Type.BREAKTHROUGH, "突破 +1（属性与技能等级提升，掌握度不变）")
        )
        events += SkillRules.eventsFor(growth.skillLevel, nextSkillLevel)
        val next = growth.copy(
            breakthrough = nextBreakthrough,
            skillLevel = nextSkillLevel,
            fragments = growth.fragments - fragCost
        )
        return GrowthResult(next, true, events)
    }

    /** 好感：完成擅长领域题目/互动提升；达阈值解锁知识点传记（拓展学习内容）。 */
    fun addAffinity(growth: ScholarGrowth, amount: Int): GrowthResult {
        require(amount >= 0) { "好感增量不可为负" }
        val nextAff = (growth.affinity + amount).coerceAtMost(config.maxAffinity)
        val events = mutableListOf<GrowthEvent>()
        if (growth.affinity < config.biographyAffinity && nextAff >= config.biographyAffinity) {
            events += GrowthEvent(GrowthEvent.Type.UNLOCK_BIOGRAPHY, "解锁知识点传记")
        }
        if (events.isEmpty() || nextAff != growth.affinity) {
            events.add(0, GrowthEvent(GrowthEvent.Type.AFFINITY_UP, "好感 +$amount"))
        }
        return GrowthResult(growth.copy(affinity = nextAff), true, events)
    }

    /**
     * 掌握度进化（核心学习轨）：相关 KP 平均 mastery ≥ 阈值 且 升级检定全对 → starLevel+1。
     * 检定失败不降级（防练习波动挫败）；L5 封顶。
     */
    fun tryEvolveStar(
        growth: ScholarGrowth,
        kpMasteries: List<Float>,
        examAllCorrect: Boolean
    ): GrowthResult {
        if (growth.starLevel >= 5) return GrowthResult(growth, false)
        if (kpMasteries.isEmpty()) return GrowthResult(growth, false)
        val avg = kpMasteries.average().toFloat()
        if (avg < config.evolveMasteryThreshold) return GrowthResult(growth, false)
        if (!examAllCorrect) return GrowthResult(growth, false) // 检定失败：不降级、不进化
        val next = growth.copy(starLevel = growth.starLevel + 1)
        return GrowthResult(
            next, true,
            listOf(GrowthEvent(GrowthEvent.Type.STAR_EVOLVE, "星级进化至 L${next.starLevel}"))
        )
    }
}

/** 养成数值（可调设计值，集中于此，符合「数值集中」原则）。 */
data class GrowthConfig(
    val rankLevelCapBase: Int = 20,
    val levelCapPerRank: Int = 10,
    /** 装备位上限（设计方案 9.1「建议 6 件」）。实际需求数取 min(此值, 名士绑定 KP 数)，见 P23。 */
    val equipSlots: Int = 6,
    val rankUpGoldCost: Int = 500,
    val maxBreakthrough: Int = 6,
    val maxAffinity: Int = 1000,
    val biographyAffinity: Int = 100,
    val evolveMasteryThreshold: Float = 0.8f,
    // ---- P23：养成档位 → 属性（[GrowthStats] 使用）----
    val atkPerLevel: Float = 0.02f,
    val atkPerRank: Float = 0.12f,
    val atkPerBreakthrough: Float = 0.04f,
    /** P25：掌握度进化每星加成。设计方案 9.1 把这条轨定为「唯一真正提升战力的路径」。 */
    val atkPerStar: Float = 0.06f,
    /** P25：星级上限（L1~L5），用于倍率钳制。 */
    val maxStarBonus: Int = 5,
    val maxStatMultiplier: Float = 2.5f
) {
    fun levelCapFor(rank: Int): Int = rankLevelCapBase + rank * levelCapPerRank

    /** 经验曲线：expToNext(level) = 50 * level，单调递增。 */
    fun expToNext(level: Int): Int = 50 * level.coerceAtLeast(1)

    /** 突破消耗随次数递增。 */
    fun breakthroughFragments(breakthrough: Int): Int = 30 + breakthrough * 20
    fun breakthroughJade(breakthrough: Int): Int = 1 + breakthrough

    init {
        require(equipSlots >= 0) { "装备位不可为负" }
        require(rankUpGoldCost >= 0) { "升阶金币消耗不可为负" }
        require(atkPerLevel >= 0f && atkPerRank >= 0f && atkPerBreakthrough >= 0f) { "养成加成不可为负" }
        require(atkPerStar >= 0f) { "星级加成不可为负" }
        require(maxStarBonus >= 1) { "星级上限不得低于 1" }
        require(maxStatMultiplier >= 1f) { "属性倍率上限不得低于 1（否则养成会削弱名士）" }
    }

    companion object { val Default = GrowthConfig() }
}
