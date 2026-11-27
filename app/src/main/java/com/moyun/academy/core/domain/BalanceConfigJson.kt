package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Rarity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 数值配置的可序列化形态（P2-6）。
 *
 * 设计要点：**所有字段可空**。外部 JSON 只需写想改的项，其余沿用 base（内置默认）。
 * 这样「改一个敌方攻击值」不必复制整份配置，也不会因版本新增字段而整包失效。
 */
@Serializable
data class BalanceConfigDto(
    // 伤害公式
    val masteryBase: Float? = null,
    val masteryScale: Float? = null,
    val comboStep: Float? = null,
    val critMultiplier: Float? = null,
    val baseCrit: Float? = null,
    val speedBonusWindowMs: Long? = null,
    val speedCritBonus: Float? = null,
    val damageBonusCap: Float? = null,
    // 怒气
    val ragePerCorrect: Int? = null,
    val rageComboBonus: Int? = null,
    val rageMax: Int? = null,
    val ultimateCost: Int? = null,
    val ultimateMultiplier: Float? = null,
    // 敌方
    val enemyHpPerCard: Int? = null,
    val enemyBaseAtk: Int? = null,
    val enemyAtkPerDifficulty: Int? = null,
    val enemyBaseSpeed: Int? = null,
    val firstMoveBonus: Float? = null,
    // 名士属性（键为稀有度名：R/SR/SSR/UR）
    val hpByRarity: Map<String, Int>? = null,
    val atkByRarity: Map<String, Int>? = null,
    val defByRarity: Map<String, Int>? = null,
    // 结算
    val expPerCorrect: Int? = null,
    val expPerCombo: Int? = null,
    val defMitigationK: Int? = null,
    // 抽卡
    val rateUr: Float? = null,
    val rateSsr: Float? = null,
    val rateSr: Float? = null,
    val rateR: Float? = null,
    val ssrPityThreshold: Int? = null,
    val tenPullGuaranteeCount: Int? = null,
    val newbieSsrGuarantee: Int? = null,
    val newbieUrGuarantee: Int? = null,
    val fragmentByRarity: Map<String, Int>? = null,
    // ---- P31 养成道具 · 经验书（9.2）----
    val bookExpS: Int? = null,
    val bookExpM: Int? = null,
    val bookExpL: Int? = null,
    // ---- P34 技能等级绝技倍率（9.1 / 17.3）----
    val skillMultipliers: List<Float>? = null
) {
    /**
     * 叠加到 base 上生成最终配置。
     * 结果仍走 [BalanceConfig] 的 init 校验（概率和=1、怒气上限≥消耗等），非法配置会抛异常。
     */
    fun applyTo(base: BalanceConfig): BalanceConfig = BalanceConfig(
        masteryBase = masteryBase ?: base.masteryBase,
        masteryScale = masteryScale ?: base.masteryScale,
        comboStep = comboStep ?: base.comboStep,
        critMultiplier = critMultiplier ?: base.critMultiplier,
        baseCrit = baseCrit ?: base.baseCrit,
        speedBonusWindowMs = speedBonusWindowMs ?: base.speedBonusWindowMs,
        speedCritBonus = speedCritBonus ?: base.speedCritBonus,
        damageBonusCap = damageBonusCap ?: base.damageBonusCap,
        ragePerCorrect = ragePerCorrect ?: base.ragePerCorrect,
        rageComboBonus = rageComboBonus ?: base.rageComboBonus,
        rageMax = rageMax ?: base.rageMax,
        ultimateCost = ultimateCost ?: base.ultimateCost,
        ultimateMultiplier = ultimateMultiplier ?: base.ultimateMultiplier,
        enemyHpPerCard = enemyHpPerCard ?: base.enemyHpPerCard,
        enemyBaseAtk = enemyBaseAtk ?: base.enemyBaseAtk,
        enemyAtkPerDifficulty = enemyAtkPerDifficulty ?: base.enemyAtkPerDifficulty,
        enemyBaseSpeed = enemyBaseSpeed ?: base.enemyBaseSpeed,
        firstMoveBonus = firstMoveBonus ?: base.firstMoveBonus,
        hpByRarity = hpByRarity.mergeRarity(base.hpByRarity),
        atkByRarity = atkByRarity.mergeRarity(base.atkByRarity),
        defByRarity = defByRarity.mergeRarity(base.defByRarity),
        expPerCorrect = expPerCorrect ?: base.expPerCorrect,
        expPerCombo = expPerCombo ?: base.expPerCombo,
        defMitigationK = defMitigationK ?: base.defMitigationK,
        rateUr = rateUr ?: base.rateUr,
        rateSsr = rateSsr ?: base.rateSsr,
        rateSr = rateSr ?: base.rateSr,
        rateR = rateR ?: base.rateR,
        ssrPityThreshold = ssrPityThreshold ?: base.ssrPityThreshold,
        tenPullGuaranteeCount = tenPullGuaranteeCount ?: base.tenPullGuaranteeCount,
        newbieSsrGuarantee = newbieSsrGuarantee ?: base.newbieSsrGuarantee,
        newbieUrGuarantee = newbieUrGuarantee ?: base.newbieUrGuarantee,
        fragmentByRarity = fragmentByRarity.mergeRarity(base.fragmentByRarity),
        bookExpS = bookExpS ?: base.bookExpS,
        bookExpM = bookExpM ?: base.bookExpM,
        bookExpL = bookExpL ?: base.bookExpL,
        skillMultipliers = skillMultipliers ?: base.skillMultipliers
    )

    /** 稀有度键既接受标准枚举名，也容忍大小写差异；未知键直接忽略（日志由调用方补）。 */
    private fun Map<String, Int>?.mergeRarity(fallback: Map<Rarity, Int>): Map<Rarity, Int> {
        if (this == null) return fallback
        val parsed = entries.mapNotNull { (k, v) ->
            Rarity.entries.firstOrNull { it.name.equals(k.trim(), ignoreCase = true) }?.let { it to v }
        }
        return if (parsed.isEmpty()) fallback else fallback + parsed.toMap()
    }
}

/** 数值配置的 JSON 编解码入口（P2-6）。宽松解析：忽略未知字段，兼容后续版本新增项。 */
object BalanceConfigJson {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    /** @throws IllegalArgumentException 配置非法（概率和≠1、怒气上限<消耗等） */
    fun parse(text: String, base: BalanceConfig = BalanceConfig.Default): BalanceConfig =
        json.decodeFromString(BalanceConfigDto.serializer(), text).applyTo(base)

    fun encode(config: BalanceConfig): String = json.encodeToString(
        BalanceConfigDto.serializer(),
        BalanceConfigDto(
            masteryBase = config.masteryBase,
            masteryScale = config.masteryScale,
            comboStep = config.comboStep,
            critMultiplier = config.critMultiplier,
            baseCrit = config.baseCrit,
            speedBonusWindowMs = config.speedBonusWindowMs,
            speedCritBonus = config.speedCritBonus,
            damageBonusCap = config.damageBonusCap,
            ragePerCorrect = config.ragePerCorrect,
            rageComboBonus = config.rageComboBonus,
            rageMax = config.rageMax,
            ultimateCost = config.ultimateCost,
            ultimateMultiplier = config.ultimateMultiplier,
            enemyHpPerCard = config.enemyHpPerCard,
            enemyBaseAtk = config.enemyBaseAtk,
            enemyAtkPerDifficulty = config.enemyAtkPerDifficulty,
            enemyBaseSpeed = config.enemyBaseSpeed,
            firstMoveBonus = config.firstMoveBonus,
            hpByRarity = config.hpByRarity.mapKeys { it.key.name },
            atkByRarity = config.atkByRarity.mapKeys { it.key.name },
            defByRarity = config.defByRarity.mapKeys { it.key.name },
            expPerCorrect = config.expPerCorrect,
            expPerCombo = config.expPerCombo,
            defMitigationK = config.defMitigationK,
            rateUr = config.rateUr,
            rateSsr = config.rateSsr,
            rateSr = config.rateSr,
            rateR = config.rateR,
            ssrPityThreshold = config.ssrPityThreshold,
            tenPullGuaranteeCount = config.tenPullGuaranteeCount,
            newbieSsrGuarantee = config.newbieSsrGuarantee,
            newbieUrGuarantee = config.newbieUrGuarantee,
            fragmentByRarity = config.fragmentByRarity.mapKeys { it.key.name }
        )
    )
}
