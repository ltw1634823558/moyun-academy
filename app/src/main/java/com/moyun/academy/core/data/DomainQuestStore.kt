package com.moyun.academy.core.data

import android.content.Context
import androidx.core.content.edit
import com.moyun.academy.core.domain.DomainQuest.ClearRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 领域闯关进度（P8）：每关最佳星级，SharedPreferences 持久化（轻量、与 Room 进度解耦）。
 *
 * 为什么不放 Room：关卡由 KP 的章节实时聚合，本身没有独立表；进度只是一张
 * 「levelId → 最佳星级」的小 map，用 SP 存既避免一次 Migration，也便于整包导出/恢复。
 * 备份时通过 snapshot()/restore() 进出 BackupUseCase.Payload（见 P5 备份链路）。
 *
 * 语义：只记录最佳星级（刷高不刷低）；重复通关不覆盖更低的成绩。
 */
class DomainQuestStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Dto(val clears: List<ClearRecord> = emptyList())

    /** 读取全部通关记录（levelId → 最佳星级）。 */
    fun load(): Map<String, Int> {
        val raw = prefs.getString(KEY, null) ?: return emptyMap()
        return runCatching {
            json.decodeFromString<Dto>(raw).clears
                .filter { DomainQuestIdValid.check(it.levelId) && it.stars in 1..3 }
                .associate { it.levelId to it.stars }
        }.getOrDefault(emptyMap())
    }

    /** 关卡是否已通关（星级 > 0）。 */
    fun isCleared(levelId: String): Boolean = load().containsKey(levelId)

    /** 关卡最佳星级；未通关返回 0。 */
    fun bestStars(levelId: String): Int = load()[levelId] ?: 0

    /**
     * 记录通关；只在星级刷新纪录时写入。返回是否刷新了纪录（用于结算页提示）。
     * 注意：ClearRecord 的 init 会校验 stars ∈ [1,3]，非法值直接抛错由调用方 runCatching。
     */
    fun markCleared(levelId: String, stars: Int): Boolean {
        if (stars !in 1..3) return false
        val current = load().toMutableMap()
        if ((current[levelId] ?: 0) >= stars) return false
        current[levelId] = stars
        saveMap(current)
        return true
    }

    /** 清空所有闯关进度（设置页「清空进度」联动）。 */
    fun clear() { prefs.edit(commit = true) { remove(KEY) } }

    /** 导出用：当前全部通关记录的有序快照（按 levelId 稳定排序，便于 diff）。 */
    fun snapshot(): List<ClearRecord> = load().toSortedMap().map { ClearRecord(it.key, it.value) }

    /** 恢复用：整包覆盖（备份恢复是overwrite语义，不合并）。 */
    fun restore(records: List<ClearRecord>) {
        saveMap(records.filter { DomainQuestIdValid.check(it.levelId) && it.stars in 1..3 }
            .associate { it.levelId to it.stars })
    }

    private fun saveMap(map: Map<String, Int>) {
        prefs.edit(commit = true) {
            putString(KEY, json.encodeToString(Dto(map.map { ClearRecord(it.key, it.value) })))
        }
    }

    private companion object {
        const val PREFS = "moyun_domain_quest"
        const val KEY = "clears_v1"
    }
}

/** 关卡 id 合法性（D3-1 / D6-21 形式），避免脏数据进存档。 */
internal object DomainQuestIdValid {
    private val regex = Regex("[A-Z]\\d-\\d+")
    fun check(id: String): Boolean = regex.matches(id)
}
