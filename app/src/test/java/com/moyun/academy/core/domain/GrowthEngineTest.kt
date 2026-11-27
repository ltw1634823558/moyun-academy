package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.GrowthEvent
import com.moyun.academy.core.model.ScholarGrowth
import org.junit.Test

/** 养成引擎单测（17.3 单测重点 + TC-P1-03/13/14）。纯 JVM。 */
class GrowthEngineTest {

    private val engine = GrowthEngine()

    private fun growth(
        level: Int = 1, rank: Int = 0, exp: Int = 0, fragments: Int = 0,
        breakthrough: Int = 0, skillLevel: Int = 1, affinity: Int = 0,
        star: Int = 1, equipped: Int = 0
    ) = ScholarGrowth(
        scholarId = "s1", owned = true, level = level, rank = rank, exp = exp,
        fragments = fragments, breakthrough = breakthrough, skillLevel = skillLevel, affinity = affinity,
        starLevel = star, equippedCount = equipped
    )

    @Test
    fun `经验曲线单调递增且经验累积自动升级`() {
        val cfg = GrowthConfig.Default
        assertThat(cfg.expToNext(1)).isLessThan(cfg.expToNext(2))
        assertThat(cfg.expToNext(2)).isLessThan(cfg.expToNext(3))
        // expToNext(1)=50, expToNext(2)=100；给 150 → 连升 2 级（L1→L2 花50, L2→L3 花100）
        val r = engine.addExp(growth(level = 1, exp = 0), 150)
        assertThat(r.growth.level).isEqualTo(3)
        assertThat(r.events.filter { it.type == GrowthEvent.Type.LEVEL_UP }).hasSize(2)
    }

    @Test
    fun `等级达当前阶上限后经验封顶不可再升`() {
        val cap = GrowthConfig.Default.levelCapFor(0)
        val r = engine.addExp(growth(level = cap, exp = 0), 100000)
        assertThat(r.growth.level).isEqualTo(cap)
        assertThat(r.events.filter { it.type == GrowthEvent.Type.LEVEL_UP }).isEmpty()
    }

    @Test
    fun `升阶需满级加六件装备加金币`() {
        val cap = GrowthConfig.Default.levelCapFor(0)
        // 未达等级上限 → 失败
        assertThat(engine.tryRankUp(growth(level = cap - 1, equipped = 6), 1000).success).isFalse()
        // 满级但装备不足 → 失败
        assertThat(engine.tryRankUp(growth(level = cap, equipped = 5), 1000).success).isFalse()
        // 满级+6装备但金币不足 → 失败
        assertThat(engine.tryRankUp(growth(level = cap, equipped = 6), 100).success).isFalse()
        // 全部满足 → 成功，rank+1 且装备清零
        val ok = engine.tryRankUp(growth(level = cap, equipped = 6), 1000)
        assertThat(ok.success).isTrue()
        assertThat(ok.growth.rank).isEqualTo(1)
        assertThat(ok.growth.equippedCount).isEqualTo(0)
        assertThat(GrowthConfig.Default.levelCapFor(1)).isGreaterThan(cap)
    }

    @Test
    fun `升阶装备位需求按实际绑定数收敛_否则永远凑不齐六件`() {
        val cap = GrowthConfig.Default.levelCapFor(0)
        // 名士通常只绑定 3~4 个擅长 KP：需求收敛为 4 件时可达
        assertThat(engine.tryRankUp(growth(level = cap, equipped = 4), 1000, requiredSlots = 4).success).isTrue()
        // 少一件仍然失败（不能把门槛降低成「有装备就行」）
        assertThat(engine.tryRankUp(growth(level = cap, equipped = 3), 1000, requiredSlots = 4).success).isFalse()
        // 不传 requiredSlots 时保持旧口径（6 件），旧测试与旧调用行为不变
        assertThat(engine.tryRankUp(growth(level = cap, equipped = 4), 1000).success).isFalse()
    }


    @Test
    fun `TC-P1-13 突破不绕过掌握度`() {
        val before = growth(fragments = 100, star = 2, breakthrough = 0)
        val r = engine.tryBreakthrough(before, jade = 10)
        assertThat(r.success).isTrue()
        assertThat(r.growth.breakthrough).isEqualTo(1)
        assertThat(r.growth.fragments).isLessThan(before.fragments)
        assertThat(r.growth.starLevel).isEqualTo(before.starLevel)  // 星级不变
        assertThat(r.growth.level).isEqualTo(before.level)          // 等级不变
    }

    /**
     * P34（设计 9.1 / 17.3 / TC-P2-07）：突破必须同时提升技能等级并给出解锁事件，
     * 但「掌握度进化」这条唯一战力真路径不能被突破绕过。
     */
    @Test
    fun `突破提升技能等级并解锁里程碑但不绕过掌握度轨`() {
        val before = growth(fragments = 100, breakthrough = 0, skillLevel = 1, star = 3)
        val r = engine.tryBreakthrough(before, jade = 10)
        assertThat(r.success).isTrue()
        assertThat(r.growth.breakthrough).isEqualTo(1)
        assertThat(r.growth.skillLevel).isEqualTo(2)
        assertThat(r.growth.starLevel).isEqualTo(3)
        assertThat(r.growth.level).isEqualTo(before.level)
        assertThat(r.events.map { it.type }).contains(GrowthEvent.Type.SKILL_LEVEL_UP)
        assertThat(r.events.map { it.type }).contains(GrowthEvent.Type.SKILL_UNLOCK)
        assertThat(r.events.first { it.type == GrowthEvent.Type.SKILL_UNLOCK }.message)
            .isEqualTo("解锁「真·绝技」")
    }

    @Test
    fun `技能等级到上限封顶且材料不足不提升`() {
        val capped = growth(fragments = 1000, breakthrough = 6, skillLevel = 7)
        assertThat(engine.tryBreakthrough(capped, jade = 100).success).isFalse()
        val failed = engine.tryBreakthrough(growth(fragments = 0, skillLevel = 1), jade = 0)
        assertThat(failed.success).isFalse()
        assertThat(failed.growth.skillLevel).isEqualTo(1)
    }

    @Test
    fun `突破材料不足失败且不改变状态`() {
        val before = growth(fragments = 0)
        val r = engine.tryBreakthrough(before, jade = 0)
        assertThat(r.success).isFalse()
        assertThat(r.growth).isEqualTo(before)
    }

    // TC-P1-03：答对3次+mastery0.85+检定全对 → 升级（星级进化）
    @Test
    fun `TC-P1-03 掌握度达阈值且检定全对则星级进化`() {
        val r = engine.tryEvolveStar(
            growth(star = 2),
            kpMasteries = listOf(0.85f, 0.88f, 0.9f),
            examAllCorrect = true
        )
        assertThat(r.success).isTrue()
        assertThat(r.growth.starLevel).isEqualTo(3)
        assertThat(r.events.any { it.type == GrowthEvent.Type.STAR_EVOLVE }).isTrue()
    }

    @Test
    fun `检定失败不降级`() {
        val before = growth(star = 3)
        val r = engine.tryEvolveStar(before, listOf(0.95f), examAllCorrect = false)
        assertThat(r.success).isFalse()
        assertThat(r.growth.starLevel).isEqualTo(3) // 不降级
    }

    @Test
    fun `掌握度不足不进化且L5封顶`() {
        assertThat(engine.tryEvolveStar(growth(star = 1), listOf(0.7f), true).success).isFalse()
        assertThat(engine.tryEvolveStar(growth(star = 5), listOf(0.99f), true).success).isFalse()
    }

    // TC-P1-14：好感达阈值解锁传记
    @Test
    fun `TC-P1-14 好感达阈值解锁传记`() {
        val r = engine.addAffinity(growth(affinity = 90), 20)
        assertThat(r.growth.affinity).isEqualTo(110)
        assertThat(r.events.any { it.type == GrowthEvent.Type.UNLOCK_BIOGRAPHY }).isTrue()
    }
}
