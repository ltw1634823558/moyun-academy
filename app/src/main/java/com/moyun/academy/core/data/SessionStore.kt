package com.moyun.academy.core.data

import android.content.Context
import androidx.core.content.edit
import com.moyun.academy.core.model.StudySession
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 会话状态持久化（原 BattleStateStore）：退出重进可继续当前答题会话。
 *
 * 用 SharedPreferences 存 StudySession 的 JSON 快照——会话态是纯领域对象，
 * 序列化后可在进程重启后无损恢复（含逐题 logs / 连击 / 当前进度）。
 *
 * 不写 Room：会话是高频临时态，落库会放大写入；结算由 SettleSessionUseCase 统一落库。
 */
class SessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Snapshot(
        val state: StudySession,
        val savedAt: Long,
        /**
         * 本场会话的「意图指纹」（策略 + 范围 + 题量…）。空串 = 旧快照。
         * 没有它时，退出日常复习后再点「专项练习 / 卡组」会被旧快照顶掉——
         * 用户点的是新入口，拿到的却是上一场没打完的日常复习。
         */
        val modeKey: String = ""
    )

    fun save(state: StudySession, modeKey: String = "") {
        prefs.edit(commit = true) {
            putString(KEY, json.encodeToString(Snapshot(state, System.currentTimeMillis(), modeKey)))
        }
    }

    fun load(): Restored? {
        val raw = prefs.getString(KEY, null) ?: return null
        return try {
            val s = json.decodeFromString<Snapshot>(raw)
            // 已结束的会话不再恢复（结算页已接管）
            if (s.state.isFinished) {
                clear()
                return null
            }
            Restored(s.state, s.modeKey)
        } catch (e: Exception) {
            clear()
            null
        }
    }

    fun clear() {
        prefs.edit(commit = true) { remove(KEY) }
    }

    data class Restored(
        val state: StudySession,
        /** 旧快照没有该字段，反序列化为空串。 */
        val modeKey: String = ""
    )

    private companion object {
        const val PREFS = "moyun_session_state"
        const val KEY = "snapshot_v1"
    }
}
