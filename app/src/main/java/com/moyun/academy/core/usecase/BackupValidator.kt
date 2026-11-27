package com.moyun.academy.core.usecase

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 备份文件校验（P3 数据运维）。
 *
 * 为什么单独抽纯函数：导入是「拿别人的文件覆盖本地进度」的高风险操作，
 * 必须在写库前把版本、结构、规模校验清楚；抽出来才能在 JVM 单测里覆盖各种坏文件，
 * 不必依赖 Android/文件系统。
 */
object BackupValidator {

    const val SUPPORTED_VERSION = 1

    @Serializable
    data class RawPayload(
        val version: Int = 0,
        val exportedAt: Long = 0,
        val kps: List<RawKp> = emptyList(),
        val progress: List<RawProgress> = emptyList(),
        val pityCount: Int = 0,
        val battleCount: Int = 0,
        /** 排期快照（P5 新增）：旧备份没有这个字段，属正常兼容情形 */
        val srs: List<RawSrs> = emptyList(),
        /** 领域闯关通关记录（P8 新增）：旧备份没有属正常兼容情形 */
        val quests: List<RawQuest> = emptyList()
    )

    @Serializable
    data class RawQuest(val levelId: String = "", val stars: Int = 0)

    @Serializable
    data class RawKp(val kpId: String = "", val mastery: Float = 0f, val level: Int = 1)

    @Serializable
    data class RawProgress(val scholarId: String = "")

    @Serializable
    data class RawSrs(
        val cardId: String = "",
        val ease: Float = 2.5f,
        val intervalDays: Int = 0,
        val repetitions: Int = 0,
        val dueDate: Long = 0,
        val lapses: Int = 0
    )

    data class Summary(
        val version: Int,
        val exportedAt: Long,
        val kpCount: Int,
        val scholarCount: Int,
        /** 备份里带了多少张卡的复习排期（P5；旧备份为 0） */
        val srsCount: Int = 0,
        /** 备份里带了多少关的闯关记录（P8；旧备份为 0） */
        val questCount: Int = 0
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = false }

    /** 校验并返回摘要；失败信息直接可展示给用户。 */
    fun validate(text: String): Result<Summary> = runCatching {
        require(text.isNotBlank()) { "备份文件为空" }
        require(text.trimStart().startsWith("{")) { "不是有效的备份 JSON" }
        val raw = json.decodeFromString<RawPayload>(text)
        require(raw.version != 0) { "缺少版本号，可能不是本应用的备份" }
        require(raw.version <= SUPPORTED_VERSION) {
            "备份版本 ${raw.version} 高于当前支持的 $SUPPORTED_VERSION，请升级 App 后再导入"
        }
        require(raw.kps.isNotEmpty()) { "备份中没有知识点进度，文件可能已损坏" }
        require(raw.kps.all { it.kpId.isNotBlank() }) { "备份中存在空的 kpId，文件已损坏" }
        require(raw.kps.all { it.mastery.isFinite() && it.mastery in 0f..1f }) {
            "备份中存在非法掌握度（应在 0~1），已中止导入"
        }
        require(raw.exportedAt > 0) { "缺少导出时间，文件可能已损坏" }
        // 排期快照：卡 id 不能为空，ease 必须在合理区间（否则导入后会算错下次复习时间）
        require(raw.srs.all { it.cardId.isNotBlank() }) { "备份中存在空的卡 id，排期数据已损坏" }
        require(raw.srs.all { it.ease in 1.3f..3.0f }) { "备份中存在非法的 ease 值，已中止导入" }
        // 闯关记录（P8）：关卡 id 非空且星级 1~3；脏数据写库前拦下
        require(raw.quests.all { it.levelId.isNotBlank() }) { "备份中存在空的关卡 id，闯关数据已损坏" }
        require(raw.quests.all { it.stars in 1..3 }) { "备份中存在非法的关卡星级（应在 1~3），已中止导入" }
        Summary(
            version = raw.version,
            exportedAt = raw.exportedAt,
            kpCount = raw.kps.size,
            scholarCount = raw.progress.size,
            srsCount = raw.srs.size,
            questCount = raw.quests.size
        )
    }

    /** 导入前的兼容性提示：返回可读警告（不阻断），例如本地缺失部分知识点。 */
    fun compatibilityWarnings(summary: Summary, localKpIds: Set<String>, backupKpIds: Set<String>): List<String> {
        val missing = backupKpIds - localKpIds
        val warnings = mutableListOf<String>()
        if (missing.isNotEmpty()) {
            warnings += "有 ${missing.size} 个知识点在本地题库中不存在，将跳过（不影响其它进度）"
        }
        if (summary.exportedAt > System.currentTimeMillis()) {
            warnings += "备份导出时间晚于当前时间，请确认设备时间是否正确"
        }
        return warnings
    }
}
