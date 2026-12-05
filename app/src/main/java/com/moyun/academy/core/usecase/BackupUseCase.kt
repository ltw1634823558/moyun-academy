package com.moyun.academy.core.usecase

import android.content.Context
import android.net.Uri
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.backup.BackupContainer
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.BattleAnswerEntity
import com.moyun.academy.core.data.room.entity.ManualWrongEntity
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 备份导出 / 恢复（J1 数据备份，裁剪后）。
 *
 * 备份内容只含学习数据：
 *  - 知识点掌握度与当前等级；
 *  - SRS 复习排期（不备这个的话，恢复后所有卡会立刻到期，等于把复习节奏重置）；
 *  - 逐题作答记录（诊断/台账/曲线的数据源）；
 *  - 自选卡组。
 *
 * 已移除：名士养成、货币、保底、道具、书院状态、闯关星级、AI 配置（随游戏层删除）。
 * 旧备份里这些字段会被 `ignoreUnknownKeys` 忽略，学习数据照常恢复。
 *
 * 保留两条路径：App 私有目录（快速回滚）+ 系统文件选择器（换机带走）。
 * 保留加密容器（[BackupContainer]），口令派生 200k 次 PBKDF2 放 IO 线程。
 */
class BackupUseCase(
    private val context: Context,
    private val learningDao: LearningDao,
    private val gameDao: GameDao,
    private val decks: DeckUseCase
) {
    /** 知识点进度。 */
    @Serializable
    data class KpProgress(
        val kpId: String,
        val mastery: Float,
        val level: Int
    )

    /** SRS 排期快照。 */
    @Serializable
    data class SrsSnapshot(
        val cardId: String,
        val ease: Float,
        val intervalDays: Int,
        val repetitions: Int,
        val dueDate: Long,
        val lapses: Int
    )

    /** 单条作答记录。 */
    @Serializable
    data class AnswerSnapshot(
        val battleId: String,
        val cardId: String,
        val correct: Boolean,
        val costMs: Long,
        val grade: Int,
        val answeredAt: Long
    )

    /** v10 手动错题本：用户显式钉住的卡（不是 lapses>0 的派生项，丢了无法重建）。 */
    @Serializable
    data class ManualWrongSnapshot(val cardId: String)

    @Serializable
    data class Payload(
        /** 裁剪后的备份格式版本；旧备份为 1，字段更多但可忽略。 */
        val version: Int = 2,
        val exportedAt: Long,
        val kps: List<KpProgress>,
        val srs: List<SrsSnapshot> = emptyList(),
        val answers: List<AnswerSnapshot> = emptyList(),
        val decks: List<DeckUseCase.DeckSnapshot>? = null,
        /** null = 旧备份没这个字段：保留本机的手动错题本，不做增删。 */
        val manualWrong: List<ManualWrongSnapshot>? = null
    )

    /** SAF 导出结果。 */
    data class ExportResult(val fileName: String, val bytes: Int, val encrypted: Boolean = false)

    /** 恢复前的预检结果。 */
    data class ImportPreview(
        val exportedAt: Long,
        val kpCount: Int,
        val srsCount: Int,
        val answerCount: Int,
        val deckCount: Int,
        /** 本机现有的卡组数：备份里带卡组时恢复是整体替换，确认框要据此提醒会丢哪些。 */
        val localDeckCount: Int = 0,
        val warnings: List<String> = emptyList(),
        val encrypted: Boolean = false
    )

    /** 恢复结果。 */
    data class ImportOutcome(
        val restoredKps: Int,
        val restoredSrs: Int,
        val restoredAnswers: Int,
        val restoredDecks: Int,
        val restoredManualWrong: Int = 0,
        val skippedKps: Int,
        val warnings: List<String>
    )

    private fun dir(): File {
        val d = File(context.getExternalFilesDir(null), "backup")
        if (!d.exists()) d.mkdirs()
        return d
    }

    // ---------------- 导出 ----------------

    private suspend fun buildPayload(now: Long): Payload = Payload(
        exportedAt = now,
        kps = learningDao.allKps().map { KpProgress(it.kpId, it.mastery, it.currentLevel) },
        srs = learningDao.allSrs().map {
            SrsSnapshot(it.cardId, it.ease, it.intervalDays, it.repetitions, it.dueDate, it.lapses)
        },
        answers = gameDao.allAnswersOnce().map {
            AnswerSnapshot(it.battleId, it.cardId, it.correct, it.costMs, it.grade, it.answeredAt)
        },
        decks = decks.snapshot(),
        manualWrong = learningDao.manualWrongIds().map { ManualWrongSnapshot(it) }
    )

    /** 导出到 App 专属目录（快速回滚用；明文，该目录其他应用读不到）。 */
    suspend fun export(): Result<File> = runCatching {
        val payload = buildPayload(System.currentTimeMillis())
        val file = File(dir(), "moyun-backup-${payload.exportedAt}.json")
        file.writeText(json.encodeToString(payload), Charsets.UTF_8)
        file
    }

    /**
     * 导出到用户选择的位置（Download/网盘），换机迁移用。
     * [password] 非空 → 写成 [BackupContainer] 加密容器；为空 → 明文 JSON。
     */
    suspend fun exportTo(uri: Uri, fileName: String, password: String? = null): Result<ExportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildPayload(System.currentTimeMillis())
                val text = json.encodeToString(payload)
                val bytes = BackupContainer.encode(text, password)
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: error("无法写入所选位置（请换一个目录再试）")
                stream.use {
                    it.write(bytes)
                    it.flush()
                }
                ExportResult(
                    fileName = fileName,
                    bytes = bytes.size,
                    encrypted = bytes.isNotEmpty() && BackupContainer.isEncrypted(bytes)
                )
            }
        }

    // ---------------- 导入 ----------------

    /** 从私有目录的备份文件恢复。 */
    suspend fun import(file: File, password: String? = null): Result<ImportOutcome> = runCatching {
        require(file.exists()) { "备份文件不存在" }
        importText(BackupContainer.decode(file.readBytes(), password))
    }

    /** 从用户选择的文件恢复（SAF）。 */
    suspend fun importFrom(uri: Uri, password: String? = null): Result<ImportOutcome> =
        withContext(Dispatchers.IO) {
            runCatching { importText(decode(uri, password)) }
        }

    /** 这个文件是不是加密备份（只读文件头，不需要口令）。 */
    fun isEncryptedFile(uri: Uri): Boolean = runCatching {
        BackupContainer.isEncrypted(readBytes(uri))
    }.getOrDefault(false)

    /** 导入前预检（不写库）：先给摘要，用户确认后才覆盖本地进度。 */
    suspend fun previewImport(uri: Uri, password: String? = null): Result<ImportPreview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = readBytes(uri)
                val text = BackupContainer.decode(bytes, password)
                val payload = json.decodeFromString<Payload>(text)
                val localIds = learningDao.allKps().map { it.kpId }.toSet()
                val backupIds = payload.kps.map { it.kpId }.toSet()
                ImportPreview(
                    exportedAt = payload.exportedAt,
                    kpCount = payload.kps.size,
                    srsCount = payload.srs.size,
                    answerCount = payload.answers.size,
                    deckCount = payload.decks?.size ?: 0,
                    localDeckCount = decks.snapshot().size,
                    warnings = buildList {
                        if (payload.version > 2) add("备份由更新版本导出，多余字段会被忽略")
                        if ((backupIds - localIds).isNotEmpty()) {
                            add("有 ${(backupIds - localIds).size} 个知识点在本机不存在，会被跳过")
                        }
                        if (payload.srs.isEmpty()) add("备份里没有复习排期，恢复后卡会立刻到期")
                    },
                    encrypted = BackupContainer.isEncrypted(bytes)
                )
            }
        }

    private suspend fun importText(text: String): ImportOutcome {
        val payload = json.decodeFromString<Payload>(text)
        val localIds = learningDao.allKps().map { it.kpId }.toSet()
        val backupIds = payload.kps.map { it.kpId }.toSet()
        val warnings = buildList {
            if ((backupIds - localIds).isNotEmpty()) {
                add("${(backupIds - localIds).size} 个知识点本机不存在，已跳过")
            }
        }

        // 只更新已存在 KP 的进度（不新增内容，防脏数据）
        val restorable = payload.kps.filter { it.kpId in localIds }
        restorable.forEach {
            learningDao.updateKpProgress(it.kpId, it.mastery, it.level)
        }

        // 排期恢复：只写本地确实存在的卡，避免产生孤儿 SRS 行
        var restoredSrs = 0
        payload.srs.forEach { s ->
            if (learningDao.card(s.cardId) != null) {
                learningDao.upsertSrs(
                    SrsStateEntity(
                        cardId = s.cardId,
                        ease = s.ease,
                        intervalDays = s.intervalDays,
                        repetitions = s.repetitions,
                        dueDate = s.dueDate,
                        lapses = s.lapses
                    )
                )
                restoredSrs++
            }
        }

        // 作答记录：合并语义（不删除备份之后新增的本地记录）。
        // 必须先去重：同一份备份恢复两次，或「导出 → 继续学 → 再恢复」时，备份里的历史本就
        // 已在本机；battle_answers 主键是自增 id，重复插入不会冲突，会把统计/诊断/台账翻倍。
        val existingAnswerKeys = gameDao.allAnswersOnce()
            .map { answerKey(it.battleId, it.cardId, it.answeredAt) }
            .toSet()
        val freshAnswers = payload.answers.filter {
            answerKey(it.battleId, it.cardId, it.answeredAt) !in existingAnswerKeys
        }
        if (freshAnswers.isNotEmpty()) {
            gameDao.upsertAnswers(
                freshAnswers.map {
                    BattleAnswerEntity(
                        id = 0,
                        battleId = it.battleId,
                        cardId = it.cardId,
                        correct = it.correct,
                        costMs = it.costMs,
                        grade = it.grade,
                        answeredAt = it.answeredAt
                    )
                }
            )
        }
        val duplicateAnswers = payload.answers.size - freshAnswers.size
        val finalWarnings = if (duplicateAnswers > 0) {
            warnings + "${duplicateAnswers} 条作答记录本机已存在，已跳过（避免统计翻倍）"
        } else {
            warnings
        }

        // 卡组：旧备份无此字段 → 保留本地（恢复旧备份不该删掉后来攒的组）
        val restoredDecks = payload.decks?.let { decks.restore(it) } ?: 0

        // 手动错题本：null（旧备份）→ 保留本地；否则按本机存在的卡合并写入。
        // addedAt 递减，让恢复后的列表顺序与备份一致（错题本按 addedAt DESC 排序）。
        val restoredManualWrong = payload.manualWrong?.let { list ->
            val ids = list.map { it.cardId }
                .filter { it.isNotBlank() && learningDao.card(it) != null }
                .distinct()
            val now = System.currentTimeMillis()
            ids.forEachIndexed { index, cardId ->
                learningDao.addManualWrong(ManualWrongEntity(cardId, now - index.toLong()))
            }
            ids.size
        } ?: 0

        return ImportOutcome(
            restoredKps = restorable.size,
            restoredSrs = restoredSrs,
            restoredAnswers = freshAnswers.size,
            restoredDecks = restoredDecks,
            restoredManualWrong = restoredManualWrong,
            skippedKps = payload.kps.size - restorable.size,
            warnings = finalWarnings
        )
    }

    /** 作答记录的去重键：会话 + 卡 + 作答时刻（同一场里同一张卡只会答一次）。 */
    private fun answerKey(battleId: String, cardId: String, answeredAt: Long): String =
        battleId + "\u0000" + cardId + "\u0000" + answeredAt

    fun listBackups(): List<File> =
        dir().listFiles { f -> f.name.startsWith("moyun-backup-") && f.extension == "json" }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    // ---------------- SAF 读写 ----------------

    /** 读原始字节（不判断明文/加密）：加密容器不是文本，不能先按 UTF-8 解码。 */
    private fun readBytes(uri: Uri): ByteArray {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("无法读取所选文件（可能已被移动或删除）")
        require(bytes.size <= MAX_BACKUP_BYTES) {
            "文件超过 ${MAX_BACKUP_BYTES / 1024 / 1024}MB，不像是备份文件，已中止"
        }
        return bytes
    }

    private fun decode(uri: Uri, password: String?): String =
        BackupContainer.decode(readBytes(uri), password)

    companion object {
        const val MAX_BACKUP_BYTES = 8 * 1024 * 1024

        /**
         * 备份 JSON 的序列化配置。
         *
         * `encodeDefaults = true` 是必须的：kotlinx.serialization 默认**不输出默认值**，
         * 而 `Payload.version` 的默认值是 1 —— 于是导出的文件里根本没有 "version" 字段，
         * 自己的校验器又会以「缺少版本号」拒绝它：导出的备份自己都恢复不了（P5 真机抓到的真 bug）。
         */
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    }
}
