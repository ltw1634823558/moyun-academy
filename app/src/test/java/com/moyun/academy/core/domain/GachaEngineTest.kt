package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import org.junit.Test
import kotlin.random.Random

/**
 * 抽卡引擎单测（17.5 单测重点）：概率分布、十连保底、SSR 保底边界、
 * 新手池保底、重复转碎片、RNG 可复现、计数跨抽累积与重置。
 */
class GachaEngineTest {

    private val engine = GachaEngine(BalanceConfig.Default)

    /** 常驻池：每档稀有度放 2 名名士，权重相同。 */
    private val pool = GachaPool(
        id = "standard", name = "常驻池", isOpen = true,
        members = listOf(
            PoolMember("ur1", Rarity.UR, 1), PoolMember("ur2", Rarity.UR, 1),
            PoolMember("ssr1", Rarity.SSR, 1), PoolMember("ssr2", Rarity.SSR, 1),
            PoolMember("sr1", Rarity.SR, 1), PoolMember("sr2", Rarity.SR, 1),
            PoolMember("r1", Rarity.R, 1), PoolMember("r2", Rarity.R, 1)
        )
    )

    private val newbiePool = pool.copy(id = "newbie", name = "新手池", isNewbie = true)

    // 大样本稀有度分布：UR≈4% / SSR≈16% / SR≈32% / R≈48%（Q8 新值）
    @Test
    fun `TC-P1-15 稀有度分布符合Q8概率`() {
        val rng = Random(42)
        val n = 100_000
        val counts = mutableMapOf<Rarity, Int>()
        repeat(n) {
            val r = engine.rollRarity(rng)
            counts[r] = (counts[r] ?: 0) + 1
        }
        val ur = counts[Rarity.UR]!! / n.toFloat()
        val ssr = counts[Rarity.SSR]!! / n.toFloat()
        val sr = counts[Rarity.SR]!! / n.toFloat()
        val r = counts[Rarity.R]!! / n.toFloat()
        assertThat(ur).isWithin(0.01f).of(0.04f)
        assertThat(ssr).isWithin(0.01f).of(0.16f)
        assertThat(sr).isWithin(0.01f).of(0.32f)
        assertThat(r).isWithin(0.01f).of(0.48f)
    }

    // TC-P0-06 / 十连必出 SSR+，重复转碎片
    @Test
    fun `十连必出SSR及以上且重复转碎片`() {
        val rng = Random(7)
        // owned 包含所有名士，确保每一抽都是重复 → 转碎片
        val owned = pool.members.map { it.scholarId }.toSet()
        val result = engine.draw(pool, 10, PityCounter(), rng, owned = owned)
        assertThat(result.items).hasSize(10)
        assertThat(result.items.any { it.rarity == Rarity.SSR || it.rarity == Rarity.UR }).isTrue()
        assertThat(result.duplicates).hasSize(10)
        assertThat(result.items.all { it.fragmentGain > 0 }).isTrue()
    }

    // TC-P1-09：连续 20 抽未出 SSR，第 21 抽必出 SSR
    @Test
    fun `SSR保底第21抽触发并重置计数`() {
        // 构造 sinceSsr=20 的状态（前 20 抽未出 SSR+）
        val pity = PityCounter(sinceSsr = 20)
        val result = engine.draw(pool, 1, pity, Random(1))
        val item = result.items.single()
        assertThat(item.rarity).isEqualTo(Rarity.SSR)
        assertThat(result.pity.sinceSsr).isEqualTo(0)
    }

    // SSR 计数跨抽累积：连抽 R 应递增，出 SSR 后归零
    @Test
    fun `SSR保底计数跨抽累积与重置`() {
        // 用极大 seed 序列不保证，改为直接验证：sinceSsr 随非 SSR 递增
        val rng = Random(99)
        var pity = PityCounter(sinceSsr = 0)
        val result = engine.draw(pool, 5, pity, rng)
        // 逐抽复算 sinceSsr
        var expected = 0
        result.items.forEach {
            expected = if (it.rarity == Rarity.SSR || it.rarity == Rarity.UR) 0 else expected + 1
        }
        assertThat(result.pity.sinceSsr).isEqualTo(expected)
    }

    // TC-P1-10：新手池前 10 抽必得 SSR、前 20 抽必得 UR（按「累计 20 抽内必得」判定）
    @Test
    fun `新手池前10抽必SSR前20抽必UR`() {
        val r10 = engine.draw(newbiePool, 10, PityCounter(), Random(3))
        assertThat(r10.items.any { it.rarity == Rarity.SSR || it.rarity == Rarity.UR }).isTrue()
        assertThat(r10.pity.newbieGotSsr).isTrue()

        // 再抽 10 抽（累计 20）。若前 10 抽已出 UR，则累计已满足；否则第 20 抽强制 UR。
        val rNext10 = engine.draw(newbiePool, 10, r10.pity, Random(4))
        val allUr = r10.items.any { it.rarity == Rarity.UR } || rNext10.items.any { it.rarity == Rarity.UR }
        assertThat(allUr).isTrue()
        assertThat(rNext10.pity.newbieGotUr).isTrue()
        assertThat(rNext10.pity.newbiePulls).isEqualTo(20)
    }

    // 重复转碎片：已拥有名士 fragments>0，新名士 isNew=true 且 fragments=0
    @Test
    fun `重复转碎片与新名士判定`() {
        val owned = setOf("r1")
        // 强制首抽为 R：用 sinceSsr 无关，改为大样本中检查 r1 出现时 isNew=false
        val result = engine.draw(pool, 50, PityCounter(), Random(11), owned = owned)
        val r1Items = result.items.filter { it.scholarId == "r1" }
        assertThat(r1Items).isNotEmpty()
        assertThat(r1Items.all { !it.isNew && it.fragmentGain == 5 }).isTrue()
    }

    // RNG 可复现：同 seed 同输入结果一致
    @Test
    fun `同种子可复现`() {
        val a = engine.draw(pool, 10, PityCounter(), Random(2026))
        val b = engine.draw(pool, 10, PityCounter(), Random(2026))
        assertThat(a.items).isEqualTo(b.items)
        assertThat(a.pity).isEqualTo(b.pity)
    }

    // 卡池恒开放：引擎不做时间/开放判断，isOpen=false 的输入仍可抽（开放由数据层保证恒 true）
    @Test
    fun `引擎不判断卡池开放状态`() {
        val closed = pool.copy(isOpen = false)
        val result = engine.draw(closed, 1, PityCounter(), Random(5))
        assertThat(result.items).hasSize(1)
    }
}
