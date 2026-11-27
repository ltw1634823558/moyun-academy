package com.moyun.academy.core.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.moyun.academy.core.data.room.entity.BattleAnswerEntity
import com.moyun.academy.core.data.room.entity.UserProfileEntity
import kotlinx.coroutines.flow.Flow

/**
 * 作答记录 / 玩家域 DAO（裁剪后）。
 *
 * 已移除：battle_logs（场次汇总改由 battle_answers 按 sessionId 聚合）、
 * player_state、achievements、daily_quests、challenges、player_items、
 * currency、ai_model_config、team_members。
 */
@Dao
interface GameDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnswers(answers: List<BattleAnswerEntity>)

    /** 会话结算落库：逐题明细同事务写入。 */
    @Transaction
    suspend fun saveAnswers(answers: List<BattleAnswerEntity>) {
        upsertAnswers(answers)
    }

    /** 指定会话的逐题明细。 */
    @Query("SELECT * FROM battle_answers WHERE battleId = :sessionId ORDER BY id")
    suspend fun answersOf(sessionId: String): List<BattleAnswerEntity>

    /** 指定时间之后的逐题作答（诊断 / 台账 / 曲线按天取数用）。 */
    @Query("SELECT * FROM battle_answers WHERE answeredAt >= :from ORDER BY answeredAt")
    suspend fun answersSince(from: Long): List<BattleAnswerEntity>

    /** 全部逐题作答（统计页聚合用：会话数 / 总题数 / 正确数）。 */
    @Query("SELECT * FROM battle_answers ORDER BY answeredAt")
    fun observeAllAnswers(): Flow<List<BattleAnswerEntity>>

    @Query("SELECT * FROM battle_answers ORDER BY answeredAt")
    suspend fun allAnswersOnce(): List<BattleAnswerEntity>

    @Query("SELECT COUNT(DISTINCT battleId) FROM battle_answers")
    suspend fun sessionCount(): Int

    @Query("SELECT * FROM user_profile WHERE userId = :userId")
    suspend fun userProfile(userId: String = "default"): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserProfile(profile: UserProfileEntity)

    // ---- 重置进度 ----
    @Query("DELETE FROM battle_answers")
    suspend fun clearBattleAnswers(): Int
}
