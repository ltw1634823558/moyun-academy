package com.moyun.academy.core.model

/**
 * 名士养成运行时状态（第 9 节 / 17.3，Q10 四轨全做 + 掌握度进化特色轨）。
 * 与 Room 的 scholar_progress 表一一对应，由 Repository 转换。
 */
data class ScholarGrowth(
    val scholarId: String,
    val owned: Boolean = false,
    val level: Int = 1,
    val rank: Int = 0,
    val breakthrough: Int = 0,
    /** 技能等级（P34）：由突破次数派生，L1 起步；绝技倍率取自 GrowthConfig.skillMultipliers。 */
    val skillLevel: Int = 1,
    val affinity: Int = 0,
    val fragments: Int = 0,
    val starLevel: Int = 1,          // L1–L5，掌握度进化结果
    val exp: Int = 0,
    val equippedCount: Int = 0       // 升阶装备位（建议 6 件）
)

/** 养成操作产生的解锁/提示事件（如升阶解锁新技能、好感解锁传记）。 */
data class GrowthEvent(
    val type: Type,
    val message: String
) {
    enum class Type {
        LEVEL_UP, RANK_UP, BREAKTHROUGH, AFFINITY_UP, STAR_EVOLVE, UNLOCK_BIOGRAPHY,
        /** P34：突破提升技能等级 / 跨越里程碑解锁新技能形态。 */
        SKILL_LEVEL_UP, SKILL_UNLOCK
    }
}

/** 养成操作结果：新状态 + 事件 + 是否成功。 */
data class GrowthResult(
    val growth: ScholarGrowth,
    val success: Boolean,
    val events: List<GrowthEvent> = emptyList()
)
