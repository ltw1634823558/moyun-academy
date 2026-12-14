package com.moyun.academy.core.data

import android.content.Context
import androidx.room.withTransaction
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

    suspend fun save(state: StudySession, modeKey: String) = withContext(Dispatchers.IO) {
        val snapshot = json.encodeToString(Restored(state, modeKey))
        database.withTransaction {
            val generation = dao.draft()?.generation ?: 0L
            check(generation == state.generation) { "进度已重置或恢复，请重新开局" }
            if (dao.settlement(state.sessionId) == null) {
                dao.putDraft(SessionDraftEntity(generation = generation, snapshot = snapshot))
            }
        }
    }

    suspend fun load(): Restored? = withContext(Dispatchers.IO) {
        val row = database.withTransaction {
            dao.draft() ?: run {
                val raw = legacy.getString("snapshot_v1", null)
                val migrated = raw?.let {
                    val old = json.decodeFromString<Restored>(it)
                    val cards = old.state.cards
                    val matching = cards.all { card ->
                        val current = database.learningDao().card(card.cardId)
                        current?.kpId == card.kpId && current.question == card.question
                    }
                    if (!matching) {
                        android.util.Log.w("SessionStore", "旧版会话题库已变更，未迁入过期草稿")
                        null
                    } else json.encodeToString(old)
                }
                SessionDraftEntity(snapshot = migrated).also { dao.putDraft(it) }
            }
        }
        if (legacy.contains("snapshot_v1")) legacy.edit().remove("snapshot_v1").apply()
        row.snapshot?.let { json.decodeFromString<Restored>(it) }
    }

    suspend fun generation(): Long = dao.draft()?.generation ?: 0L
}
