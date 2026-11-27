package com.moyun.academy.core.domain

import com.moyun.academy.core.model.ScholarGrowth

/**
 * 养成档位 → 战斗属性的换算（P23）。
 *
 * 背景：设计方案 9.1 承诺「升级/升阶/突破只加属性」，但 P1~P22 的 [BattleEngine]
 * 只按稀有度取基础属性（`hpByRarity/atkByRarity/defByRarity`），
 * `scholar_progress` 里的 level/rank/breakthrough **从未参与任何计算**——
 * 也就是说「升阶加属性」这句话在代码里是空的。
 *
 * 本对象把这件事补上：属性倍率 = 1 + 等级加成 + 阶数加成 + 突破加成，纯函数、可测。
 * 底线不变（设计方案 8.1）：**伤害仍要乘 mastery 系数**，养成只抬高基础属性，
 * 不能绕开掌握度；因此倍率有上限，且永远不改变「答对才出招」。
 */
object GrowthStats {

    /** 战斗属性三件套（血量/攻击/防御）。 */
    data class Stats(val hp: Int, val atk: Int, val def: Int)

    /**
     * 成长倍率。Lv.1 / 0 阶 / 0 次突破 = 1.0（新号与旧存档行为完全不变）。
     *
     * 取值依据（自定设计值，集中可调）：
     *  - 每级 +2%（Lv.20 满级 ≈ +38%，量级上不压过 mastery 的 0.3~1.0 系数带）；
     *  - 每阶 +12%（阶数受等级上限硬约束，前期拿不到）；
     *  - 每次突破 +4%（满 6 次 +24%）。
     * 上限 2.5×：避免改配置后出现「养成碾压学习」。
     */
    fun multiplier(
        level: Int = 1,
        rank: Int = 0,
        breakthrough: Int = 0,
        /** P25：掌握度进化星级（1~5）。L1 严格不加成，保证旧存档与既有测试数值不变。 */
        star: Int = 1,
        config: GrowthConfig = GrowthConfig.Default
    ): Float {
        val lv = (level - 1).coerceAtLeast(0)
        val rk = rank.coerceAtLeast(0)
        val bk = breakthrough.coerceIn(0, config.maxBreakthrough)
        val st = (star - 1).coerceIn(0, config.maxStarBonus.coerceAtLeast(1) - 1)
        val raw = 1f +
            lv * config.atkPerLevel +
            rk * config.atkPerRank +
            bk * config.atkPerBreakthrough +
            st * config.atkPerStar
        return raw.coerceIn(1f, config.maxStatMultiplier)
    }

    /** 按档位放大三件套属性；非法/缺失值按「未养成」处理（倍率 1.0，不凭空增强）。 */
    fun apply(
        hp: Int,
        atk: Int,
        def: Int,
        level: Int = 1,
        rank: Int = 0,
        breakthrough: Int = 0,
        star: Int = 1,
        config: GrowthConfig = GrowthConfig.Default
    ): Stats {
        val m = multiplier(level, rank, breakthrough, star, config)
        return Stats(
            hp = (hp * m).toInt().coerceAtLeast(1),
            atk = (atk * m).toInt().coerceAtLeast(1),
            def = (def * m).toInt().coerceAtLeast(0)
        )
    }

    /** 便捷重载：直接用名士成长档（含 P25 的掌握度进化星级）。 */
    fun apply(hp: Int, atk: Int, def: Int, growth: ScholarGrowth?, config: GrowthConfig = GrowthConfig.Default): Stats =
        if (growth == null) Stats(hp, atk, def)
        else apply(hp, atk, def, growth.level, growth.rank, growth.breakthrough, growth.starLevel, config)
}
