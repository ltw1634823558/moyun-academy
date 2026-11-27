package com.moyun.academy.core.domain

import com.moyun.academy.core.model.GachaPool
import com.moyun.academy.core.model.PoolMember
import com.moyun.academy.core.model.Rarity
import com.moyun.academy.core.model.Scholar

/**
 * P36 专精池（设计 11A.3 第 4 类）：按知识点二级领域细分，新增即开放、无前置解锁。
 *
 * 设计第 4.2 节的二级领域示例表只覆盖 P1 的 D3/D6 分支；P28 扩量后实际 kp_id
 * 已有 D2.10~D2.19、D3.9~D3.18、D6.9~D6.31 等编号，硬套示例中文名会错标。
 * 因此池名只使用**内容包中真实存在的二级编号**（D3.2·专精池），不编造名称。
 *
 * 成员严格按「名士绑定的 KP 真在该二级领域」筛选，不回退全体名士——否则
 * 「专精池」就与常驻池同义，重蹈 P29 修掉的「领域池混入他域名士」覆辙。
 */
object SpecialistPoolRules {

    /** 从 `D3.2.4.001` 提取 `D3.2`；非法/层级不足的 id 返回 null。 */
    fun secondaryOf(kpId: String): String? {
        val parts = kpId.split('.')
        if (parts.size < 3) return null
        val domain = parts[0]
        if (domain.length != 2 || !domain[0].equals('D', ignoreCase = true) || !domain[1].isDigit()) return null
        val branch = parts[1]
        if (branch.isEmpty() || !branch.all { it.isDigit() }) return null
        return "$domain.$branch"
    }

    fun idFor(specialty: String): String =
        GachaPool.SPECIALTY_PREFIX + specialty.replace('.', '_')

    /**
     * 由名士真实 kpIds 派生专精池。
     * @param weightFor 稀有度权重函数，由 StaticContent 传入，避免规则层重复持有数值表。
     */
    fun build(scholars: List<Scholar>, weightFor: (Rarity) -> Int): List<GachaPool> {
        val byBranch = LinkedHashMap<String, LinkedHashSet<String>>()
        scholars.forEach { s ->
            s.kpIds.mapNotNull(::secondaryOf).distinct().forEach { branch ->
                byBranch.getOrPut(branch) { linkedSetOf() }.add(s.id)
            }
        }
        val byId = scholars.associateBy { it.id }
        return byBranch.entries.sortedBy { it.key }.map { (branch, ids) ->
            GachaPool(
                id = idFor(branch),
                name = "$branch·专精池",
                isOpen = true,
                members = ids.map { id ->
                    val scholar = byId.getValue(id)
                    PoolMember(id, scholar.rarity, weightFor(scholar.rarity))
                }
            )
        }
    }
}
