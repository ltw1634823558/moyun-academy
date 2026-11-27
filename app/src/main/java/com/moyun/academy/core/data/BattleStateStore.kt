package com.moyun.academy.core.data

import android.content.Context
import androidx.core.content.edit
import com.moyun.academy.core.model.BattleState
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 战斗状态持久化（P1-9：退出重进可继续战斗）。
 * 用 SharedPreferences 存 BattleState 的 JSON 快照——战斗态是纯领域对象，
 * 序列化后可在进程重启后无损恢复（含逐题 logs / 怒气 / 连击 / 血量）。
 *
 * 不写 Room：战斗是高频临时态，落库会放大写入；结算由 SettleBattle 统一落库。
 */
class BattleStateStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Snapshot(
        val state: BattleState,
        val grades: Map<String, Int>,          // cardId -> grade(0..5)，供结算 SRS
        val answeredQuestion: String? = null,
        val answeredCorrectText: String? = null,
        val savedAt: Long,
        /**
         * P25：本场战斗的「意图指纹」（模式 + 范围 + 题量…）。空串 = P25 之前的旧快照。
         * 没有它时，退出日常战斗后再点「专项练习 / 卡组 / 闯关 / 检定」会被旧快照顶掉——
         * 用户点的是新入口，拿到的却是上一场没打完的日常复习。
         */
        val modeKey: String = ""
    )

    fun save(
        state: BattleState,
        grades: Map<String, Int>,
        answeredQuestion: String?,
        answeredCorrectText: String?,
        modeKey: String = ""
    ) {
        prefs.edit(commit = true) {
            putString(
                KEY,
                json.encodeToString(
                    Snapshot(state, grades, answeredQuestion, answeredCorrectText, System.currentTimeMillis(), modeKey)
                )
            )
        }
    }

    fun load(): Restored? {
        val raw = prefs.getString(KEY, null) ?: return null
        return try {
            val s = json.decodeFromString<Snapshot>(raw)
            // 已结束的战斗不再恢复（结算页已接管）
            if (s.state.result != null) { clear(); return null }
            Restored(s.state, s.grades, s.answeredQuestion, s.answeredCorrectText, s.modeKey)
        } catch (e: Exception) {
            clear()
            null
        }
    }

    fun clear() { prefs.edit(commit = true) { remove(KEY) } }

    data class Restored(
        val state: BattleState,
        val grades: Map<String, Int>,
        val answeredQuestion: String?,
        val answeredCorrectText: String?,
        /** 旧快照（P25 之前）没有该字段，反序列化为空串。 */
        val modeKey: String = ""
    )

    private companion object {
        const val PREFS = "moyun_battle_state"
        const val KEY = "snapshot_v1"
    }
}
