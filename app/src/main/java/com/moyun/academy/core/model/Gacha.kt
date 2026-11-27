package com.moyun.academy.core.model

/**
 * 卡池（11A.3）。所有卡池 is_open=true，首次启动即全开，引擎不判断开放时间。
 * weight 用于稀有度内名士权重；P0 单池演示即常驻池。
 */
data class GachaPool(
    val id: String,
    val name: String,
    val domain: Domain? = null,     // null = 常驻 / 新手池
    val isNewbie: Boolean = false,
    val isOpen: Boolean = true,     // 恒 true：禁止任何解锁机制（第 30 节坑位）
    val members: List<PoolMember>
) {
    /**
     * P36：专精池的二级领域编号（如 D3.2），从 id 派生而非另存一列。
     * 这样卡池表结构不变（type=3 区分），老库升级零迁移。
     */
    val specialty: String?
        get() = id.takeIf { it.startsWith(SPECIALTY_PREFIX) }
            ?.removePrefix(SPECIALTY_PREFIX)?.replace('_', '.')

    init {
        require(members.isNotEmpty()) { "卡池 $id 成员不可为空" }
        require(members.all { it.weight > 0 }) { "卡池 $id 权重必须为正" }
    }

    companion object {
        const val SPECIALTY_PREFIX = "pool_spec_"
    }
}

data class PoolMember(
    val scholarId: String,
    val rarity: Rarity,
    val weight: Int
)

/** 保底计数（11A.5）。每池独立，事务内更新。 */
data class PityCounter(
    val sinceSsr: Int = 0,          // 连续未出 SSR 的抽数；>=20 时下一抽必 SSR
    val newbiePulls: Int = 0,       // 新手池累计抽数（前10必SSR、前20必UR）
    val newbieGotSsr: Boolean = false,
    val newbieGotUr: Boolean = false,
    val ownedScholarIds: Set<String> = emptySet()  // 已拥有名士，用于重复转碎片
)

/** 单次抽卡结果条目。 */
data class DrawItem(
    val scholarId: String,
    val rarity: Rarity,
    val isNew: Boolean,
    val fragmentGain: Int
)

/** 抽卡结果（17.5 结构扩展：增加碎片与稀有度明细，便于 UI）。 */
data class DrawResult(
    val pulled: List<String>,
    val duplicates: List<String>,
    val pity: PityCounter,
    val items: List<DrawItem> = emptyList()
)
