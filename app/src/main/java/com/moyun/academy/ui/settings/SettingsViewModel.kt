package com.moyun.academy.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.ai.AiConfig
import com.moyun.academy.core.ai.AiResult
import com.moyun.academy.core.data.AppPrefs
import com.moyun.academy.core.data.BalanceConfigHolder
import com.moyun.academy.core.data.PrefsStore
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.notify.ReminderScheduler
import com.moyun.academy.core.usecase.AiGateway
import com.moyun.academy.core.usecase.DraftReview
import com.moyun.academy.core.usecase.BackupUseCase
import com.moyun.academy.core.usecase.GenerateQuestionsUseCase
import com.moyun.academy.core.usecase.PublishDraftsUseCase
import com.moyun.academy.core.usecase.ResetProgressUseCase
import com.moyun.academy.core.usecase.RescheduleUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** AI 配置的 UI 态（P2-7）。keyInput 为空表示「保持已存 Key 不变」。 */
data class AiUi(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val model: String = "",
    val keyInput: String = "",
    val maskedKey: String = "未设置",
    val temperature: Double = 0.3,
    val timeoutMs: Int = 30_000,
    val configured: Boolean = false
)

/** P33：草稿抽检条目，warnings 非空即需人工核对（不替用户做事实判断）。 */
data class DraftUi(
    val cardId: String,
    val kpId: String,
    val type: String,
    val question: String,
    val answer: String,
    val generatedBy: String?,
    val warnings: List<String>
)

data class SettingsUiState(
    val message: String = "",
    val backups: List<File> = emptyList(),
    val packages: List<String> = emptyList(),
    // P2-14 阅读与画面
    val prefs: AppPrefs = AppPrefs(),
    // P2-6 数值配置
    val balanceSource: String = "",
    val balanceError: String? = null,
    val balanceHasOverride: Boolean = false,
    val balanceSummary: List<Pair<String, String>> = emptyList(),
    // P2-7~10 AI
    val ai: AiUi = AiUi(),
    val aiBusy: Boolean = false,
    val aiResult: String = "",
    val draftCount: Int = 0,
    /** P33：AI 出题题型（C1/C2/C3/C4/C7/C8/C9） */
    val aiCardType: String = "C1",
    /** P33：待抽检草稿（含需要人工核对的原因） */
    val draftItems: List<DraftUi> = emptyList(),
    val dueCount: Int = 0,
    /** P5：从文件恢复前的预检结果，非空即弹确认框 */
    val pendingImport: PendingImportUi? = null,
    /** P20：选中的备份已加密，等用户输入口令；非空即弹口令框 */
    val passwordRequest: PasswordRequestUi? = null,
    /** P32：手动导入内容包的结果反馈（成功/拒绝原因都在这里，不静默） */
    val contentImportResult: String = ""
)

/** 待确认的恢复操作：持有 URI 与预检摘要，用户点「确认恢复」才写库。 */
data class PendingImportUi(
    val uri: android.net.Uri,
    val exportedAt: Long,
    val kpCount: Int,
    val scholarCount: Int,
    val srsCount: Int,
    val questCount: Int,
    val missingKps: Int,
    val warnings: List<String>,
    /** P20：加密备份需要带口令才写库；明文备份为空串 */
    val password: String = "",
    val encrypted: Boolean = false
)

/**
 * 等待口令的备份文件（P20）。
 *
 * [retry] 非空表示上一次口令没通过：界面据此显示「口令错误」提示，
 * 而不是把用户弹回文件选择器重新选一遍。
 */
data class PasswordRequestUi(
    val uri: android.net.Uri,
    val fileName: String = "",
    val error: String = ""
)

/** 设置页：备份 / 阅读与画面（P2-14）/ 数值配置（P2-6）/ AI 接入（P2-7~10）。 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val contentImporter: com.moyun.academy.core.data.importer.ContentImporter,
    private val backup: BackupUseCase,
    private val prefsStore: PrefsStore,
    private val balance: BalanceConfigHolder,
    private val aiGateway: AiGateway,
    private val generateQuestions: GenerateQuestionsUseCase,
    private val publishDrafts: PublishDraftsUseCase,
    private val learningDao: LearningDao,
    private val reminder: ReminderScheduler,
    private val resetAllProgress: ResetProgressUseCase,
    private val reschedule: RescheduleUseCase,
    private val refreshSignal: com.moyun.academy.core.data.DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(SettingsUiState())
    val ui: StateFlow<SettingsUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            prefsStore.prefs.collect { p -> _ui.value = _ui.value.copy(prefs = p) }
        }
        _ui.value = _ui.value.copy(backups = backup.listBackups())
        refreshPackages()
        refreshBalance()
        loadAi()
        refreshDrafts()
        refreshDue()
    }

    /** P5：内容包清单读库，避免「加了包但设置页还显示 4 个」的过期硬编码。 */
    private fun refreshPackages() = viewModelScope.launch {
        learningDao.observeContentPackages().collect { packages ->
            _ui.value = _ui.value.copy(
                packages = packages.map { "${it.packageId} · ${it.kpCount} KP / ${it.cardCount} 卡" }
            )
        }
    }

    /**
     * P32 / 设计 19 + 20.5：手动导入用户自选的内容包 JSON。
     *
     * 只走 [ContentImporter] 的既有闸门（schema 校验 → DAG 环检测 → 包级防重复 → 单事务落库），
     * UI 不自行解析 JSON——避免「设置页导入」和「启动导入」两套规则漂移。
     * 任何失败原因都回显给用户，绝不静默吞掉。
     */
    fun importContentPackage(uri: android.net.Uri) = viewModelScope.launch {
        val result = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }
        val text = result.getOrNull()
        if (text.isNullOrEmpty()) {
            _ui.value = _ui.value.copy(
                contentImportResult = "读取失败：${result.exceptionOrNull()?.message ?: "文件为空或无法访问"}"
            )
            return@launch
        }
        val outcome = contentImporter.import(text)
        val message = when (outcome) {
            is com.moyun.academy.core.data.importer.ContentImporter.ImportResult.Success ->
                "导入成功：${outcome.kpCount} 个知识点 / ${outcome.cardCount} 张卡"
            is com.moyun.academy.core.data.importer.ContentImporter.ImportResult.Rejected ->
                "导入被拒绝：${outcome.reason}"
        }
        _ui.value = _ui.value.copy(contentImportResult = message)
        if (outcome is com.moyun.academy.core.data.importer.ContentImporter.ImportResult.Success) {
            refreshPackagesOnce()
            refreshSignal.notifyChanged()
        }
    }

    /**
     * 显式刷新一次内容包清单（设置页打开时调用）。
     *
     * 为什么 Flow 之外还要再查一次：首启时内容包是在**启动导入事务**里写进去的，
     * 若设置页恰好在事务提交前订阅，Room 的表失效通知可能正好落在订阅窗口里被漏掉，
     * 页面就会一直停在「共 0 个包」。这里用一次性查询兜底，保证用户看到的永远是真实值。
     */
    fun refreshPackagesOnce() = viewModelScope.launch {
        val list = learningDao.allContentPackages().map {
            "${it.packageId} · ${it.kpCount} KP / ${it.cardCount} 卡"
        }
        if (list.isNotEmpty()) {
            _ui.value = _ui.value.copy(packages = list)
        }
    }

    // ---------------- 阅读与画面 ----------------
    fun setFontScale(scale: Float) = prefsStore.setFontScale(scale)
    fun setReduceMotion(enabled: Boolean) = prefsStore.setReduceMotion(enabled)
    fun setHighContrast(enabled: Boolean) = prefsStore.setHighContrast(enabled)

    /** 复习提醒：开=排期，关=取消已排队任务（不留后台闹钟）。 */
    fun setReminder(enabled: Boolean) {
        prefsStore.setReminderEnabled(enabled)
        val hour = prefsStore.prefs.value.reminderHour
        reminder.apply(enabled, hour)
        _ui.value = _ui.value.copy(
            message = if (enabled) "已开启每日 ${hour}:00 复习提醒（有到期卡才提醒）" else "已关闭复习提醒"
        )
    }

    /**
     * 修改提醒时间（P19-D）：此前 PrefsStore.setReminderHour 已实现但从未被调用，
     * 设置页只显示「每天 ${hour}:00」却无法修改 —— 属于半接线功能。
     * 这里把「改时间」与「立即按新时间重排」串起来：提醒开着就重排，关着就只记偏好。
     */
    fun setReminderHour(hour: Int) {
        prefsStore.setReminderHour(hour)
        val p = prefsStore.prefs.value
        if (p.reminderEnabled) reminder.apply(true, p.reminderHour)
        _ui.value = _ui.value.copy(message = "提醒时间已改为每天 ${p.reminderHour}:00")
    }

    // ---------------- 数值配置 ----------------
    fun refreshBalance() {
        val cfg = balance.current
        _ui.value = _ui.value.copy(
            balanceSource = balance.source,
            balanceError = balance.lastError,
            balanceHasOverride = balance.hasOverride(),
            balanceSummary = listOf(
                "敌方基础攻击" to cfg.enemyBaseAtk.toString(),
                "每张卡敌方血量" to cfg.enemyHpPerCard.toString(),
                "爆伤倍率" to "×${cfg.critMultiplier}",
                "UR / SSR 概率" to "${(cfg.rateUr * 100).toInt()}% / ${(cfg.rateSsr * 100).toInt()}%",
                "SSR 保底" to "${cfg.ssrPityThreshold} 抽",
                "怒气上限 / 技能消耗" to "${cfg.rageMax} / ${cfg.ultimateCost}"
            )
        )
    }

    fun reloadBalance() {
        val r = balance.reload()
        _ui.value = _ui.value.copy(
            message = r.fold({ "数值配置已重载：${balance.source}" }, { "重载失败：${it.message}" })
        )
        refreshBalance()
    }

    fun resetBalance() {
        val r = balance.reset()
        _ui.value = _ui.value.copy(
            message = r.fold({ "已恢复内置配置" }, { "恢复失败：${it.message}" })
        )
        refreshBalance()
    }

    fun importBalance(json: String) {
        if (json.isBlank()) {
            _ui.value = _ui.value.copy(message = "配置内容为空")
            return
        }
        val r = balance.importOverride(json)
        _ui.value = _ui.value.copy(
            message = r.fold(
                { "配置已导入并生效（下一场战斗/抽卡按新数值）" },
                { "导入失败：${it.message}" }
            )
        )
        refreshBalance()
    }

    fun currentBalanceJson(): String = balance.asJson()

    // ---------------- AI 接入 ----------------
    fun loadAi() = viewModelScope.launch {
        val c = aiGateway.config()
        _ui.value = _ui.value.copy(
            ai = AiUi(
                enabled = c.enabled,
                baseUrl = c.baseUrl,
                model = c.model,
                keyInput = "",
                maskedKey = c.maskedKey(),
                temperature = c.temperature,
                timeoutMs = c.timeoutMs,
                configured = c.isRunnable
            )
        )
    }

    fun updateAi(
        enabled: Boolean? = null,
        baseUrl: String? = null,
        model: String? = null,
        keyInput: String? = null,
        temperature: Double? = null,
        timeoutMs: Int? = null
    ) {
        val cur = _ui.value.ai
        _ui.value = _ui.value.copy(
            ai = cur.copy(
                enabled = enabled ?: cur.enabled,
                baseUrl = baseUrl ?: cur.baseUrl,
                model = model ?: cur.model,
                keyInput = keyInput ?: cur.keyInput,
                // 与 AiConfigRepository.save 的夹取区间一致，避免 UI 显示 1000 却被仓库静默改成 3000
                temperature = (temperature ?: cur.temperature).coerceIn(0.0, 2.0),
                timeoutMs = (timeoutMs ?: cur.timeoutMs).coerceIn(3_000, 120_000)
            )
        )
    }

    /** P33：切换 AI 出题题型，界面显示的是设计 7 节卡型编号。 */
    fun setAiCardType(type: String) {
        if (type in com.moyun.academy.core.ai.QuestionQualityGate.SUPPORTED_TYPES) {
            _ui.value = _ui.value.copy(aiCardType = type)
        }
    }

    /** 保存配置：keyInput 为空则沿用已有 Key（避免每次保存都要重填）。 */
    fun saveAi() = viewModelScope.launch {
        val cur = _ui.value.ai
        val existing = aiGateway.config()
        val key = cur.keyInput.ifBlank { existing.apiKey }
        aiGateway.saveConfig(
            AiConfig(
                enabled = cur.enabled,
                baseUrl = cur.baseUrl,
                model = cur.model,
                apiKey = key,
                timeoutMs = cur.timeoutMs,
                temperature = cur.temperature
            )
        )
        _ui.value = _ui.value.copy(aiResult = "已保存配置（Key ${if (key.isBlank()) "未设置" else "已加密保存"}）")
        loadAi()
    }

    /** 只切总开关：关闭后所有 AI 入口直接降级，不发出任何网络请求（TC-P2-10）。 */
    fun toggleAi(enabled: Boolean) = viewModelScope.launch {
        aiGateway.setEnabled(enabled)
        _ui.value = _ui.value.copy(
            ai = _ui.value.ai.copy(enabled = enabled),
            aiResult = if (enabled) "AI 已开启" else "AI 已关闭：所有 AI 功能走本地降级，不发网络请求"
        )
        loadAi()
    }

    /** 连接测试用「当前输入」而非已存配置，便于先测后存（TC-P2-11）。 */
    fun testAi() = viewModelScope.launch {
        if (_ui.value.aiBusy) return@launch
        _ui.value = _ui.value.copy(aiBusy = true, aiResult = "正在连接…")
        val cur = _ui.value.ai
        val existing = aiGateway.config()
        val draft = AiConfig(
            enabled = cur.enabled,
            baseUrl = cur.baseUrl,
            model = cur.model,
            apiKey = cur.keyInput.ifBlank { existing.apiKey },
            timeoutMs = cur.timeoutMs,
            temperature = cur.temperature
        )
        val text = when (val r = aiGateway.testConnection(draft)) {
            is AiResult.Ok -> "连接成功：模型返回「${r.value.trim().take(40)}」"
            is AiResult.Disabled -> "AI 未开启（开关关闭时不发请求）"
            is AiResult.Failure -> "连接失败：${r.message}"
        }
        _ui.value = _ui.value.copy(aiBusy = false, aiResult = text)
    }

    /** AI 出题：默认补强掌握度最低的知识点，产出以草稿入库，需人工抽检后发布。 */
    fun generateAi() = viewModelScope.launch {
        if (_ui.value.aiBusy) return@launch
        val type = _ui.value.aiCardType
        _ui.value = _ui.value.copy(aiBusy = true, aiResult = "正在生成 $type 题目…")
        val result = runCatching {
            generateQuestions(GenerateQuestionsUseCase.Params(count = 3, cardType = type)).getOrThrow()
        }
        _ui.value = _ui.value.copy(
            aiBusy = false,
            aiResult = result.fold(
                { o ->
                    val rejected = if (o.rejected.isEmpty()) "" else "；拦截 ${o.rejected.size} 条"
                    val review = if (o.needsReview == 0) "" else "；需人工核对 ${o.needsReview} 条"
                    "已为「${o.kpTitle}」生成 ${o.accepted} 道 ${o.cardType} 草稿题$rejected$review"
                },
                { "生成失败：${it.message}" }
            )
        )
        refreshDrafts()
    }

    fun publishAiDrafts() = viewModelScope.launch {
        val n = publishDrafts()
        _ui.value = _ui.value.copy(
            aiResult = if (n == 0) "没有待发布草稿" else "已发布 $n 道草稿题（已进入复习队列）"
        )
        refreshDrafts()
    }

    /** P33：抽检逐条通过——只放行这一条，并按需补 SRS 行。 */
    fun publishOneDraft(cardId: String) = viewModelScope.launch {
        val ok = publishDrafts.publishOne(cardId)
        _ui.value = _ui.value.copy(aiResult = if (ok) "该草稿已发布" else "草稿已不存在或状态已变化")
        refreshDrafts()
    }

    /** P33：抽检逐条退回——status=2 待修，不进出题池，学习数据不动。 */
    fun rejectOneDraft(cardId: String) = viewModelScope.launch {
        val ok = publishDrafts.rejectOne(cardId)
        _ui.value = _ui.value.copy(aiResult = if (ok) "该草稿已退回待修" else "草稿已不存在或状态已变化")
        refreshDrafts()
    }

    /** P33：从库里重建草稿列表 + 抽检提示，避免「生成时说 OK、发布时没人看过标记」。 */
    private fun refreshDrafts() = viewModelScope.launch {
        val drafts = learningDao.drafts()
        val statements = learningDao.allKps().associateBy { it.kpId }
        val items = drafts.map { c ->
            val type = CardType.entries.getOrNull(c.type) ?: CardType.SINGLE_CHOICE
            DraftUi(
                cardId = c.cardId,
                kpId = c.kpId,
                type = DraftReview.typeCode(type),
                question = c.question,
                answer = c.answer,
                generatedBy = c.generatedBy,
                warnings = DraftReview.warnings(
                    generatedBy = c.generatedBy,
                    cardTypeOrdinal = c.type,
                    question = c.question,
                    explanation = c.explanation,
                    sourceStatement = statements[c.kpId]?.statement.orEmpty()
                )
            )
        }
        _ui.value = _ui.value.copy(draftCount = drafts.size, draftItems = items)
    }

    // ---------------- 备份 ----------------
    fun export() = viewModelScope.launch {
        val r = backup.export()
        _ui.value = _ui.value.copy(
            message = r.fold({ "已导出：${it.name}" }, { "导出失败：${it.message}" }),
            backups = backup.listBackups()
        )
    }

    /** 导出到用户选择的位置（Download/网盘），换机迁移用。[password] 非空则写成加密备份（P20）。 */
    fun exportTo(uri: android.net.Uri, fileName: String, password: String? = null) = viewModelScope.launch {
        val r = backup.exportTo(uri, fileName, password)
        _ui.value = _ui.value.copy(
            message = r.fold(
                {
                    val mark = if (it.encrypted) "已加密，恢复时需要口令" else "未加密（明文 JSON）"
                    "已导出到所选位置：${it.fileName}（约 ${it.bytes / 1024} KB，$mark）"
                },
                { "导出失败：${it.message}" }
            )
        )
    }

    /**
     * 选完文件先预检，弹窗确认后再写库（覆盖进度是不可逆操作）。
     *
     * P20：加密备份先只读文件头判断，缺口令就弹口令框；口令填错时保留当前选择重试，
     * 不让用户重选文件（口令错误是最常见的失败，重选文件等于把口令再输一遍）。
     */
    fun inspectBackup(uri: android.net.Uri, password: String? = null) = viewModelScope.launch {
        if (backup.isEncryptedFile(uri) && password.isNullOrEmpty()) {
            _ui.value = _ui.value.copy(passwordRequest = PasswordRequestUi(uri))
            return@launch
        }
        val r = backup.previewImport(uri, password)
        r.fold(
            { p ->
                _ui.value = _ui.value.copy(
                    pendingImport = PendingImportUi(
                        uri = uri,
                        exportedAt = p.summary.exportedAt,
                        kpCount = p.summary.kpCount,
                        scholarCount = p.summary.scholarCount,
                        srsCount = p.summary.srsCount,
                        questCount = p.summary.questCount,
                        missingKps = p.missingKps,
                        warnings = p.warnings,
                        password = password.orEmpty(),
                        encrypted = p.encrypted
                    ),
                    passwordRequest = null
                )
            },
            { e ->
                // 加密文件解不开的报错要留在口令框里（还能重试），明文文件则直接提示
                val msg = e.message ?: "无法读取文件"
                _ui.value = if (backup.isEncryptedFile(uri)) {
                    _ui.value.copy(passwordRequest = PasswordRequestUi(uri, error = msg))
                } else {
                    _ui.value.copy(message = "无法导入该文件：$msg", passwordRequest = null)
                }
            }
        )
    }

    /** 口令框提交：用同一份文件重新预检。 */
    fun submitImportPassword(password: String) {
        val req = _ui.value.passwordRequest ?: return
        if (password.isBlank()) {
            _ui.value = _ui.value.copy(passwordRequest = req.copy(error = "口令不能为空"))
            return
        }
        inspectBackup(req.uri, password)
    }

    fun cancelPassword() { _ui.value = _ui.value.copy(passwordRequest = null) }

    fun confirmImport() = viewModelScope.launch {
        val pending = _ui.value.pendingImport ?: return@launch
        _ui.value = _ui.value.copy(pendingImport = null)
        val r = backup.importFrom(pending.uri, pending.password)
        _ui.value = _ui.value.copy(
            message = r.fold({ importMessage(it) }, { "恢复失败：${it.message}" }),
            backups = backup.listBackups()
        )
        // 恢复会整体改写进度与排期：通知各页面重新加载，避免停留在旧数字上
        if (r.isSuccess) refreshSignal.notifyChanged()
    }

    fun cancelImport() { _ui.value = _ui.value.copy(pendingImport = null) }

    /**
     * 恢复结果文案。抽成一个函数是因为「从文件恢复」与「恢复最新备份」两条路径
     * 各写过一份，P21 加书院状态、P22 加卡组时都要改两处——第三次就该合并了。
     */
    private fun importMessage(o: BackupUseCase.ImportOutcome): String = buildString {
        append("已恢复 ${o.scholars} 位名士、${o.restoredKps} 个知识点进度")
        if (o.restoredSrs > 0) append("、${o.restoredSrs} 张卡的复习排期")
        if (o.restoredQuests > 0) append("、${o.restoredQuests} 关闯关记录")
        if (o.restoredDecks > 0) append("、${o.restoredDecks} 个卡组")
        if (o.skippedKps > 0) append("；跳过 ${o.skippedKps} 个本地不存在的知识点")
        if (o.warnings.isNotEmpty()) append("。注意：${o.warnings.joinToString("；")}")
    }

    fun importLatest() = viewModelScope.launch {
        val latest = backup.listBackups().firstOrNull()
        if (latest == null) {
            _ui.value = _ui.value.copy(message = "暂无备份文件")
            return@launch
        }
        val r = backup.import(latest)
        _ui.value = _ui.value.copy(
            message = r.fold({ importMessage(it) }, { "恢复失败：${it.message}" }),
            backups = backup.listBackups()
        )
    }

    /** 把到期卡分摊到未来 7 天（缓解复习债堆积）。 */
    fun rescheduleDue() = viewModelScope.launch {
        val r = runCatching { reschedule() }
        _ui.value = _ui.value.copy(
            message = r.fold(
                { o -> if (o.rescheduled == 0) "当前没有到期卡，无需分摊" else "已把 ${o.rescheduled} 张到期卡分摊到未来 ${o.days} 天" },
                { "分摊失败：${it.message}" }
            )
        )
        // 到期数由 observeDueCount 订阅自动刷新，这里不再重复查询
    }

    private fun refreshDue() = viewModelScope.launch {
        // 用 Flow 订阅而不是一次性查：到期数会随战斗/分摊实时变化
        learningDao.observeDueCount(System.currentTimeMillis()).collect { n ->
            _ui.value = _ui.value.copy(dueCount = n)
        }
    }

    /** 显式刷新一次到期数（页面打开时兜底，理由同 refreshPackagesOnce）。 */
    fun refreshDueOnce() = viewModelScope.launch {
        val n = learningDao.dueCount(System.currentTimeMillis())
        _ui.value = _ui.value.copy(dueCount = n)
    }

    /** 清空学习进度（保留题库与已拥有名士）；需二次确认后才调用。 */
    fun resetProgress() = viewModelScope.launch {
        val r = runCatching { resetAllProgress() }
        _ui.value = _ui.value.copy(
            message = r.fold(
                { o -> "已重置：${o.kpsReset} 个知识点、${o.srsReset} 张卡排期、${o.battlesCleared} 条战斗记录" },
                { "重置失败：${it.message}" }
            )
        )
        refreshDrafts()
        refreshSignal.notifyChanged()
    }

    fun dismiss() { _ui.value = _ui.value.copy(message = "") }
}
