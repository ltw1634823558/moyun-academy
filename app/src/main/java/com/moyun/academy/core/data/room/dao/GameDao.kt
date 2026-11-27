package com.moyun.academy.core.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.moyun.academy.core.data.room.entity.*
import kotlinx.coroutines.flow.Flow

/** 战斗 / 玩家 / 成就域 DAO。 */
@Dao
interface GameDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBattleLog(log: BattleLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnswers(answers: List<BattleAnswerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTeamMembers(members: List<TeamMemberEntity>)

    @Query("SELECT * FROM battle_logs ORDER BY endedAt DESC")
    fun observeBattleLogs(): Flow<List<BattleLogEntity>>

    @Query("SELECT * FROM battle_logs ORDER BY endedAt DESC")
    suspend fun observeBattleLogsOnce(): List<BattleLogEntity>

    @Query("SELECT * FROM battle_logs ORDER BY endedAt DESC LIMIT :limit")
    suspend fun recentBattles(limit: Int): List<BattleLogEntity>

    @Query("SELECT a.* FROM battle_answers a WHERE a.battleId = :battleId ORDER BY a.id")
    suspend fun answersOf(battleId: String): List<BattleAnswerEntity>

    /** 指定时间之后的逐题作答（每日任务按天统计用）。 */
    @Query("SELECT * FROM battle_answers WHERE answeredAt >= :from ORDER BY answeredAt")
    suspend fun answersSince(from: Long): List<BattleAnswerEntity>

    @Query("SELECT * FROM player_state WHERE userId = :userId")
    suspend fun playerState(userId: String = "default"): PlayerStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlayerState(state: PlayerStateEntity)

    /** 历史累计经验（P21 回填：老版本从未把结算经验入账，只能按战斗记录还原）。 */
    @Query("SELECT COALESCE(SUM(expGained), 0) FROM battle_logs")
    suspend fun totalExpGained(): Int

    /** 历史累计金币：结算公式为 ceil(exp/2)，整数运算写成 (exp+1)/2 保证逐场取整一致。 */
    @Query("SELECT COALESCE(SUM((expGained + 1) / 2), 0) FROM battle_logs")
    suspend fun totalGoldEarned(): Int

    @Query("SELECT * FROM currency WHERE userId = :userId")
    suspend fun currency(userId: String = "default"): CurrencyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCurrency(currency: CurrencyEntity)

    /**
     * P24：金叶子原子增减。
     *
     * 用单语句自增而不是「读余额 → 加 → 写回」：结算发叶与签到可能在不同协程里先后落到
     * 同一行，读改写会丢掉其中一笔（金叶子是稀有货币，丢一笔就是少一次十连）。
     * `MAX(0, ...)` 兜住负值：宁可少加，也不能把余额减成负数。
     */
    @Query("UPDATE currency SET leaf = MAX(0, leaf + :delta) WHERE userId = :userId")
    suspend fun addLeaf(delta: Int, userId: String = "default"): Int

    /** P24：记录签到日（与发叶分开写，便于签到判定与发奖各自幂等）。 */
    @Query("UPDATE player_state SET lastCheckinDay = :day WHERE userId = :userId")
    suspend fun setLastCheckinDay(day: Long, userId: String = "default"): Int

    @Query("SELECT * FROM user_profile WHERE userId = :userId")
    suspend fun userProfile(userId: String = "default"): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserProfile(profile: UserProfileEntity)

    @Query("SELECT * FROM achievements ORDER BY id")
    fun observeAchievements(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievements ORDER BY id")
    suspend fun achievementsOnce(): List<AchievementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAchievements(items: List<AchievementEntity>)

    @Query("SELECT * FROM daily_quests WHERE questDate = :date ORDER BY id")
    suspend fun questsOf(date: Long): List<DailyQuestEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuests(quests: List<DailyQuestEntity>)

    // ---- 周/月挑战（P30）----
    @Query("SELECT * FROM challenges WHERE periodKey = :periodKey ORDER BY id")
    suspend fun challengesOf(periodKey: String): List<ChallengeEntity>

    @Query("SELECT * FROM challenges WHERE id = :id")
    suspend fun challenge(id: String): ChallengeEntity?

    @Query("SELECT * FROM challenges ORDER BY createdAt DESC")
    suspend fun challengesOnce(): List<ChallengeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChallenges(rows: List<ChallengeEntity>)

    // ---- 养成道具（P31 设计 9.2：经验书/玉樱）----
    @Query("SELECT * FROM player_items")
    suspend fun itemsOnce(): List<PlayerItemEntity>

    @Query("SELECT * FROM player_items WHERE itemId = :itemId")
    suspend fun item(itemId: String): PlayerItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(rows: List<PlayerItemEntity>)

    @Query("SELECT * FROM ai_model_config WHERE id = 1")
    suspend fun aiConfig(): AiModelConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAiConfig(config: AiModelConfigEntity)

    /** 战斗结算落库：日志+逐题明细+编队快照同事务。 */
    @Transaction
    suspend fun saveBattle(log: BattleLogEntity, answers: List<BattleAnswerEntity>, team: List<TeamMemberEntity>) {
        upsertBattleLog(log)
        upsertAnswers(answers)
        upsertTeamMembers(team)
    }

    // ---- 重置进度（P3 数据运维）----
    @Query("DELETE FROM battle_answers")
    suspend fun clearBattleAnswers(): Int

    @Query("DELETE FROM battle_logs")
    suspend fun clearBattleLogs(): Int

    @Query("DELETE FROM achievements")
    suspend fun clearAchievements(): Int

    @Query("DELETE FROM daily_quests")
    suspend fun clearQuests(): Int

    @Query("DELETE FROM challenges")
    suspend fun clearChallenges(): Int

    @Query("DELETE FROM player_items")
    suspend fun clearItems(): Int
}
