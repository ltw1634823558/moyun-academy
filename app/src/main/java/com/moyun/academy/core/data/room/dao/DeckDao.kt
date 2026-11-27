package com.moyun.academy.core.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.moyun.academy.core.data.room.entity.DeckCardEntity
import com.moyun.academy.core.data.room.entity.DeckEntity
import com.moyun.academy.core.data.room.entity.DeckKpEntity
import kotlinx.coroutines.flow.Flow

/**
 * 卡组 DAO（P22）。
 *
 * 为什么不和 [LearningDao] 合并：卡组是**用户自建的策展数据**，读写模式是
 * 「整体替换成员 + 按 deckId 精确删除」，与学习域那种大批量 upsert 不同；
 * 单独一个 DAO 便于给它加事务方法（整体替换必须原子，否则中途失败会留下半套成员）。
 */
@Dao
interface DeckDao {

    @Query("SELECT * FROM decks ORDER BY updatedAt DESC")
    fun observeDecks(): Flow<List<DeckEntity>>

    @Query("SELECT * FROM decks ORDER BY updatedAt DESC")
    suspend fun decksOnce(): List<DeckEntity>

    @Query("SELECT * FROM decks WHERE id = :id")
    suspend fun deck(id: String): DeckEntity?

    @Query("SELECT kpId FROM deck_kp WHERE deckId = :deckId ORDER BY kpId")
    suspend fun kpIdsOf(deckId: String): List<String>

    @Query("SELECT cardId FROM deck_card WHERE deckId = :deckId ORDER BY cardId")
    suspend fun cardIdsOf(deckId: String): List<String>

    /** 一次取全部成员：列表页要给每个卡组算统计，逐个查会变成 N+1。 */
    @Query("SELECT * FROM deck_kp")
    suspend fun allMembers(): List<DeckKpEntity>

    @Query("SELECT * FROM deck_card")
    suspend fun allCardMembers(): List<DeckCardEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDeck(deck: DeckEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembers(members: List<DeckKpEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCardMembers(members: List<DeckCardEntity>)

    @Query("DELETE FROM deck_kp WHERE deckId = :deckId")
    suspend fun clearMembers(deckId: String)

    @Query("DELETE FROM deck_card WHERE deckId = :deckId")
    suspend fun clearCardMembers(deckId: String)

    @Query("DELETE FROM decks WHERE id = :deckId")
    suspend fun deleteDeck(deckId: String)

    /** 重置进度用：卡组是用户策展出来的「学习计划」，重置时应一并清空。 */
    @Query("DELETE FROM deck_kp")
    suspend fun clearAllMembers(): Int

    @Query("DELETE FROM deck_card")
    suspend fun clearAllCardMembers(): Int

    @Query("DELETE FROM decks")
    suspend fun clearAllDecks(): Int

    /** 保存卡组：先落元信息，再整体替换两类成员。事务保证不会出现「名字改了、成员半套」。 */
    @Transaction
    suspend fun save(
        deck: DeckEntity,
        kpIds: List<String>,
        cardIds: List<String> = emptyList()
    ) {
        upsertDeck(deck)
        clearMembers(deck.id)
        clearCardMembers(deck.id)
        if (kpIds.isNotEmpty()) {
            insertMembers(kpIds.distinct().map { DeckKpEntity(deck.id, it) })
        }
        if (cardIds.isNotEmpty()) {
            insertCardMembers(cardIds.distinct().map { DeckCardEntity(deck.id, it) })
        }
    }

    /** 删除卡组：成员先删再删主表，避免留下孤儿成员行。 */
    @Transaction
    suspend fun deleteWithMembers(deckId: String) {
        clearMembers(deckId)
        clearCardMembers(deckId)
        deleteDeck(deckId)
    }

    /** 备份恢复：整体替换全部卡组（调用方保证参数已是清洗后的集合）。 */
    @Transaction
    suspend fun replaceAll(
        decks: List<DeckEntity>,
        members: List<DeckKpEntity>,
        cardMembers: List<DeckCardEntity> = emptyList()
    ) {
        clearAllMembers()
        clearAllCardMembers()
        clearAllDecks()
        decks.forEach { upsertDeck(it) }
        if (members.isNotEmpty()) insertMembers(members)
        if (cardMembers.isNotEmpty()) insertCardMembers(cardMembers)
    }
}
