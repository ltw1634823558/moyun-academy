package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 养成档位 → 属性（P23）。
 *
 * 关注两件事：
 *  1. 新号/旧存档（Lv.1、0 阶、0 突破）倍率必须**正好是 1.0**——否则这次改动会悄悄改掉现有手感；
 *  2. 脏配置/脏存档不能把名士变弱或变成超人。
 */
class GrowthStatsTest {

    private val config = GrowthConfig.Default

    @Test
    fun `新号与旧存档倍率为 1 属性与稀有度基础值一致`() {
        assertThat(GrowthStats.multiplier()).isEqualTo(1f)
        val s = GrowthStats.apply(hp = 100, atk = 50, def = 10)
        assertThat(s).isEqualTo(GrowthStats.Stats(100, 50, 10))
    }

    @Test
    fun `等级提升单调且满级约为 1_38 倍`() {
        var last = 0f
        (1..config.levelCapFor(0)).forEach { lv ->
            val m = GrowthStats.multiplier(level = lv)
            assertThat(m).isAtLeast(last)
            last = m
        }
        // 每级 +2%，Lv.20 即 1 + 19×0.02 = 1.38
        assertThat(last).isWithin(1e-4f).of(1.38f)
    }

    @Test
    fun `阶数与突破同样加成`() {
        val base = GrowthStats.multiplier(level = 1)
        val rank1 = GrowthStats.multiplier(level = 1, rank = 1)
        val bk1 = GrowthStats.multiplier(level = 1, breakthrough = 1)
        assertThat(rank1).isGreaterThan(base)
        assertThat(bk1).isGreaterThan(base)
        // 12% 与 4% 的量级关系（配置默认值）
        assertThat(rank1 - base).isWithin(1e-4f).of(0.12f)
        assertThat(bk1 - base).isWithin(1e-4f).of(0.04f)
    }

    @Test
    fun `倍率有上限防止养成碾压学习`() {
        val capped = GrowthStats.multiplier(
            level = 999, rank = 99, breakthrough = 99,
            config = config.copy(maxStatMultiplier = 1.5f)
        )
        assertThat(capped).isEqualTo(1.5f)
    }

    @Test
    fun `脏档位按未养成处理不会反向削弱`() {
        // 负数/0 级来自手工改库或旧数据，归一为「未养成」而不是负倍率
        assertThat(GrowthStats.multiplier(level = 0)).isEqualTo(1f)
        assertThat(GrowthStats.multiplier(level = -5, rank = -3, breakthrough = -2)).isEqualTo(1f)
    }

    @Test
    fun `突破数超过上限时按上限计`() {
        val over = GrowthStats.multiplier(level = 1, breakthrough = 999)
        val capped = GrowthStats.multiplier(level = 1, breakthrough = config.maxBreakthrough)
        assertThat(over).isEqualTo(capped)
    }

    @Test
    fun `属性放大后攻防血同步生效且不低于 1`() {
        val s = GrowthStats.apply(hp = 80, atk = 55, def = 8, level = 20)
        assertThat(s.hp).isEqualTo((80 * 1.38f).toInt())
        assertThat(s.atk).isEqualTo((55 * 1.38f).toInt())
        assertThat(s.def).isEqualTo((8 * 1.38f).toInt())

        val tiny = GrowthStats.apply(hp = 1, atk = 1, def = 0, level = 1)
        assertThat(tiny.hp).isEqualTo(1)
        assertThat(tiny.atk).isEqualTo(1)
        assertThat(tiny.def).isEqualTo(0)
    }

    @Test
    fun `成长档重载与显式参数结果一致`() {
        val growth = com.moyun.academy.core.model.ScholarGrowth(
            scholarId = "s1", level = 10, rank = 1, breakthrough = 2
        )
        val viaGrowth = GrowthStats.apply(80, 55, 8, growth)
        val viaArgs = GrowthStats.apply(80, 55, 8, level = 10, rank = 1, breakthrough = 2)
        assertThat(viaGrowth).isEqualTo(viaArgs)
        // 空档位（查询不到进度）不得凭空加成
        assertThat(GrowthStats.apply(80, 55, 8, null as com.moyun.academy.core.model.ScholarGrowth?))
            .isEqualTo(GrowthStats.Stats(80, 55, 8))
    }

    // ---------------- P25：星级（掌握度进化） ----------------

    @Test
    fun `一星严格不加成`() {
        assertThat(GrowthStats.multiplier(star = 1)).isEqualTo(1f)
        // 脏存档（0 星）按一星处理，不能变成 0.94 倍削弱
        assertThat(GrowthStats.multiplier(star = 0)).isEqualTo(1f)
    }

    @Test
    fun `每星按配置加成`() {
        val star3 = GrowthStats.multiplier(star = 3)
        assertThat(star3 - 1f).isWithin(1e-4f).of(2 * config.atkPerStar)
        assertThat(GrowthStats.multiplier(star = 5)).isGreaterThan(star3)
    }

    @Test
    fun `星级超过上限按上限计且总倍率仍受限`() {
        val over = GrowthStats.multiplier(star = 99)
        val capped = GrowthStats.multiplier(star = config.maxStarBonus)
        assertThat(over).isEqualTo(capped)
        val allMax = GrowthStats.multiplier(
            level = 999, rank = 99, breakthrough = 99, star = 99
        )
        assertThat(allMax).isEqualTo(config.maxStatMultiplier)
    }

    @Test
    fun `成长档重载把星级带进属性`() {
        val base = com.moyun.academy.core.model.ScholarGrowth(scholarId = "s1")
        val starred = base.copy(starLevel = 3)
        assertThat(GrowthStats.apply(80, 55, 8, base)).isEqualTo(GrowthStats.Stats(80, 55, 8))
        assertThat(GrowthStats.apply(80, 55, 8, starred).atk).isGreaterThan(55)
    }
}
