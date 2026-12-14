package com.moyun.academy.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.AppPrefs
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.PrefsStore
import com.moyun.academy.core.data.ThemeMode
import com.moyun.academy.core.notify.ReminderScheduler
import com.moyun.academy.core.usecase.BackupUseCase
import com.moyun.academy.core.usecase.RescheduleUseCase
import com.moyun.academy.core.usecase.ResetProgressUseCase
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.MoyunRow
import com.moyun.academy.ui.components.PillButton
import com.moyun.academy.ui.components.SectionHeader
import com.moyun.academy.ui.components.SegmentedPill
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val prefs: AppPrefs = AppPrefs(),
    val summary: com.moyun.academy.core.usecase.DiagnosticSummary? = null,
    val message: String? = null,
    val busy: Boolean = false,
    /** 待确认的恢复预览：非 null 时界面弹确认框，确认后才真正写库。 */
    val importPreview: BackupUseCase.ImportPreview? = null,
    /** 导出到 SAF 时的建议文件名。 */
    val exportFileName: String = "moyun-backup.moyun"
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefsStore: PrefsStore,
    private val resetProgress: ResetProgressUseCase,
    private val reschedule: RescheduleUseCase,
    val bootstrap: com.moyun.academy.core.data.BootstrapState,
    private val retryBootstrap: com.moyun.academy.core.usecase.BootstrapUseCase,
    private val refresh: DataRefreshSignal,
    private val backup: BackupUseCase,
    private val diagnostics: com.moyun.academy.core.usecase.LocalDiagnostics,
    private val reminder: ReminderScheduler
) : ViewModel() {

    private val _ui = MutableStateFlow(SettingsUiState())
    val ui: StateFlow<SettingsUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            prefsStore.prefs.collect { p -> _ui.value = _ui.value.copy(prefs = p) }
        }
    }

    fun refreshSummary() {
        viewModelScope.launch {
            try {
                val summary = diagnostics.read()
                _ui.value = _ui.value.copy(summary = summary)
            } catch (e: android.database.SQLException) {
                _ui.value = _ui.value.copy(message = "诊断读取失败 · ${e.message}")
            }
        }
    }

    fun exportSummary(uri: Uri) {
        viewModelScope.launch {
            try {
                diagnostics.write(uri)
                _ui.value = _ui.value.copy(message = "已导出诊断摘要")
            } catch (e: java.io.IOException) {
                _ui.value = _ui.value.copy(message = "导出诊断摘要失败 · ${e.message}")
            } catch (e: android.database.SQLException) {
                _ui.value = _ui.value.copy(message = "诊断读取失败 · ${e.message}")
            } catch (e: SecurityException) {
                _ui.value = _ui.value.copy(message = "无法写入所选位置")
            }
        }
    }

    fun retryImport() {
        viewModelScope.launch { retryBootstrap() }
    }

    fun setFontScale(v: Float) = prefsStore.setFontScale(v)
    fun setThemeMode(mode: ThemeMode) = prefsStore.setThemeMode(mode)
    fun setReduceMotion(v: Boolean) = prefsStore.setReduceMotion(v)
    fun setHighContrast(v: Boolean) = prefsStore.setHighContrast(v)

    /** 开关落库的同时同步 WorkManager：关掉必须真的取消已排队的任务，否则第二天照样弹。 */
    fun setReminderEnabled(v: Boolean) {
        prefsStore.setReminderEnabled(v)
        reminder.apply(v, prefsStore.prefs.value.reminderHour)
    }

    /** 拖动滑块时只记数字、不碰排期；松手后由界面调 [applyReminderSchedule]。 */
    fun setReminderHour(v: Int) = prefsStore.setReminderHour(v)

    /** 按当前偏好重排提醒任务。改时间后必须走到这里，否则下一次提醒仍按旧时间。 */
    fun applyReminderSchedule() {
        val p = prefsStore.prefs.value
        reminder.apply(p.reminderEnabled, p.reminderHour)
    }

    fun setDailyGoal(v: Int) = prefsStore.setDailyGoal(v)

    /** 一键分摊：把逾期卡的到期时间摊到未来 N 天（缓解复习负荷峰值）。 */
    fun rescheduleAll() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            runCatching { reschedule(days = 7) }
                .onSuccess { o ->
                    refresh.notifyChanged()
                    _ui.value = _ui.value.copy(
                        busy = false,
                        message = "已把 ${o.rescheduled} 张卡分摊到未来 ${o.days} 天"
                    )
                }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, message = e.message ?: "分摊失败")
                }
        }
    }

    /** 清空学习进度（掌握度 / SRS / 战绩 / 卡组）。 */
    fun resetAll() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            runCatching { resetProgress() }
                .onSuccess {
                    refresh.notifyChanged()
                    _ui.value = _ui.value.copy(busy = false, message = "学习进度已清空")
                }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, message = e.message ?: "清空失败")
                }
        }
    }

    fun dismissMessage() {
        _ui.value = _ui.value.copy(message = null)
    }

    /** 由系统文件选择器指定压缩备份的目标。 */
    fun exportTo(uri: Uri, displayName: String? = null) {
        val name = displayName ?: _ui.value.exportFileName
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            backup.exportTo(uri, name)
                .onSuccess { r ->
                    diagnostics.exported(System.currentTimeMillis())
                    _ui.value = _ui.value.copy(
                        busy = false,
                        message = "已导出 ${r.fileName}（${"%.0f".format(r.bytes / 1024.0)} KB）"
                    )
                }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, message = "导出失败：${e.message ?: "未知错误"}")
                }
        }
    }

    /** 选中备份文件后先给摘要，用户确认前不写库。 */
    fun previewImport(uri: Uri) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            backup.previewImport(uri)
                .onSuccess { p -> _ui.value = _ui.value.copy(busy = false, importPreview = p) }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, message = "读取备份失败：${e.message ?: "文件无法识别"}")
                }
        }
    }

    fun dismissImportPreview() {
        _ui.value = _ui.value.copy(importPreview = null)
    }

    /** 预览确认后真正恢复，并广播全局刷新。 */
    fun confirmImport(uri: Uri) {
        val preview = _ui.value.importPreview ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, importPreview = null)
            backup.importFrom(uri, preview.fingerprint)
                .onSuccess { o ->
                    refresh.notifyChanged()
                    _ui.value = _ui.value.copy(
                        busy = false,
                        message = "已恢复 ${o.restoredKps} 个知识点 · ${o.restoredSrs} 条排期 · " +
                            "${o.restoredAnswers} 条作答 · ${o.restoredDecks} 个卡组" +
                            if (o.restoredManualWrong > 0) " · ${o.restoredManualWrong} 道手动错题" else ""
                    )
                }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, message = "恢复失败：${e.message ?: "文件已损坏"}")
                }
        }
    }
}

/**
 * 设置页（枢纽页骨架）：概览卡 + 按意图分组。
 *
 * 分组标题小而淡；行统一 52dp（两行 64dp）；行间不画线，靠留白分组；
 * 一屏只有一个主色实心元素（这里没有主按钮——设置页的动作都是安静的次要按钮）。
 */
@Composable
fun SettingsScreen(vm: SettingsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsState()
    val ready by vm.bootstrap.ready.collectAsState()
    val failures by vm.bootstrap.failures.collectAsState()
    val s = LocalMoyunSurfaces.current
    var showResetConfirm by remember { mutableStateOf(false) }
    // 已选中的备份文件：预览确认框确认后用它真正恢复（选文件到确认之间可能跨进程重建）。
    var pendingImportUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingExportName by rememberSaveable { mutableStateOf<String?>(null) }

    // 通知权限（Android 13+）：只在用户打开提醒、系统却没授权时给入口，不再冷启动就弹系统授权框。
    val context = LocalContext.current
    var notificationGranted by remember { mutableStateOf(context.hasNotificationPermission()) }
    // 从系统设置页授权回来要重新读一次，否则这一行会一直提示「未开启」。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationGranted = context.hasNotificationPermission()
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        notificationGranted = ok || context.hasNotificationPermission()
        // 连续拒绝后系统不再弹授权框（按钮点了没反应），这时只能带去系统设置页。
        val canAskAgain = Build.VERSION.SDK_INT >= 33 && context.findActivity()
            ?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
        if (!notificationGranted && !canAskAgain) context.openAppSettings()
    }
    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val diagnosticLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(vm::exportSummary) }
    androidx.compose.runtime.LaunchedEffect(ready, failures, ui.busy) {
        if (ready && !ui.busy) vm.refreshSummary()
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> if (uri != null) vm.exportTo(uri, pendingExportName) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            vm.previewImport(uri)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = MSpace.gutter.dp)
    ) {
        Text(
            "设置",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = MSpace.sm.dp, vertical = MSpace.md.dp)
        )

        // 概览卡：这一页最重要的状态放在最前
        GlassSurface(tier = GlassTier.card) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MSpace.lg.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(MSpace.xl.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (ui.prefs.dailyGoal == 0) "不限" else "${ui.prefs.dailyGoal} 题",
                        style = MaterialTheme.typography.titleLarge.tabular,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text("每日目标", style = MaterialTheme.typography.labelSmall, color = s.textTertiary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "${ui.prefs.reminderHour}:00",
                        style = MaterialTheme.typography.titleLarge.tabular,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text("提醒时间", style = MaterialTheme.typography.labelSmall, color = s.textTertiary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "${(ui.prefs.fontScale * 100).toInt()}%",
                        style = MaterialTheme.typography.titleLarge.tabular,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text("字号", style = MaterialTheme.typography.labelSmall, color = s.textTertiary)
                }
            }
        }

        Spacer(Modifier.height(MSpace.xxl.dp))

        // ── 外观 ──
        SectionHeader("外观")
        GlassSurface(tier = GlassTier.card) {
            Column(Modifier.padding(MSpace.lg.dp)) {
                Text(
                    "主题",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(MSpace.sm.dp))
                SegmentedPill(
                    options = listOf("浅色", "深色", "跟随系统"),
                    selectedIndex = ui.prefs.themeMode.ordinal,
                    onSelected = { vm.setThemeMode(ThemeMode.entries[it]) }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "深色已按正文与卡片的对比度校正；跟随系统会随手机深浅色切换",
                    style = MaterialTheme.typography.labelSmall,
                    color = s.textTertiary
                )
            }
        }

        Spacer(Modifier.height(MSpace.xxl.dp))

        // ── 阅读与画面 ──
        SectionHeader("阅读与画面")
        GlassSurface(tier = GlassTier.card) {
            Column(Modifier.padding(MSpace.lg.dp)) {
                Text(
                    "字号缩放",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                val scales = listOf(0.9f, 1.0f, 1.15f, 1.3f)
                val nearest = scales.minByOrNull { kotlin.math.abs(it - ui.prefs.fontScale) } ?: 1f
                SegmentedPill(
                    options = listOf("90%", "100%", "115%", "130%"),
                    // 最接近的档位就是当前档位：以前夹到 ≥1，选了 90% 高亮的却是 100%
                    selectedIndex = scales.indexOf(nearest).coerceAtLeast(0),
                    onSelected = { vm.setFontScale(scales[it]) }
                )
                Spacer(Modifier.height(4.dp))
                MoyunSwitchRow("减少动效", ui.prefs.reduceMotion) { vm.setReduceMotion(it) }
                MoyunSwitchRow("高对比度", ui.prefs.highContrast) { vm.setHighContrast(it) }
            }
        }

        Spacer(Modifier.height(MSpace.xxl.dp))

        // ── 复习提醒 ──
        SectionHeader("复习提醒")
        GlassSurface(tier = GlassTier.card) {
            Column(Modifier.padding(horizontal = MSpace.lg.dp, vertical = 6.dp)) {
                MoyunSwitchRow("开启每日提醒", ui.prefs.reminderEnabled) { enabled ->
                    vm.setReminderEnabled(enabled)
                    // 打开提醒正是用户想收通知的时刻，这时申请通知权限最自然。
                    if (enabled) requestNotificationPermission()
                }
                if (ui.prefs.reminderEnabled) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(24.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "提醒时间 ${ui.prefs.reminderHour}:00",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Slider(
                        value = ui.prefs.reminderHour.toFloat(),
                        onValueChange = { vm.setReminderHour(it.toInt()) },
                        // 拖动过程中只改数字；松手才重排任务，免得一路滑过去取消重排几十次。
                        onValueChangeFinished = { vm.applyReminderSchedule() },
                        valueRange = 0f..23f,
                        steps = 22,
                        modifier = Modifier.semantics { contentDescription = "提醒时间" }
                    )
                    Text(
                        "只在有到期卡时才通知",
                        style = MaterialTheme.typography.labelSmall,
                        color = s.textTertiary
                    )
                    if (!notificationGranted) {
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "通知权限未开启，提醒发不出来",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = requestNotificationPermission) { Text("去开启") }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(MSpace.xxl.dp))

        // ── 学习目标 ──
        SectionHeader("学习目标")
        GlassSurface(tier = GlassTier.card) {
            MoyunRow(
                title = "每日答题目标",
                subtitle = "达标后会显示连续打卡",
                icon = Icons.Rounded.Flag,
                value = if (ui.prefs.dailyGoal == 0) "不限" else "${ui.prefs.dailyGoal} 题",
                trailing = {
                    Row {
                        TextButton(onClick = { vm.setDailyGoal(ui.prefs.dailyGoal - 5) }) { Text("−") }
                        TextButton(onClick = { vm.setDailyGoal(ui.prefs.dailyGoal + 5) }) { Text("+") }
                    }
                }
            )
        }

        Spacer(Modifier.height(MSpace.xxl.dp))

        // ── 数据 ──
        SectionHeader("数据")
        GlassSurface(tier = GlassTier.card) {
            Column(Modifier.padding(MSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(MSpace.sm.dp)) {
                PillButton(
                    "一键分摊逾期卡",
                    onClick = { vm.rescheduleAll() },
                    enabled = !ui.busy && ready && failures.isEmpty(),
                    primary = false
                )
                Text("导出压缩备份（未加密），也可恢复旧版 JSON。请妥善保存。", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(MSpace.sm.dp)) {
                    PillButton(
                        "导出备份",
                        onClick = {
                            val name = "moyun-backup-" +
                                java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                                    .format(java.util.Date()) + ".moyun"
                            pendingExportName = name
                            exportLauncher.launch(name)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !ui.busy && ready && failures.isEmpty(),
                        primary = false
                    )
                    PillButton(
                        "从文件恢复",
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f),
                        enabled = !ui.busy && ready && failures.isEmpty(),
                        primary = false
                    )
                }
                MoyunRow(
                    title = "清空学习进度",
                    subtitle = "清空作答、排期、掌握度、卡组、手动错题和未提交会话",
                    icon = Icons.Rounded.DeleteOutline,
                    iconTint = MaterialTheme.colorScheme.error,
                    onClick = { if (ready && !ui.busy) showResetConfirm = true }
                )
            }
        }

        Spacer(Modifier.height(MSpace.xxl.dp))

        SectionHeader("本机诊断")
        GlassSurface(tier = GlassTier.card) {
            Column(Modifier.padding(MSpace.lg.dp)) {
                val summary = ui.summary
                if (summary == null) Text("正在读取题库…") else {
                    Text("应用 ${summary.appVersion} · 数据库 v${summary.databaseVersion} · ${summary.license}")
                    Text("正式版签名证书 SHA-256")
                    Text(summary.signingCertSha256, style = MaterialTheme.typography.labelSmall)
                    Text("内容包 ${summary.packages}/${summary.expected} · ${summary.points} 个知识点 · ${summary.cards} 张卡")
                    Text("${summary.schedules} 条排期 · ${summary.answers} 条作答 · " +
                        if (summary.pendingDraft) "有未提交草稿" else "无未提交草稿")
                    val last = summary.lastBackupAt?.let {
                        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(it))
                    } ?: "暂无记录"
                    Text("最近一次成功导出 · $last")
                    TextButton(onClick = { diagnosticLauncher.launch("moyun-diagnostics.json") }) {
                        Text("导出诊断摘要")
                    }
                    Text("只导出版本、计数和状态，不含题目或作答内容。", style = MaterialTheme.typography.bodySmall)
                }
                failures.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
                if (failures.isNotEmpty()) {
                    TextButton(onClick = vm::retryImport) { Text("重试导入") }
                }
            }
        }
        Spacer(Modifier.height(MSpace.xxxl.dp))
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("清空学习进度？") },
            text = { Text("将清空作答、排期、掌握度、卡组、手动错题和未提交会话。保留题库和外观设置。此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    vm.resetAll()
                }) { Text("确认清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("取消") }
            }
        )
    }

    // 恢复前的摘要确认：写库前让用户看清要覆盖什么。
    ui.importPreview?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.dismissImportPreview() },
            title = { Text("确认恢复这份备份？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("导出时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(p.exportedAt))}")
                    Text("知识点 ${p.kpCount} · 复习排期 ${p.srsCount}")
                    Text("作答记录 ${p.answerCount} · 卡组 ${p.deckCount}")
                    if (p.encrypted) Text("该文件已加密", style = MaterialTheme.typography.labelSmall)
                    if (p.warnings.isNotEmpty()) {
                        Text(
                            "注意：${p.warnings.joinToString("；")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    // 卡组是整体替换，不是合并：如实说清楚，别让用户以为「恢复只多不少」。
                    if (p.deckCount > 0 && p.localDeckCount > 0) {
                        Text(
                            "本机现有 ${p.localDeckCount} 个卡组，会被备份里的 ${p.deckCount} 个卡组整体替换，" +
                                "替换后找不回来；本机这些卡组若还想留，请先导出一份当前备份。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        "知识点进度与复习排期按备份覆盖；作答记录合并去重，本机新增的记录不会被删。未提交的会话会清除。",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalMoyunSurfaces.current.textTertiary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingImportUri?.let { vm.confirmImport(it) }
                    pendingImportUri = null
                }) { Text("确认恢复") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingImportUri = null
                    vm.dismissImportPreview()
                }) { Text("取消") }
            }
        )
    }

    ui.message?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.dismissMessage() },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { vm.dismissMessage() }) { Text("知道了") } }
        )
    }
}

/** 设置页里的一行开关：52dp 高，标题在左、开关在右，不画分割线。 */
@Composable
private fun MoyunSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(MSpace.rowSingle.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Android 13+ 才有通知权限；更低版本视为已授权。 */
private fun Context.hasNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/** Compose 里拿到的 Context 可能被包了几层，找到宿主 Activity。 */
private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (true) {
        if (ctx is Activity) return ctx
        ctx = (ctx as? ContextWrapper)?.baseContext ?: return null
    }
}

private fun Context.openAppSettings() {
    runCatching {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
