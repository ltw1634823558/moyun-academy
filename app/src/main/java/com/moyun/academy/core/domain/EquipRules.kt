package com.moyun.academy.core.domain

/**
 * 装备位规则（P23）。
 *
 * 设计方案 9.1 / 9.2 的口径：**装备通过专项任务获取，绑定知识点掌握**，6 件集齐才能升阶。
 * 落地时（P1）把「装备」做成了 `scholar_progress.equippedCount` 字段，但**没有任何生产写入点**，
 * 恒为 0；而 `GrowthEngine.tryRankUp` 要求 ≥ 6 —— 于是「升阶」这个按钮从上线起就是死的。
 *
 * 本对象把「装备」定义清楚，而不是新增一张表：
 *  - 一位名士的装备位需求 = 他绑定的擅长知识点数（本作 3~4 个，上限
 *    [GrowthConfig.equipSlots]）；
 *  - 每件装备 = 该知识点掌握度 ≥ [MASTERY_THRESHOLD]（50%），即「把该学科的基础打牢」；
 *  - 因此升阶要求 = 满级 + 擅长知识点全部点亮 + 金币。既符合设计的「绑定知识点掌握」，
 *    又保证 6 件上限不会因为只绑定 4 个 KP 而永远凑不齐。
 *
 * 纯函数，便于单测；不读库、不依赖 Android。
 */
object EquipRules {

    /** 一件装备的门槛掌握度（自定设计值；与学者境界「点亮」口径一致，避免两套说法）。 */
    const val MASTERY_THRESHOLD = 0.5f

    /** 已装配件数：绑定的 KP 里掌握度达门槛的数量。 */
    fun equippedSlots(
        boundMasteries: List<Float>,
        threshold: Float = MASTERY_THRESHOLD
    ): Int = boundMasteries.count { it >= threshold }

    /**
     * 升阶所需件数：min(名士绑定的 KP 数, 配置上限)。
     * 绑定数为 0（数据异常）时返回上限值——宁可暂时升不了阶，也不要「零条件升阶」。
     */
    fun requiredSlots(boundKpCount: Int, slotCap: Int = GrowthConfig.Default.equipSlots): Int =
        if (boundKpCount <= 0) slotCap.coerceAtLeast(0) else minOf(boundKpCount, slotCap.coerceAtLeast(0))

    /** 升阶阻断原因：UI 与用例共用一套判定，避免「按钮说能升、点了说不能」。 */
    enum class Blocker { NONE, NO_BINDING, LEVEL_NOT_CAPPED, EQUIP_INCOMPLETE, GOLD_INSUFFICIENT }

    data class Readiness(
        val blocker: Blocker,
        val required: Int,
        val equipped: Int,
        val goldCost: Int,
        val goldOwned: Int,
        val levelCap: Int
    ) {
        val canRankUp: Boolean get() = blocker == Blocker.NONE

        /** 一句话原因（给按钮上方的小字用），达标时为空串。 */
        fun hint(): String = when (blocker) {
            Blocker.NONE -> ""
            Blocker.NO_BINDING -> "该名士还没有绑定擅长知识点，暂不可升阶"
            Blocker.LEVEL_NOT_CAPPED -> "等级未满（上限 $levelCap）"
            Blocker.EQUIP_INCOMPLETE ->
                "装备位不足：擅长知识点掌握达 ${(MASTERY_THRESHOLD * 100).toInt()}% 才计 1 件（$equipped/$required）"
            Blocker.GOLD_INSUFFICIENT -> "金币不足（需 $goldCost，现有 $goldOwned）"
        }
    }

    /**
     * 判定是否可升阶。判定顺序与 [GrowthEngine.tryRankUp] 一致：等级 → 装备 → 金币，
     * 这样 UI 提示的「第一个不满足项」就是引擎真正卡住的那一项。
     */
    fun evaluate(
        level: Int,
        levelCap: Int,
        equipped: Int,
        required: Int,
        goldOwned: Int,
        goldCost: Int,
        hasBinding: Boolean = true
    ): Readiness {
        val blocker = when {
            !hasBinding -> Blocker.NO_BINDING
            level < levelCap -> Blocker.LEVEL_NOT_CAPPED
            equipped < required -> Blocker.EQUIP_INCOMPLETE
            goldOwned < goldCost -> Blocker.GOLD_INSUFFICIENT
            else -> Blocker.NONE
        }
        return Readiness(blocker, required, equipped, goldCost, goldOwned, levelCap)
    }
}
