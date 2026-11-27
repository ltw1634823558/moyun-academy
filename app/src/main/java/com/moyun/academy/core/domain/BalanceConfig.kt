package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Rarity

/**
 * 全局数值配置（设计方案第 8.6 节 / 第 380 行）：
 * 「所有数值集中放在 BalanceConfig，严禁散落代码」。
 * 全部为可调设计值，实测后微调；P1 固定配置，P2 可做可下载配置包。
 */
data class BalanceConfig(
    // ---- 伤害公式（8.6）----
    val masteryBase: Float = 0.3f,          // DMG = ATK × (base + scale×mastery) × ...
    val masteryScale: Float = 0.7f,
    val comboStep: Float = 0.1f,            // 每级连击 +10% 伤害
    val critMultiplier: Float = 1.5f,       // 爆伤倍率
    val baseCrit: Float = 0.05f,            // 基础暴击率
    val speedBonusWindowMs: Long = 3000L,   // 耗时 < 3s 视为熟练
    val speedCritBonus: Float = 0.20f,      // 快速答题的暴击率加成
    val damageBonusCap: Float = 1.0f,       // (1+增伤-减伤) 的下限保护

    // ---- 怒气（8.4 / 8.6）----
    val ragePerCorrect: Int = 25,
    val rageComboBonus: Int = 5,
    val rageMax: Int = 150,
    val ultimateCost: Int = 100,
    val ultimateMultiplier: Float = 2.0f,   // 单体绝技伤害倍率（设计值）

    // ---- 敌方 ----
    val enemyHpPerCard: Int = 60,           // HP_enemy = 卡数 × 60
    val enemyBaseAtk: Int = 12,             // ATK_enemy = 12 + 难度系数
    val enemyAtkPerDifficulty: Int = 2,
    val enemyBaseSpeed: Int = 20,           // 敌方先手基准，用于先手判定
    val firstMoveBonus: Float = 0.20f,      // 先手方首回合伤害加成（设计约定）

    // ---- 名士基础属性（8.6：R80/SR100/SSR120/UR150 血量）----
    val hpByRarity: Map<Rarity, Int> = mapOf(
        Rarity.R to 80, Rarity.SR to 100, Rarity.SSR to 120, Rarity.UR to 150
    ),
    val atkByRarity: Map<Rarity, Int> = mapOf(
        Rarity.R to 55, Rarity.SR to 75, Rarity.SSR to 95, Rarity.UR to 115
    ),
    val defByRarity: Map<Rarity, Int> = mapOf(
        Rarity.R to 8, Rarity.SR to 12, Rarity.SSR to 16, Rarity.UR to 20
    ),

    // ---- 结算（8.6）----
    val expPerCorrect: Int = 10,
    val expPerCombo: Int = 2,               // 连击奖励 = maxCombo × 2（设计值）
    val defMitigationK: Int = 100,          // 受击减伤 = k/(k+DEF)

    // ---- 名士经验（9.1「战斗获得经验」；P23 接通，此前 progress.exp 零写入）----
    // 口径：每位出战名士都吃满本场经验（整队参与，不按人头摊薄，避免「多带人反而练不动」）。
    val scholarExpPerCorrect: Int = 20,     // 每题答对给名士 20 经验（≈ 玩家经验 2 倍，养成是长期线）
    val scholarExpPerCombo: Int = 4,        // 最高连击奖励（配合经验曲线 Lv.1→2 需 50）

    // ---- 养成道具 · 经验书（9.2 材料体系；P31）----
    // 设计 9.2 量级取自第三方攻略（礼记 600 / 诗经 5000 / 乐府 30000），本产品自定并集中于此。
    val bookExpS: Int = 600,                // 礼记（初）
    val bookExpM: Int = 5000,               // 诗经（中）
    val bookExpL: Int = 30000,              // 乐府（高）

    // ---- 玩家（书院）养成（9.3 / 20.1）----
    // 设计方案只给了体力两条硬值（每 30 分钟 +1、上限 20），其余为自定值，全部集中在此便于调。
    val staminaMax: Int = 20,               // 体力上限（设计值）
    val staminaRegenMinutes: Int = 30,      // 每 30 分钟恢复 1 点（设计值）
    val questStaminaCost: Int = 3,          // 领域闯关（「额外挑战关卡」）消耗；到期复习/专项练习/错题本不消耗
    val staminaRefillGoldCost: Int = 30,    // 体力不足时以金币补 1 点（金币唯一消耗点，见 P21 说明）
    val levelBaseExp: Int = 120,            // Lv.1 → Lv.2 所需经验
    val levelExpStep: Int = 60,             // 每升一级门槛递增（经验是学习投入的副产品）
    val maxAcademyLevel: Int = 30,          // 等级封顶：再往上是纯数值膨胀，没有玩法承载
    val staminaOnLevelUp: Int = 5,          // 升级补体力（不越过上限）

    // ---- 抽卡（11A.5，Q8 调整值）----
    val rateUr: Float = 0.04f,
    val rateSsr: Float = 0.16f,
    val rateSr: Float = 0.32f,
    val rateR: Float = 0.48f,
    val ssrPityThreshold: Int = 20,         // 连续 20 抽未出 SSR，第 21 抽必出
    val tenPullGuaranteeCount: Int = 10,    // 十连保底 SSR+
    val newbieSsrGuarantee: Int = 10,       // 新手池前 10 抽必得 SSR
    val newbieUrGuarantee: Int = 20,        // 新手池前 20 抽必得 UR
    val fragmentByRarity: Map<Rarity, Int> = mapOf(
        Rarity.R to 5, Rarity.SR to 10, Rarity.SSR to 40, Rarity.UR to 120
    ),

    // ---- P34 技能等级（9.1 / 17.3 / P2-4）----
    // L1~L7（突破上限 6 + 1）的绝技倍率；旧配置缺字段时 DTO 回退到本默认值。
    val skillMultipliers: List<Float> = listOf(1.00f, 1.15f, 1.30f, 1.45f, 1.60f, 1.75f, 1.90f)
) {
    /** 技能等级 → 绝技倍率；低于 1 钳首档、高于表长钳末档，旧档异常值也不会丢倍率。 */
    fun skillMultiplier(level: Int): Float =
        skillMultipliers.getOrNull(level - 1)
            ?: if (level <= 1) skillMultipliers.first() else skillMultipliers.last()
    init {
        require(masteryBase + masteryScale > 0f) { "mastery 系数无效" }
        val rateSum = rateUr + rateSsr + rateSr + rateR
        require(kotlin.math.abs(rateSum - 1f) < 1e-4f) { "稀有度概率之和必须为 1，实际=$rateSum" }
        require(rageMax >= ultimateCost) { "怒气上限不得小于技能消耗" }
        // 书院养成：体力与等级曲线的边界必须自洽，否则会出现「永远恢复不了」或「一级都升不上去」
        require(staminaMax > 0) { "体力上限必须为正" }
        require(staminaRegenMinutes > 0) { "体力恢复间隔必须为正" }
        require(questStaminaCost in 0..staminaMax) { "闯关体力消耗必须在 0..$staminaMax 之间" }
        require(maxAcademyLevel >= 1 && levelBaseExp > 0 && levelExpStep >= 0) { "等级曲线参数无效" }
        require(staminaOnLevelUp >= 0) { "升级补体力不可为负" }
        require(scholarExpPerCorrect >= 0 && scholarExpPerCombo >= 0) { "名士经验产出不可为负" }
        require(skillMultipliers.isNotEmpty() && skillMultipliers.all { it >= 1f }) {
            "技能倍率表不可为空且每项不得低于 1.0（养成不可削弱名士）"
        }
    }

    companion object {
        val Default = BalanceConfig()
    }
}
