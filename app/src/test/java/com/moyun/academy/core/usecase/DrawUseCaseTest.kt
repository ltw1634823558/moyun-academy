package com.moyun.academy.core.usecase

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.room.entity.*
import com.moyun.academy.core.domain.BalanceConfig
import com.moyun.academy.core.domain.GachaEngine
import com.moyun.academy.core.domain.LeafEconomy
import com.moyun.academy.core.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.random.Random
import org.junit.Test

/** DrawUseCase 单测：TC-P1-12 抽卡事务——余额不足整笔回滚，不落任何数据。纯 JVM。 */
class DrawUseCaseTest {

    /** 内存 fake：覆盖 commitDraw 模拟 Room @Transaction 语义。 */
    private class FakeDao(var token: Int, var leaf: Int = 0) : ScholarDao {
        var drawRecords = 0
        var pityWrites = 0
        var fragmentWrites = 0
        override suspend fun currency(userId: String) = CurrencyEntity(userId, token, leaf)
        override suspend fun upsertCurrency(c: CurrencyEntity) { token = c.token; leaf = c.leaf }
        override suspend fun ownedProgressOnce() = listOf<ScholarProgressEntity>()
        override suspend fun pity(poolId: String): PityCounterEntity? = null
        override suspend fun progress(id: String): ScholarProgressEntity? = ScholarProgressEntity(id)
        override suspend fun upsertProgressOne(p: ScholarProgressEntity) { fragmentWrites++ }
        override suspend fun insertDrawRecord(r: DrawRecordEntity) { drawRecords++ }
        override suspend fun upsertPity(p: PityCounterEntity) { pityWrites++ }
        override suspend fun commitDraw(
            tokenCost: Int, leafCost: Int, records: List<DrawRecordEntity>,
            newPity: PityCounterEntity, fragmentGains: Map<String, Int>, userId: String
        ): Boolean {
            if (token < tokenCost) return false // 整笔不落
            if (leaf < leafCost) return false   // P24：双货币一起校验
            token -= tokenCost
            leaf -= leafCost
            records.forEach { insertDrawRecord(it) }
            upsertPity(newPity)
            fragmentGains.forEach { if (it.value > 0) upsertProgressOne(progress(it.key)!!) }
            return true
        }
        // 其余方法本测试不涉及
        override suspend fun upsertScholars(s: List<ScholarEntity>) {}
        override suspend fun upsertScholarKps(l: List<ScholarKpEntity>) {}
        override suspend fun upsertProgress(p: List<ScholarProgressEntity>) {}
        override suspend fun upsertPools(p: List<GachaPoolEntity>) {}
        override suspend fun upsertPoolScholars(l: List<PoolScholarEntity>) {}
        override suspend fun deleteAllPoolScholars(): Int = 0
        override fun observeScholars(): Flow<List<ScholarEntity>> = flowOf(emptyList())
        override suspend fun allScholarsOnce() = emptyList<ScholarEntity>()
        override suspend fun scholar(id: String): ScholarEntity? = null
        override fun observeProgress(): Flow<List<ScholarProgressEntity>> = flowOf(emptyList())
        override suspend fun observeProgressOnce() = emptyList<ScholarProgressEntity>()
        override suspend fun scholarKpIds(scholarId: String) = emptyList<String>()
        override suspend fun allPityOnce() = emptyList<PityCounterEntity>()
        override fun observePools(): Flow<List<GachaPoolEntity>> = flowOf(emptyList())
        override suspend fun observePoolsOnce() = emptyList<GachaPoolEntity>()
        override suspend fun pool(id: String): GachaPoolEntity? = null
        override suspend fun poolMembers(poolId: String) = emptyList<PoolScholarEntity>()
        override suspend fun recentDraws(poolId: String, limit: Int) = emptyList<DrawRecordEntity>()
        override suspend fun drawCount(): Int = drawRecords
        override suspend fun resetScholarGrowth(): Int = 0
        override suspend fun clearPity(): Int = 0
    }

    private fun pool() = GachaPool(
        id = "permanent", name = "常驻池", members = listOf(
            PoolMember("s_r", Rarity.R, 48),
            PoolMember("s_sr", Rarity.SR, 32),
            PoolMember("s_ssr", Rarity.SSR, 16),
            PoolMember("s_ur", Rarity.UR, 4)
        )
    )

    private suspend fun run(tokens: Int, leaves: Int, count: Int): Pair<DrawUseCase.Result, FakeDao> {
        val dao = FakeDao(tokens, leaves)
        val uc = DrawUseCase(dao, GachaEngine(BalanceConfig.Default))
        // 与 GachaViewModel 同一口径：单抽花诏令、十连金叶子
        val tokenCost = if (count >= LeafEconomy.TEN) 0 else count * 10
        val result = uc(
            DrawUseCase.Params(
                pool = pool(), count = count,
                tokenCost = tokenCost, leafCost = LeafEconomy.tenPullCost(count),
                rng = Random(7)
            )
        )
        return result to dao
    }

    @Test
    fun `TC-P1-12 余额不足整笔回滚不落数据`() = kotlinx.coroutines.runBlocking {
        // P24：单抽扣花诏令，这里造「花诏令只有 5」的场景
        val (result, dao) = run(tokens = 5, leaves = 100, count = 1)
        assertThat(result).isInstanceOf(DrawUseCase.Result.InsufficientCurrency::class.java)
        assertThat((result as DrawUseCase.Result.InsufficientCurrency).kind)
            .isEqualTo(DrawUseCase.CurrencyKind.TOKEN)
        assertThat(dao.drawRecords).isEqualTo(0)
        assertThat(dao.pityWrites).isEqualTo(0)
        assertThat(dao.fragmentWrites).isEqualTo(0)
        assertThat(dao.token).isEqualTo(5)   // 未扣款
        assertThat(dao.leaf).isEqualTo(100)  // 金叶子也不动
    }

    @Test
    fun `余额充足则扣款并落库`() = kotlinx.coroutines.runBlocking {
        // P24：十连要金叶子，这里给够 10 枚（花诏令多少不影响十连）
        val (result, dao) = run(tokens = 300, leaves = LeafEconomy.LEAF_PER_TEN_PULL, count = 10)
        assertThat(result).isInstanceOf(DrawUseCase.Result.Success::class.java)
        assertThat(dao.drawRecords).isEqualTo(10)
        assertThat(dao.pityWrites).isEqualTo(1)
    }

    // ---------------- P24：单抽花诏令 / 十连金叶子 ----------------

    @Test
    fun `单抽只扣花诏令不动金叶子`() = kotlinx.coroutines.runBlocking {
        val (result, dao) = run(tokens = 100, leaves = 50, count = 1)
        assertThat(result).isInstanceOf(DrawUseCase.Result.Success::class.java)
        assertThat(dao.token).isEqualTo(90)  // 扣 10 花诏令
        assertThat(dao.leaf).isEqualTo(50)   // 金叶子一分不动
    }

    @Test
    fun `十连只扣金叶子不动花诏令`() = kotlinx.coroutines.runBlocking {
        val (result, dao) = run(tokens = 300, leaves = 10, count = 10)
        assertThat(result).isInstanceOf(DrawUseCase.Result.Success::class.java)
        assertThat(dao.leaf).isEqualTo(0)
        assertThat(dao.token).isEqualTo(300) // 花诏令一分不动
    }

    @Test
    fun `十连金叶子不足时整笔回滚且不扣花诏令`() = kotlinx.coroutines.runBlocking {
        // 手里 300 花诏令、只有 9 叶——这是存量用户最可能踩的边界
        val (result, dao) = run(tokens = 300, leaves = 9, count = 10)
        assertThat(result).isInstanceOf(DrawUseCase.Result.InsufficientCurrency::class.java)
        assertThat((result as DrawUseCase.Result.InsufficientCurrency).kind)
            .isEqualTo(DrawUseCase.CurrencyKind.LEAF)
        assertThat(dao.token).isEqualTo(300)
        assertThat(dao.leaf).isEqualTo(9)
        assertThat(dao.drawRecords).isEqualTo(0)
        assertThat(dao.pityWrites).isEqualTo(0)
    }
}
