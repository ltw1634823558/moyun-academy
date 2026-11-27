package com.moyun.academy.core.usecase

import android.content.Context
import android.net.Uri
import com.moyun.academy.core.data.DomainQuestStore
import com.moyun.academy.core.data.backup.BackupContainer
import com.moyun.academy.core.domain.DomainQuest.ClearRecord
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.room.entity.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 *  - 本地备份导出/导入（P1-16 / 第 29 节，Q7 不做云同步）：
 *  - 仅备份「玩家真实进度」：KP 掌握度/等级、名士养成、货币、各池保底、战斗记录、复习排期、
 *    闯关星级、**书院状态（P21：等级/经验/金币/体力）**；
 *    不备份 content_packages / KP 定义 / 卡片（由内容包重新导入），不备份任何 API key（脱敏）。
 *  - 两种落地方式：
 *    1) App 外部专属目录（默认，卸载即删，用于「手滑清空进度」的快速回滚）；
 *    2) **系统文件选择器（SAF，P5）**：导出到 Download/网盘、换机时拷走再从文件恢复——
 *       这是真正可迁移的路径，此前只有目录内自循环，换机等于没备份。
 *
 *  - **加密（P20 / 第 29 节）**：只有 (2) 会离开设备，所以只有它支持口令加密；
 *    (1) 留在 App 私有目录（其他应用无法读取），保持明文以便零摩擦回滚。
 *    读取方向按**文件头**识别是否加密，P5 时期的明文 `.json` 备份仍可直接恢复。
 */
class BackupUseCase(
    private val context: Context,
    private val learningDao: LearningDao,
    private val gameDao: GameDao,
    private val scholarDao: ScholarDao,
    private         val questStore: DomainQuestStore,
        private val academy: AcademyProgressUseCase,
        private val decks: DeckUseCase
) {
    @Serializable
    /**
     * 知识点进度。
     * P24：带上 [leafMilestoneAwarded]——不备这个标记，换机恢复后会把「已发过里程碑」的知识点
     * 重新当作未发放，下次答对再发一次（虽然只多 1 叶，但那是实打实的重复发钱）。
     * 默认 false，旧备份没有该字段时按未发放处理。
     */
    data class KpProgress(
        val kpId: String,
        val mastery: Float,
        val level: Int,
        val leafMilestoneAwarded: Boolean = false
    )

    /** SRS 排期快照（P5）：不备份排期的话，恢复后所有卡会立刻到期，等于把复习节奏重置。 */
    @Serializable
    data class SrsSnapshot(
        val cardId: String,
        val ease: Float,
        val intervalDays: Int,
        val repetitions: Int,
        val dueDate: Long,
        val lapses: Int
    )

    @Serializable
    data class Payload(
        val version: Int = 1,
        val exportedAt: Long,
        val kps: List<KpProgress>,
        val progress: List<ScholarProgressEntity>,
        val currency: CurrencyEntity?,
        val pity: List<PityCounterEntity>,
        val battles: List<BattleLogEntity>,
        /** 排期快照：旧备份没有这个字段 → 空列表 → 导入时不改动本地排期（向后兼容） */
        val srs: List<SrsSnapshot> = emptyList(),
        /** 领域闯关通关记录（P8）：旧备份没有 → 空列表 → 导入时不动本地闯关进度（向后兼容） */
        val quests: List<ClearRecord> = emptyList(),
        /**
         * P21：书院状态（等级/经验/金币/体力）。
         * 旧备份没有 → null → 保留本地状态（向后兼容）；恢复时会钳制脏值并重算等级。
         */
        val playerState: PlayerStateEntity? = null,
        /**
         * P22：自选卡组。旧备份没有 → null → **保留本地卡组**（不是清空）：
         * 用户拿一份 P19 的旧备份恢复进度，不该顺手把他后来攒的卡组删掉。
         */
        val decks: List<DeckUseCase.DeckSnapshot>? = null,
        /**
         * P31：养成道具（经验书/玉樱）。旧备份没有 → null → 保留本地道具（向后兼容）。
         * 新备份恒携带（哪怕为空列表，恢复即以备份为准）。
         */
        val items: List<PlayerItemEntity>? = null
    )

    /** SAF 导出结果：给用户「已写到哪、多大、是否加密」的确定反馈。 */
    data class ExportResult(val fileName: String, val bytes: Int, val encrypted: Boolean = false)

    /** 从文件恢复前的预检结果：摘要 + 兼容性警告 + 本地缺失的知识点数 + 是否加密备份。 */
    data class ImportPreview(
        val summary: BackupValidator.Summary,
        val warnings: List<String>,
        val missingKps: Int,
        val encrypted: Boolean = false
    )
    private fun dir(): File {
        val d = File(context.getExternalFilesDir(null), "backup")
        if (!d.exists()) d.mkdirs()
        return d
    }

    // ---------------- 导出 ----------------

    private suspend fun buildPayload(): Payload = Payload(
        exportedAt = System.currentTimeMillis(),
        kps = learningDao.allKps().map {
            KpProgress(it.kpId, it.mastery, it.currentLevel, it.leafMilestoneAwarded)
        },
        progress = scholarDao.observeProgressOnce(),
        currency = gameDao.currency(),
        pity = scholarDao.allPityOnce(),
        battles = gameDao.observeBattleLogsOnce(),
        srs = learningDao.allSrs().map {
            SrsSnapshot(it.cardId, it.ease, it.intervalDays, it.repetitions, it.dueDate, it.lapses)
        },
        quests = questStore.snapshot(),
        playerState = gameDao.playerState(),
        decks = decks.snapshot(),
        items = gameDao.itemsOnce()
    )

    /** 导出到 App 专属目录（快速回滚用；明文，因为该目录其他应用读不到）。 */
    suspend fun export(): Result<File> = runCatching {
        val payload = buildPayload()
        val file = File(dir(), "moyun-backup-${payload.exportedAt}.json")
        file.writeText(json.encodeToString(payload), Charsets.UTF_8)
        file
    }

    /**
     * 导出到用户选择的位置（Download/网盘/微信文件传输助手等），换机迁移用。
     *
     * [password] 非空 → 写成 [BackupContainer] 加密容器（P20）；为空 → 沿用 P0~P19 的明文 JSON。
     * 派生 200k 次 PBKDF2 属于 CPU 密集操作，放 IO 线程，避免导出时界面卡住。
     */
    suspend fun exportTo(uri: Uri, fileName: String, password: String? = null): Result<ExportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildPayload()
                val text = json.encodeToString(payload)
                val bytes = BackupContainer.encode(text, password)
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: error("无法写入所选位置（请换一个目录再试）")
                stream.use {
                    it.write(bytes)
                    it.flush()
                }
                ExportResult(fileName, bytes.size, encrypted = bytes.isNotEmpty() && BackupContainer.isEncrypted(bytes))
            }
        }

    // ---------------- 导入 ----------------

    /** 导入结果：恢复了多少名士、知识点、排期，跳过了多少知识点（缺失题库）与警告。 */
    data class ImportOutcome(
        val scholars: Int,
        val restoredKps: Int,
        val restoredSrs: Int,
        val restoredQuests: Int,
        val skippedKps: Int,
        val warnings: List<String>,
        /** P22：实际恢复的卡组数（旧备份 / 无卡组时为 0，界面据此决定是否提这一句） */
        val restoredDecks: Int = 0
    )

    suspend fun import(file: File, password: String? = null): Result<ImportOutcome> = runCatching {
        require(file.exists()) { "备份文件不存在" }
        importText(BackupContainer.decode(file.readBytes(), password))
    }

    /** 从用户选择的文件恢复（SAF）。加密备份需要 [password]。 */
    suspend fun importFrom(uri: Uri, password: String? = null): Result<ImportOutcome> =
        withContext(Dispatchers.IO) {
            runCatching { importText(decode(uri, password)) }
        }

    /**
     * 这个文件是不是加密备份（只读文件头，不需要口令）。
     *
     * 恢复流程要用它决定「先弹口令框」还是「直接预检」；读失败（文件被删）按 false 处理，
     * 真正的错误留给随后的 [previewImport] 报给用户，避免这里吞掉原因。
     */
    fun isEncryptedFile(uri: Uri): Boolean = runCatching {
        BackupContainer.isEncrypted(readBytes(uri))
    }.getOrDefault(false)

    /** 导入前预检（不写库）：设置页选完文件先给摘要，用户确认后才覆盖本地进度。 */
    suspend fun previewImport(uri: Uri, password: String? = null): Result<ImportPreview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = readBytes(uri)
                val text = BackupContainer.decode(bytes, password)
                val summary = BackupValidator.validate(text).getOrElse { error(it.message ?: "校验失败") }
                val payload = json.decodeFromString<Payload>(text)
                val localIds = learningDao.allKps().map { it.kpId }.toSet()
                val backupKpIds = payload.kps.map { it.kpId }.toSet()
                ImportPreview(
                    summary = summary,
                    warnings = BackupValidator.compatibilityWarnings(summary, localIds, backupKpIds),
                    missingKps = (backupKpIds - localIds).size,
                    encrypted = BackupContainer.isEncrypted(bytes)
                )
            }
        }

    /** 导入前预检（旧接口，保留给单测与「恢复最新备份」路径）。 */
    suspend fun inspect(file: File): Result<BackupValidator.Summary> = runCatching {
        require(file.exists()) { "备份文件不存在" }
        BackupValidator.validate(file.readText(Charsets.UTF_8)).getOrElse { error(it.message ?: "校验失败") }
    }

    private suspend fun importText(text: String): ImportOutcome {
        // 先校验再写库：坏文件绝不允许半途覆盖进度
        val summary = BackupValidator.validate(text).getOrElse { error("备份校验失败：${it.message}") }
        val payload = json.decodeFromString<Payload>(text)

        val localIds = learningDao.allKps().map { it.kpId }.toSet()
        val warnings = BackupValidator.compatibilityWarnings(
            summary = summary,
            localKpIds = localIds,
            backupKpIds = payload.kps.map { it.kpId }.toSet()
        )

        // 只更新已存在 KP 的进度（不新增内容，防脏数据）
        val restorable = payload.kps.filter { it.kpId in localIds }
        restorable.forEach {
            learningDao.updateKpProgress(it.kpId, it.mastery, it.level)
            // P24：里程碑标记跟着掌握度一起恢复，否则会重复发叶（每点 1 叶）
            if (it.leafMilestoneAwarded) learningDao.markLeafMilestone(it.kpId)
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

        scholarDao.upsertProgress(payload.progress)
        payload.currency?.let { c ->
            // P24：P23 及更早的备份里 `leaf` 必然是 0（那之前金叶子零产出零消耗）。
            // 原样恢复会让用户回到「没有十连能力」的状态——与迁移里给存量账号补开服礼同理，
            // 这里也补足；备份里真有叶子的（P24 之后导出）照原样恢复，不做任何"上浮"。
            gameDao.upsertCurrency(restoreCurrency(c))
        }
        payload.pity.forEach { scholarDao.upsertPity(it) }
        payload.battles.forEach { gameDao.upsertBattleLog(it) }

        // 闯关记录（P8）：合并语义——只补本地没有、或备份星级更高的关卡，
        // 不抹掉备份之后本地新通关的关卡（与其余数据的「合并覆盖」保持一致）。
        val localQuests = questStore.load().toMutableMap()
        var restoredQuests = 0
        payload.quests.forEach { q ->
            val local = localQuests[q.levelId] ?: 0
            if (q.stars > local) {
                localQuests[q.levelId] = q.stars
                restoredQuests++
            }
        }
        if (restoredQuests > 0) questStore.restore(localQuests.map { ClearRecord(it.key, it.value) })

        // P21：书院状态（等级/经验/金币/体力）。旧备份无此字段 → 保留本地，不清零用户的书院进度。
        payload.playerState?.let { academy.restore(it) }

        // P22：卡组。旧备份无此字段 → 保留本地（恢复旧备份不该删掉后来攒的组）。
        // restore 内部会丢掉内容包里已不存在的 KP，并截断到数量/选点上限。
        val restoredDecks = payload.decks?.let { decks.restore(it) } ?: 0

        // P31：养成道具（经验书/玉樱）。旧备份无此字段 → 保留本地；新备份以备份为准整体替换。
        payload.items?.let { rows ->
            gameDao.clearItems()
            if (rows.isNotEmpty()) gameDao.upsertItems(rows)
        }

        return ImportOutcome(
            scholars = payload.progress.size,
            restoredKps = restorable.size,
            restoredSrs = restoredSrs,
            restoredQuests = restoredQuests,
            skippedKps = payload.kps.size - restorable.size,
            warnings = warnings,
            restoredDecks = restoredDecks
        )
    }

    fun listBackups(): List<File> =
        dir().listFiles { f -> f.name.startsWith("moyun-backup-") && f.extension == "json" }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    // ---------------- SAF 读写 ----------------

    /** 读原始字节（不判断明文/加密）：加密容器不是文本，不能先按 UTF-8 解码。 */
    private fun readBytes(uri: Uri): ByteArray {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("无法读取所选文件（可能已被移动或删除）")
        // 备份本体很小（626 KP 约一两百 KB），超过 8MB 基本可以确定选错了文件
        require(bytes.size <= MAX_BACKUP_BYTES) {
            "文件超过 ${MAX_BACKUP_BYTES / 1024 / 1024}MB，不像是备份文件，已中止"
        }
        return bytes
    }

    /** 字节 → 备份文本（加密容器按口令解密）。 */
    private fun decode(uri: Uri, password: String?): String =
        BackupContainer.decode(readBytes(uri), password)

    companion object {
        const val MAX_BACKUP_BYTES = 8 * 1024 * 1024

        /**
         * P24：恢复货币时给「零金叶子的旧备份」补开服礼。
         *
         * P23 及更早导出备份时，金叶子是零产出零消耗的死字段，文件里 `leaf` 恒为 0。
         * 原样恢复等于把用户按回「没有十连能力」的旧状态——与 `MIGRATION_3_4` 给存量账号
         * 补 10 叶是同一件事。已经有叶子的备份一律原样恢复，不做任何"上浮"。
         */
        fun restoreCurrency(c: CurrencyEntity): CurrencyEntity =
            if (c.leaf <= 0) c.copy(leaf = com.moyun.academy.core.domain.LeafEconomy.WELCOME_GRANT) else c

        /**
         * 备份 JSON 的序列化配置。
         *
         * `encodeDefaults = true` 是必须的：kotlinx.serialization 默认**不输出默认值**，
         * 而 `Payload.version` 的默认值是 1 —— 于是导出的文件里根本没有 "version" 字段，
         * 自己的校验器又会以「缺少版本号」拒绝它：导出的备份自己都恢复不了（P5 真机验证抓到的真 bug）。
         */
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    }
}
