package com.moyun.academy.core.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.moyun.academy.core.data.room.entity.*
import kotlinx.coroutines.flow.Flow

/** 名士 / 养成 / 抽卡域 DAO。 */
@Dao
interface ScholarDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScholars(scholars: List<ScholarEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScholarKps(links: List<ScholarKpEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: List<ScholarProgressEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgressOne(progress: ScholarProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPools(pools: List<GachaPoolEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPoolScholars(links: List<PoolScholarEntity>)

    @Query("DELETE FROM pool_scholar")
    suspend fun deleteAllPoolScholars(): Int

    /**
     * P29：池成员**整体替换**（删净再写）。
     * upsert 只增不改删——领域池成员配置变化（如 P29 补齐五领域专属名士）后，
     * 旧的「全员凑数」成员会永远残留（真机实测：D1 池混着 D2/D3/D6 名士）。
     * 池成员是静态配置、无用户数据，整体替换安全且天然幂等。
     */
    @Transaction
    suspend fun replaceAllPoolScholars(links: List<PoolScholarEntity>) {
        deleteAllPoolScholars()
        upsertPoolScholars(links)
    }

    @Query("SELECT * FROM scholars ORDER BY rarity DESC, scholarId")
    fun observeScholars(): Flow<List<ScholarEntity>>

    @Query("SELECT * FROM scholars ORDER BY rarity DESC, scholarId")
    suspend fun allScholarsOnce(): List<ScholarEntity>

    @Query("SELECT * FROM scholars WHERE scholarId = :id")
    suspend fun scholar(id: String): ScholarEntity?

    @Query("SELECT * FROM scholar_progress ORDER BY scholarId")
    fun observeProgress(): Flow<List<ScholarProgressEntity>>

    @Query("SELECT * FROM scholar_progress ORDER BY scholarId")
    suspend fun observeProgressOnce(): List<ScholarProgressEntity>

    @Query("SELECT * FROM scholar_progress WHERE owned = 1 ORDER BY scholarId")
    suspend fun ownedProgressOnce(): List<ScholarProgressEntity>

    @Query("SELECT * FROM scholar_progress WHERE scholarId = :id")
    suspend fun progress(id: String): ScholarProgressEntity?

    @Query("SELECT kpId FROM scholar_kp WHERE scholarId = :scholarId")
    suspend fun scholarKpIds(scholarId: String): List<String>

    @Query("SELECT * FROM gacha_pools ORDER BY type, id")
    fun observePools(): Flow<List<GachaPoolEntity>>

    @Query("SELECT * FROM gacha_pools ORDER BY type, id")
    suspend fun observePoolsOnce(): List<GachaPoolEntity>

    @Query("SELECT * FROM gacha_pools WHERE id = :id")
    suspend fun pool(id: String): GachaPoolEntity?

    @Query("SELECT * FROM pool_scholar WHERE poolId = :poolId")
    suspend fun poolMembers(poolId: String): List<PoolScholarEntity>

    @Query("SELECT * FROM currency WHERE userId = :userId")
    suspend fun currency(userId: String = "default"): CurrencyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCurrency(currency: CurrencyEntity)

    @Query("SELECT * FROM pity_counter WHERE poolId = :poolId")
    suspend fun pity(poolId: String): PityCounterEntity?

    @Query("SELECT * FROM pity_counter")
    suspend fun allPityOnce(): List<PityCounterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPity(pity: PityCounterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDrawRecord(record: DrawRecordEntity)

    @Query("SELECT * FROM draw_records WHERE poolId = :poolId ORDER BY drawnAt DESC LIMIT :limit")
    suspend fun recentDraws(poolId: String, limit: Int = 50): List<DrawRecordEntity>

    @Query("SELECT COUNT(*) FROM draw_records")
    suspend fun drawCount(): Int

    /**
     * 抽卡事务（TC-P1-12）：扣货币 + 写记录 + 更新保底 + 碎片入账同事务；任一步失败整笔回滚。
     * 返回 true 表示货币充足并完成扣款；false 表示余额不足，调用方不得落任何数据。
     *
     * P24：双货币——单抽扣花诏令（[tokenCost]），十连扣金叶子（[leafCost]）。
     * 两者在同一次事务里一起校验、一起扣，避免「花诏令扣了、金叶子不够」这种半截状态。
     */
    @Transaction
    suspend fun commitDraw(
        tokenCost: Int,
        leafCost: Int,
        records: List<DrawRecordEntity>,
        newPity: PityCounterEntity,
        fragmentGains: Map<String, Int>,
        userId: String = "default"
    ): Boolean {
        val cur = currency(userId) ?: CurrencyEntity(userId = userId)
        if (cur.token < tokenCost) return false
        if (cur.leaf < leafCost) return false
        upsertCurrency(cur.copy(token = cur.token - tokenCost, leaf = cur.leaf - leafCost))
        records.forEach { insertDrawRecord(it) }
        upsertPity(newPity)
        fragmentGains.forEach { (scholarId, gain) ->
            if (gain > 0) {
                val p = progress(scholarId)
                if (p != null) upsertProgressOne(p.copy(fragments = p.fragments + gain))
            }
        }
        return true
    }

    /** 重置养成（保留「已拥有」，避免清空后无法编队）。 */
    @Query("UPDATE scholar_progress SET level = 1, rank = 0, breakthrough = 0, skillLevel = 1, affinity = 0, fragments = 0, starLevel = 1, exp = 0, equippedCount = 0")
    suspend fun resetScholarGrowth(): Int

    @Query("DELETE FROM pity_counter")
    suspend fun clearPity(): Int
}
