package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.StaticContent
import com.moyun.academy.core.data.room.entity.ScholarEntity
import com.moyun.academy.core.data.toEntity
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.GachaPool
import com.moyun.academy.core.model.Rarity
import com.moyun.academy.core.model.Scholar
import com.moyun.academy.core.model.SkillType
import org.junit.Test

/** P36：设计 11A.3 第 4 类「专精池（按二级领域细分，新增时即开放）」。 */
class SpecialistPoolRulesTest {

    private fun scholar(id: String, vararg kpIds: String) = Scholar(
        id = id, name = id, title = id, domain = Domain.D3, rarity = Rarity.SR,
        skillName = "测试", skillType = SkillType.SINGLE_TARGET,
        baseHp = 100, baseAtk = 70, baseDef = 10, crit = 0f, speed = 30,
        kpIds = kpIds.toList()
    )

    @Test
    fun `二级编号只取真实KP前缀且拒绝非法id`() {
        assertThat(SpecialistPoolRules.secondaryOf("D3.2.4.001")).isEqualTo("D3.2")
        assertThat(SpecialistPoolRules.secondaryOf("D6.31.10.001")).isEqualTo("D6.31")
        assertThat(SpecialistPoolRules.secondaryOf("D3.2")).isNull()      // 层级不足
        assertThat(SpecialistPoolRules.secondaryOf("d3.2.1.001")).isEqualTo("d3.2") // 大小写保留原样
        assertThat(SpecialistPoolRules.secondaryOf("XX.2.1.001")).isNull()
        assertThat(SpecialistPoolRules.secondaryOf("D3.x.1.001")).isNull()
        assertThat(SpecialistPoolRules.secondaryOf("D33.2.1.001")).isNull()
    }

    @Test
    fun `专精池只收录真在该二级领域有绑定KP的名士`() {
        val pools = SpecialistPoolRules.build(
            listOf(
                scholar("a", "D3.2.1.001", "D3.3.1.001"),
                scholar("b", "D3.2.2.001"),
                scholar("c", "D3.5.1.001")
            )
        ) { 7 }
        assertThat(pools).hasSize(3) // D3.2 / D3.3 / D3.5，各有绑定即建池
        val os = pools.first { it.specialty == "D3.2" }
        assertThat(os.members.map { it.scholarId }).containsExactly("a", "b")
        assertThat(pools.first { it.specialty == "D3.3" }.members.map { it.scholarId }).containsExactly("a")
        assertThat(pools.none { it.specialty == "D3.5" && it.members.any { m -> m.scholarId == "a" } }).isTrue()
        assertThat(pools.all { it.members.all { m -> m.weight == 7 } }).isTrue()
    }

    @Test
    fun `专精池恒开放且id可从specialty推导`() {
        val pools = SpecialistPoolRules.build(listOf(scholar("a", "D3.2.1.001"))) { 1 }
        assertThat(pools).hasSize(1)
        val p = pools.single()
        assertThat(p.isOpen).isTrue()
        assertThat(p.id).isEqualTo("pool_spec_D3_2")
        assertThat(p.name).isEqualTo("D3.2·专精池")
        assertThat(p.specialty).isEqualTo("D3.2")
        assertThat(p.domain).isNull()
        assertThat(p.isNewbie).isFalse()
        assertThat(SpecialistPoolRules.idFor("D6.31")).isEqualTo("pool_spec_D6_31")
    }

    @Test
    fun `空名士不建池且spurious绑定不产生空池`() {
        assertThat(SpecialistPoolRules.build(emptyList()) { 1 }).isEmpty()
        assertThat(SpecialistPoolRules.build(listOf(scholar("a", "bad", "D3.2"))) { 1 }).isEmpty()
    }

    @Test
    fun `生产名士派生专精池不与既有池冲突且成员真绑定`() {
        val base = StaticContent.allPools.filter { it.specialty == null }
        val spec = StaticContent.allPools.filter { it.specialty != null }
        assertThat(base).hasSize(10) // 常驻 + 八领域 + 新手，保持既有数量
        assertThat(spec.size).isAtLeast(20)
        assertThat(spec.all { it.isOpen }).isTrue()
        assertThat(spec.map { it.id }.toSet().size).isEqualTo(spec.size)
        assertThat(spec.map { it.id }.toSet().intersect(base.map { it.id }.toSet())).isEmpty()

        spec.forEach { pool ->
            val branch = pool.specialty!!
            assertThat(pool.members).isNotEmpty()
            pool.members.forEach { m ->
                val s = StaticContent.scholarMap[m.scholarId]
                check(s != null) { "专精池 ${pool.id} 引用不存在的名士 ${m.scholarId}" }
                check(s.kpIds.mapNotNull(SpecialistPoolRules::secondaryOf).contains(branch)) {
                    "专精池 ${pool.id} 混入了未在 $branch 绑定 KP 的名士 ${m.scholarId}"
                }
                check(m.weight > 0) { "专精池 ${pool.id} 权重非正" }
            }
        }
    }

    @Test
    fun `专精池映射type为3但不改Room表结构`() {
        val p = SpecialistPoolRules.build(listOf(scholar("a", "D3.2.1.001"))) { 4 }.single()
        assertThat(p.specialty).isNotNull()
        // type=3 复用既有 Int 列，不新增列、不加 Migration
        assertThat(p.toEntity().type).isEqualTo(3)
        assertThat(p.toEntity().domain).isNull()
        assertThat(p.toEntity().isOpen).isTrue()
        val roundTrip = com.moyun.academy.core.data.toGachaPool(
            p.toEntity(),
            p.members.map { it.toEntity(p.id) },
            listOf(ScholarEntity(
                scholarId = "a", name = "a", archetype = 0, rarity = Rarity.SR.ordinal,
                mainDomain = "D3", subDomain = "", skillType = 0,
                baseHp = 100, baseAtk = 70, baseDef = 10, skillId = "test"
            ))
        )
        assertThat(roundTrip.specialty).isEqualTo("D3.2")
        assertThat(roundTrip.members.map { it.scholarId }).containsExactly("a")
    }

    @Test
    fun `既有池specialty为空不会被误判`( ) {
        val standard = GachaPool(id = "pool_standard", name = "常驻池", members = listOf(
            com.moyun.academy.core.model.PoolMember("a", Rarity.R, 1)
        ))
        val newbie = standard.copy(id = "pool_newbie", isNewbie = true)
        val domain = standard.copy(id = "pool_D3", domain = Domain.D3)
        assertThat(standard.specialty).isNull()
        assertThat(newbie.specialty).isNull()
        assertThat(domain.specialty).isNull()
        assertThat(standard.toEntity().type).isEqualTo(0)
        assertThat(newbie.toEntity().type).isEqualTo(2)
        assertThat(domain.toEntity().type).isEqualTo(1)
    }
}
