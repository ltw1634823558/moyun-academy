package com.moyun.academy.core.data

import android.content.Context
import androidx.core.content.edit
import com.moyun.academy.core.model.Position
import com.moyun.academy.core.model.TeamSlot
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 当前编队持久化（P1-9/P1-10 六人编队）。战斗快照写 team_members，
 * 而「玩家当前编队」是轻量高频设置，用 SharedPreferences 存，避免污染 Room 战斗快照语义。
 */
class TeamStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class SlotDto(val scholarId: String, val front: Boolean)

    fun load(): List<TeamSlot> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<SlotDto>>(raw).map {
                TeamSlot(it.scholarId, if (it.front) Position.FRONT else Position.BACK)
            }
        } catch (e: Exception) { emptyList() }
    }

    fun save(slots: List<TeamSlot>) {
        prefs.edit(commit = true) {
            putString(KEY, json.encodeToString(slots.take(6).map { SlotDto(it.scholarId, it.position == Position.FRONT) }))
        }
    }

    fun clear() { prefs.edit(commit = true) { remove(KEY) } }

    private companion object {
        const val PREFS = "moyun_team"
        const val KEY = "slots_v1"
    }
}
