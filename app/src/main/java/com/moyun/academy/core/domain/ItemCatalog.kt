package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Rarity

/**
 * 养成道具目录（设计方案 9.2 材料体系，P31）。
 *
 * 设计 9.2 的四类材料里，装备（升阶位）与名士碎片已分别由 EquipRules / 抽卡重复转化实现；
 * **经验书与玉樱自 P1 起从未存在**——突破甚至把 `breakthroughJade` 的成本错当花诏令扣除
 * （UI 文案都写着「突破（碎片 + 花诏令）」）。P31 补齐道具表并纠偏：
 *  - 经验书（礼记/诗经/乐府）：战斗结算、每日任务产出 → 喂给名士升级（设计 9.1「经验书作为道具由任务发放」）；
 *  - 玉樱（银纹/金纹）：任务、签到产出 → 突破通用材料（设计 9.2「R/SR/SSR 用银纹、UR 用金纹」）。
 *
 * 道具数量存在 `player_items` 表（P31 / DB v6）；经验书的经验数值按设计 9.2 放 BalanceConfig。
 */
object ItemCatalog {

    // ---- 经验书（EXP_BOOK）----
    const val EXP_S = "book_s"   // 礼记（初）
    const val EXP_M = "book_m"   // 诗经（中）
    const val EXP_L = "book_l"   // 乐府（高）

    // ---- 玉樱（JADE）----
    const val JADE_S = "jade_s"  // 银纹玉樱（R/SR/SSR 突破）
    const val JADE_L = "jade_l"  // 金纹玉樱（UR 突破）

    enum class Kind { EXP_BOOK, JADE }

    data class ItemDef(
        val id: String,
        val name: String,
        val kind: Kind,
        val desc: String
    )

    val all: List<ItemDef> = listOf(
        ItemDef(EXP_S, "礼记", Kind.EXP_BOOK, "经验书 · 初阶，喂给名士增加经验"),
        ItemDef(EXP_M, "诗经", Kind.EXP_BOOK, "经验书 · 中阶，喂给名士增加经验"),
        ItemDef(EXP_L, "乐府", Kind.EXP_BOOK, "经验书 · 高阶，喂给名士增加经验"),
        ItemDef(JADE_S, "银纹玉樱", Kind.JADE, "突破材料，R/SR/SSR 名士突破消耗"),
        ItemDef(JADE_L, "金纹玉樱", Kind.JADE, "突破材料，UR 名士突破消耗")
    )

    fun defOf(id: String): ItemDef? = all.firstOrNull { it.id == id }

    fun nameOf(id: String): String = defOf(id)?.name ?: id

    fun isBook(id: String): Boolean = defOf(id)?.kind == Kind.EXP_BOOK

    fun isJade(id: String): Boolean = defOf(id)?.kind == Kind.JADE

    /**
     * 突破所需玉樱种类：**UR 用金纹、R/SR/SSR 用银纹**（设计 9.2）。
     * 数量梯度在 GrowthConfig.breakthroughJade（1 + 已突破次数）。
     */
    fun jadeFor(rarity: Rarity): String = if (rarity == Rarity.UR) JADE_L else JADE_S

    /** 经验书经验值（设计 9.2 量级：礼记 600 / 诗经 5000 / 乐府 30000；数值在 BalanceConfig 可调）。 */
    fun expOf(itemId: String, config: BalanceConfig): Int = when (itemId) {
        EXP_S -> config.bookExpS
        EXP_M -> config.bookExpM
        EXP_L -> config.bookExpL
        else -> 0
    }
}
