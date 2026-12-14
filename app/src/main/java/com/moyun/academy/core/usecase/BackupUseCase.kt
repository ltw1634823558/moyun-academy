package com.moyun.academy.core.usecase

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.moyun.academy.core.data.room.MoyunDatabase
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import com.moyun.academy.core.data.backup.BackupArchive
import com.moyun.academy.core.data.room.entity.CardEntity
import java.security.MessageDigest
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.backup.BackupContainer
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.ManualWrongEntity
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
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
    private val decks: DeckUseCase,
    private val database: MoyunDatabase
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
    data class ManualWrongSnapshot(val cardId: String, val addedAt: Long? = null)

    @Serializable
    data class Payload(
        /** 裁剪后的备份格式版本；旧备份为 1，字段更多但可忽略。 */
        val version: Int = 3,
        val contentVersions: Map<String, Int> = emptyMap(),
        val cardOwners: Map<String, String> = emptyMap(),
        val archives: List<CardEntity> = emptyList(),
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
        val fingerprint: String,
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

    internal suspend fun buildPayload(now: Long): Payload = database.withTransaction { snapshot(now) }

    private suspend fun snapshot(now: Long, stream: Boolean = false): Payload {
        val archives = gameDao.archivedCards()
        return Payload(
            version = if (stream) 4 else 3,
            archives = archives,
            contentVersions = learningDao.allContentPackages().associate { it.packageId to it.contentVersion },
            cardOwners = learningDao.cardKpRows().associate { it.cardId to it.kpId } + archives.associate { it.cardId to it.kpId },
            exportedAt = now,
            kps = learningDao.allKps().map { KpProgress(it.kpId, it.mastery, it.currentLevel) },
            srs = learningDao.allSrs().map {
                SrsSnapshot(it.cardId, it.ease, it.intervalDays, it.repetitions, it.dueDate, it.lapses)
            },
            answers = if (stream) emptyList() else gameDao.allAnswersOnce().map {
                AnswerSnapshot(it.battleId, it.cardId, it.correct, it.costMs, it.grade, it.answeredAt)
            },
            decks = decks.snapshot(),
            manualWrong = learningDao.manualWrongRows().map { ManualWrongSnapshot(it.cardId, it.addedAt) }
        )
    }

    private suspend fun writeArchive(stream: OutputStream) = database.withTransaction {
        var after = 0L
        BackupArchive.write(stream, snapshot(System.currentTimeMillis(), true), gameDao.answerCount()) {
            val rows = gameDao.page(after, BackupArchive.PAGE)
            after = rows.lastOrNull()?.id ?: after
            rows.map { AnswerSnapshot(it.battleId, it.cardId, it.correct, it.costMs, it.grade, it.answeredAt) }
        }
    }

    internal suspend fun exportFile(file: File) = withContext(Dispatchers.IO) {
        file.outputStream().use { writeArchive(it) }
    }

    suspend fun export(): Result<File> = runCatching {
        val file = File(dir(), "moyun-backup-${System.currentTimeMillis()}.moyun")
        exportFile(file)
        file
    }

    /** 先在缓存中完成一致快照，外部文件提供者不会长期占用数据库写锁。 */
    suspend fun exportTo(uri: Uri, fileName: String, password: String? = null): Result<ExportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val temp = File.createTempFile("export-", ".tmp", context.cacheDir)
                try {
                    if (password.isNullOrEmpty()) exportFile(temp)
                    else temp.writeBytes(encode(buildPayload(System.currentTimeMillis()), password))
                    val target = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error("无法写入所选位置")
                    val bytes = target.use { output -> temp.inputStream().use { it.copyTo(output) } }
                    check(bytes == temp.length()) { "文件写入不完整" }
                    ExportResult(fileName, bytes.toInt(), !password.isNullOrEmpty())
                } finally {
                    temp.delete()
                }
            }
        }

    suspend fun import(file: File, password: String? = null): Result<ImportOutcome> =
        withContext(Dispatchers.IO) {
            runCatching { file.inputStream().use { restore(it, null, password) } }
        }

    private fun open(uri: Uri): InputStream = context.contentResolver.openInputStream(uri)
        ?: error("无法读取所选文件")

    suspend fun importFrom(uri: Uri, fingerprint: String, password: String? = null): Result<ImportOutcome> =
        withContext(Dispatchers.IO) {
            runCatching { open(uri).use { restore(it, fingerprint, password) } }
        }

    suspend fun previewImport(uri: Uri, password: String? = null): Result<ImportPreview> =
        withContext(Dispatchers.IO) {
            runCatching { open(uri).use { inspect(it, password, false).first } }
        }

    internal suspend fun previewFile(file: File): ImportPreview =
        file.inputStream().use { inspect(it, null, false).first }

    internal suspend fun restore(stream: InputStream, expected: String?, password: String?): ImportOutcome =
        decks.exclusive {
            database.withTransaction {
                val (preview, outcome) = inspect(stream, password, true)
                require(expected == null || expected == preview.fingerprint) { "备份已变更，请重新选择并预览" }
                gameDao.invalidateDraft()
                requireNotNull(outcome)
            }
        }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private suspend fun inspect(
        stream: InputStream, password: String?, write: Boolean
    ): Pair<ImportPreview, ImportOutcome?> {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = DigestInputStream(stream, digest).buffered()
        input.mark(2)
        val compressed = input.read() == 31 && input.read() == 139
        input.reset()
        var encrypted = false
        var count = 0
        var added = 0
        var skipped = 0
        var outcome: ImportOutcome? = null
        lateinit var plan: RestorePlan
        val localDeckCount = decks.snapshot().size
        if (compressed) {
            lateinit var eligible: Set<String>
            BackupArchive.read(input, { header, total ->
                plan = prepare(header)
                val owners = ownersFor(header)
                eligible = header.cardOwners.filter { (id, kp) -> owners[id] == kp }.keys
                if (write) outcome = applyPlan(plan)
                count = total
            }, { rows ->
                for (a in rows) {
                    BackupValidation.validateAnswer(a)
                    if (a.cardId !in eligible) skipped++
                    else if (write && gameDao.mergeAnswer(a.battleId, a.cardId, a.correct, a.costMs, a.grade, a.answeredAt) != -1L) added++
                }
            })
            outcome = outcome?.copy(restoredAnswers = added)
        } else {
            input.mark(16)
            val prefix = ByteArray(8)
            java.io.DataInputStream(input).readFully(prefix)
            input.reset()
            encrypted = BackupContainer.isEncrypted(prefix)
            val payload = if (encrypted) {
                json.decodeFromString<Payload>(BackupContainer.decode(boundedRead(input), password))
            } else {
                json.decodeFromStream<Payload>(input)
            }
            plan = prepare(payload)
            count = plan.payload.answers.size
            if (write) outcome = applyPlan(plan)
        }
        val payload = plan.payload
        val preview = ImportPreview(
            fingerprint = digest.digest().joinToString("") { "%02x".format(it) },
            exportedAt = payload.exportedAt, kpCount = payload.kps.size - plan.skippedKps,
            srsCount = payload.srs.size, answerCount = count - skipped, deckCount = payload.decks?.size ?: 0,
            localDeckCount = localDeckCount, encrypted = encrypted,
            warnings = plan.warnings + if (skipped > 0) listOf("另有 $skipped 条作答无法匹配，已跳过") else emptyList()
        )
        return preview to outcome
    }

    private suspend fun ownersFor(payload: Payload): Map<String, String> {
        val owners = learningDao.cardKpRows().associate { it.cardId to it.kpId }.toMutableMap()
        for (row in gameDao.archivedCards()) owners[row.cardId] = row.kpId
        for (row in payload.archives) {
            require(row.status == 3 && row.cardId.isNotBlank() && payload.cardOwners[row.cardId] == row.kpId) {
                "归档题目身份无效"
            }
            val existing = learningDao.card(row.cardId)
            require(existing == null || (existing.status == 3 && existing.kpId == row.kpId && existing.question == row.question)) {
                "归档题目与本机冲突"
            }
            owners[row.cardId] = row.kpId
        }
        return owners
    }

    @Serializable
    private data class Catalog(val owners: Map<String, String>, val mappings: Map<String, Map<String, String>>)

    private suspend fun prepare(payload: Payload): RestorePlan {
        require(payload.version >= 3 || payload.archives.isEmpty()) { "旧版不支持归档题" }
        val owners = ownersFor(payload)
        val localIds = learningDao.allKps().map { it.kpId }.toSet()
        if (payload.version >= 3) {
            require(payload.cardOwners.isNotEmpty() || payload.srs.isEmpty()) { "备份缺少题目身份信息" }
            return BackupValidation.plan(payload, owners, localIds)
        }
        val catalog = context.assets.open("config/legacy_catalog.json").bufferedReader().use {
            json.decodeFromString<Catalog>(it.readText())
        }
        val ids = payload.srs.map { it.cardId }.sorted().joinToString("\n")
        val key = MessageDigest.getInstance("SHA-256").digest(ids.encodeToByteArray()).joinToString("") { "%02x".format(it) }
        val remap = catalog.mappings[key]
        // 旧档只能使用历史目录声明的标识。无匹配时保留知识点，预览明确提示。
        val compatible = owners.filter { (id, kp) -> catalog.owners[id] == kp }
        return BackupValidation.plan(payload, compatible, localIds, remap.orEmpty(), remap != null)
    }

    internal suspend fun importText(text: String): ImportOutcome = decks.exclusive {
        database.withTransaction {
            val result = applyPlan(prepare(json.decodeFromString<Payload>(text)))
            gameDao.invalidateDraft()
            result
        }
    }

    private suspend fun applyPlan(plan: RestorePlan): ImportOutcome {
        val payload = plan.payload
        val localIds = plan.localIds
        val warnings = plan.warnings
        gameDao.addArchive(payload.archives)
        // 只更新已存在 KP 的进度（不新增内容，防脏数据）
        val restorable = payload.kps.filter { it.kpId in localIds }
        restorable.forEach {
            learningDao.updateKpProgress(it.kpId, it.mastery, it.level)
        }

        // 排期恢复：只写本地确实存在的卡，避免产生孤儿 SRS 行
        val restoredSrs = payload.srs.size
        learningDao.upsertSrsStates(payload.srs.map {
            SrsStateEntity(it.cardId, it.ease, it.intervalDays, it.repetitions, it.dueDate, it.lapses)
        })

        val added = payload.answers.count { a ->
            gameDao.mergeAnswer(a.battleId, a.cardId, a.correct, a.costMs, a.grade, a.answeredAt) != -1L
        }
        val duplicateAnswers = payload.answers.size - added
        val finalWarnings = if (duplicateAnswers > 0) {
            warnings + "${duplicateAnswers} 条作答记录本机已存在，已跳过（避免统计翻倍）"
        } else {
            warnings
        }

        // 卡组：旧备份无此字段 → 保留本地（恢复旧备份不该删掉后来攒的组）
        val restoredDecks = payload.decks?.let { decks.restoreLocked(it) } ?: 0

        // 手动错题本：null（旧备份）→ 保留本地；否则按本机存在的卡合并写入。
        val restoredManualWrong = payload.manualWrong.orEmpty()
        val now = System.currentTimeMillis()
        restoredManualWrong.forEachIndexed { index, row ->
            learningDao.addManualWrong(ManualWrongEntity(row.cardId, row.addedAt ?: now - index))
        }

        return ImportOutcome(
            restoredKps = restorable.size,
            restoredSrs = restoredSrs,
            restoredAnswers = added,
            restoredDecks = restoredDecks,
            restoredManualWrong = restoredManualWrong.size,
            skippedKps = payload.kps.size - restorable.size,
            warnings = finalWarnings
        )
    }

    fun listBackups(): List<File> =
        dir().listFiles { it.name.startsWith("moyun-backup-") && it.extension in setOf("json", "moyun") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    companion object {
        const val MAX_BACKUP_BYTES = 32 * 1024 * 1024
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        internal fun encode(payload: Payload, password: String?): ByteArray {
            val bytes = BackupContainer.encode(json.encodeToString(payload), password)
            require(bytes.size <= MAX_BACKUP_BYTES) { "备份超过 32 MiB，未写入文件" }
            return bytes
        }

        internal fun boundedRead(input: InputStream, limit: Int = MAX_BACKUP_BYTES): ByteArray {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf, 0, minOf(buf.size, limit - out.size() + 1))
                if (n < 0) return out.toByteArray()
                require(out.size() + n <= limit) { "所选文件超过备份大小限制" }
                out.write(buf, 0, n)
            }
        }
    }
}
