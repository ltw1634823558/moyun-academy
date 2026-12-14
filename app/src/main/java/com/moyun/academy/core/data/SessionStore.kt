package com.moyun.academy.core.data

import android.content.Context
import androidx.room.withTransaction
import androidx.core.content.edit
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.domain.withShuffledOptions
import java.security.MessageDigest
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.SessionDraftEntity
import com.moyun.academy.core.model.StudySession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 只有第一次升级才读取旧快照。此后快照与结算、清空、恢复共用 Room 事务。 */
class SessionStore(context: Context, private val database: MoyunDatabase) {
    private val legacy = context.getSharedPreferences("moyun_session_state", Context.MODE_PRIVATE)
    private val dao = database.gameDao()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    data class Restored(val state: StudySession, val modeKey: String = "")

    @Serializable
    private data class Compact(
        val state: StudySession, val modeKey: String, val cardIds: List<String>, val signature: String
    )

    // 题目仅按身份和顺序引用。重建时验证题干、判分数据及选项顺序，避免把旧答案套在新题上。
    private fun signature(cards: List<Card>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for (card in cards) {
            digest.update(json.encodeToString(card.copy(mastery = 0f)).encodeToByteArray())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private var cachedCards: List<Card>? = null
    private var cachedSignature = ""

    @Synchronized
    private fun compact(state: StudySession, key: String): String {
        if (cachedCards !== state.cards) {
            cachedSignature = signature(state.cards)
            cachedCards = state.cards
        }
        return json.encodeToString(Compact(state.copy(cards = emptyList()), key,
            state.cards.map { it.cardId }, cachedSignature))
    }

    private suspend fun decode(raw: String): Restored? {
        val fields = json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonObject
        if ("cardIds" !in fields) {
            val old = json.decodeFromString<Restored>(raw)
            return old.takeIf { restored -> restored.state.cards.all { card ->
                val current = database.learningDao().card(card.cardId)
                current?.kpId == card.kpId && current.question == card.question && current.status == 1
            } }
        }
        val saved = json.decodeFromString<Compact>(raw)
        val learning = database.learningDao()
        val rows = saved.cardIds.chunked(500).flatMap { learning.cardsByIds(it) }.associateBy { it.cardId }
        val points = rows.values.map { it.kpId }.distinct().mapNotNull { learning.kp(it) }.associateBy { it.kpId }
        val original = saved.cardIds.map { rows[it]?.toCard(points) ?: return null }
        val cards = original.map { it.withShuffledOptions(saved.state.startedAt) }
        val restored = when (saved.signature) {
            signature(cards) -> cards
            signature(original) -> original
            else -> return null
        }
        return Restored(saved.state.copy(cards = restored), saved.modeKey)
    }

    suspend fun save(state: StudySession, modeKey: String) = withContext(Dispatchers.IO) {
        val snapshot = compact(state, modeKey)
        database.withTransaction {
            val generation = dao.draft()?.generation ?: 0L
            check(generation == state.generation) { "进度已重置或恢复，请重新开局" }
            if (dao.settlement(state.sessionId) == null) {
                dao.putDraft(SessionDraftEntity(generation = generation, snapshot = snapshot))
            }
        }
    }

    suspend fun load(): Restored? = withContext(Dispatchers.IO) {
        val restored = database.withTransaction {
            val row = dao.draft()
            val raw = if (row == null) legacy.getString("snapshot_v1", null) else row.snapshot
            val old = raw?.let { decode(it) }
            if (row == null || (raw != null && old == null)) {
                dao.putDraft(SessionDraftEntity(generation = row?.generation ?: 0L,
                    snapshot = old?.let { json.encodeToString(it) }))
            }
            old
        }
        if (legacy.contains("snapshot_v1")) legacy.edit { remove("snapshot_v1") }
        restored
    }

    suspend fun generation(): Long = dao.draft()?.generation ?: 0L
}
