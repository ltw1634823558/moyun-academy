package com.moyun.academy.core.data.room.dao

import androidx.room.Dao
import com.moyun.academy.core.data.room.entity.SessionDraftEntity
import com.moyun.academy.core.data.room.entity.SettledSessionEntity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.moyun.academy.core.data.room.entity.BattleAnswerEntity
import com.moyun.academy.core.data.room.entity.CardLastAnswerRow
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
    @Query("SELECT * FROM battle_answers WHERE id > :after ORDER BY id LIMIT :limit")
    suspend fun page(after: Long, limit: Int): List<BattleAnswerEntity>

    @Query("SELECT COUNT(*) FROM knowledge_points")
    suspend fun pointCount(): Int

    @Query("SELECT COUNT(*) FROM srs_states")
    suspend fun scheduleCount(): Int

    @Query("SELECT (SELECT COUNT(*) FROM session_draft WHERE snapshot IS NOT NULL) > 0")
    suspend fun hasPendingDraft(): Boolean

    @Query("SELECT COUNT(*) FROM battle_answers")
    suspend fun answerCount(): Int

    @Query("""
        INSERT INTO battle_answers(battleId, cardId, correct, costMs, grade, answeredAt)
        SELECT :battle, :card, :correct, :cost, :grade, :time
        WHERE NOT EXISTS (SELECT 1 FROM battle_answers INDEXED BY index_battle_answers_battleId
            WHERE battleId = :battle AND cardId = :card AND answeredAt = :time)
    """)
    suspend fun mergeAnswer(battle: String, card: String, correct: Boolean, cost: Long, grade: Int, time: Long): Long

    @Query("SELECT * FROM cards WHERE status = 3")
    suspend fun archivedCards(): List<com.moyun.academy.core.data.room.entity.CardEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addArchive(cards: List<com.moyun.academy.core.data.room.entity.CardEntity>)

    @Query("SELECT cardId, answeredAt, correct FROM battle_answers ORDER BY answeredAt")
    suspend fun history(): List<com.moyun.academy.core.data.room.entity.HistoryRow>

    @Query("SELECT outcome FROM settled_sessions WHERE sessionId = :id")
    suspend fun settlement(id: String): String?

    @Insert
    suspend fun recordSettlement(row: SettledSessionEntity)

    @Query("DELETE FROM settled_sessions")
    suspend fun clearSettlements()

    @Query("SELECT * FROM session_draft WHERE id = 1")
    suspend fun draft(): SessionDraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDraft(row: SessionDraftEntity)

    @Transaction
    suspend fun invalidateDraft() {
        putDraft(SessionDraftEntity(generation = (draft()?.generation ?: 0) + 1))
    }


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

    /**
     * 每张卡最近一次作答时刻。练习局也写 battle_answers，所以自测过、答错过的卡都算「练过」——
     * 卡组 / 题型专练按它做最久未练优先，才不会每次都出同一批题。
     */
    @Query("SELECT cardId, MAX(answeredAt) AS lastAt FROM battle_answers GROUP BY cardId")
    suspend fun lastAnsweredByCard(): List<CardLastAnswerRow>

    @Query("SELECT * FROM user_profile WHERE userId = :userId")
    suspend fun userProfile(userId: String = "default"): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserProfile(profile: UserProfileEntity)

    // ---- 重置进度 ----
    @Query("DELETE FROM battle_answers")
    suspend fun clearBattleAnswers(): Int
}
