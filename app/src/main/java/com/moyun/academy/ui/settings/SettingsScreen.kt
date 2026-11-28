package com.moyun.academy.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.PrefsStore
import com.moyun.academy.core.data.AppPrefs
import android.net.Uri
import com.moyun.academy.core.usecase.BackupUseCase
import com.moyun.academy.core.usecase.DeckUseCase
import com.moyun.academy.core.usecase.RescheduleUseCase
import com.moyun.academy.core.usecase.ResetProgressUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val prefs: AppPrefs = AppPrefs(),
    val message: String? = null,
    val busy: Boolean = false,
    /** 待确认的恢复预览：非 null 时界面弹确认框，确认后才真正写库。 */
    val importPreview: BackupUseCase.ImportPreview? = null,
    /** 导出到 SAF 时的建议文件名。 */
    val exportFileName: String = "moyun-backup.moyun"
)

/**
 * 设置页（J 模块保留 J1-J4，J5 无障碍专项裁剪）。
 *
 * J1 复习提醒 | J2 数据重置 | J3 数值配置说明 | J4 阅读与画面
 * 已移除：AI 配置与出题（I 全删）、内容包 SAF 导入（保留 bootstrap 内置导入）、
 * 备份口令加密（保留明文导出/恢复，降低维护面）。
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefsStore: PrefsStore,
    private val resetProgress: ResetProgressUseCase,
    private val reschedule: RescheduleUseCase,
    private val deckUseCase: DeckUseCase,
    private val refresh: DataRefreshSignal,
    private val backup: BackupUseCase
) : ViewModel() {

    private val _ui = MutableStateFlow(SettingsUiState())
    val ui: StateFlow<SettingsUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            prefsStore.prefs.collect { p -> _ui.value = _ui.value.copy(prefs = p) }
        }
    }

    fun setFontScale(v: Float) = prefsStore.setFontScale(v)
    fun setReduceMotion(v: Boolean) = prefsStore.setReduceMotion(v)
    fun setHighContrast(v: Boolean) = prefsStore.setHighContrast(v)
    fun setReminderEnabled(v: Boolean) = prefsStore.setReminderEnabled(v)
    fun setReminderHour(v: Int) = prefsStore.setReminderHour(v)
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

    // ---------------- 备份导出 / 恢复 ----------------
    // 这两个入口此前完全缺失：BackupUseCase 只在 DI 里注册，UI 层零调用（真机走查坐实）。
    // 后果是数据只有「清空」一个出口，换机或重装即丢全部进度。

    /**
     * 导出到用户在系统文件选择器里指定的位置（明文 JSON，可换机带走）。
     *
     * [displayName] 由界面传入用户实际选定的文件名——早期版本回显的是内部默认名
     * `moyun-backup.moyun`，与真实落盘的 `.json` 不符，用户会以为导出失败。
     */
    fun exportTo(uri: Uri, displayName: String? = null) {
        val name = displayName ?: _ui.value.exportFileName
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            backup.exportTo(uri, name)
                .onSuccess { r ->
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
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, importPreview = null)
            backup.importFrom(uri)
                .onSuccess { o ->
                    refresh.notifyChanged()
                    _ui.value = _ui.value.copy(
                        busy = false,
                        message = "已恢复 ${o.restoredKps} 个知识点 · ${o.restoredSrs} 条排期 · " +
                            "${o.restoredAnswers} 条作答 · ${o.restoredDecks} 个卡组"
                    )
                }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, message = "恢复失败：${e.message ?: "文件已损坏"}")
                }
        }
    }
}

@Composable
fun SettingsScreen(vm: SettingsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsState()
    var showResetConfirm by remember { mutableStateOf(false) }
    // 已选中的备份文件：预览确认框确认后用它真正恢复。
    var pendingImportUri by remember { mutableStateOf<android.net.Uri?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Spacer(Modifier.height(8.dp))
        Text("设置", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))

        // J4 阅读与画面
        Section("阅读与画面") {
            Text("字号缩放 ${(ui.prefs.fontScale * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = ui.prefs.fontScale,
                onValueChange = { vm.setFontScale(it) },
                valueRange = 0.9f..1.3f,
                steps = 3
            )
            SwitchRow("减少动效", ui.prefs.reduceMotion) { vm.setReduceMotion(it) }
            SwitchRow("高对比度", ui.prefs.highContrast) { vm.setHighContrast(it) }
        }

        Spacer(Modifier.height(16.dp))

        // J1 复习提醒
        Section("复习提醒") {
            SwitchRow("开启每日提醒", ui.prefs.reminderEnabled) { vm.setReminderEnabled(it) }
            if (ui.prefs.reminderEnabled) {
                Spacer(Modifier.height(8.dp))
                Text("提醒时间：${ui.prefs.reminderHour}:00", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = ui.prefs.reminderHour.toFloat(),
                    onValueChange = { vm.setReminderHour(it.toInt()) },
                    valueRange = 0f..23f,
                    steps = 22
                )
                Text(
                    "只在有到期卡时才通知",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 每日学习目标
        Section("学习目标") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("每日答题目标", modifier = Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.setDailyGoal(ui.prefs.dailyGoal - 5) }) { Text("−") }
                    Text(
                        if (ui.prefs.dailyGoal == 0) "不限" else "${ui.prefs.dailyGoal} 题",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    IconButton(onClick = { vm.setDailyGoal(ui.prefs.dailyGoal + 5) }) { Text("+") }
                }
            }
            Text(
                "完成目标后统计页会显示连续打卡天数",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(16.dp))

        // 复习排期
        Section("复习排期") {
            Button(
                onClick = { vm.rescheduleAll() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.busy
            ) { Text("一键分摊（把逾期卡摊到未来 7 天）") }
        }

        Spacer(Modifier.height(16.dp))

        // J2 数据重置
        // 备份导出 / 恢复：数据唯一的迁移出口。没有它，换机或重装即丢全部进度。
        Section("备份与恢复") {
            // 记住用户在选择器里最终用的文件名，用于成功提示回显（不能回显内部默认名）。
            var pendingExportName by remember { mutableStateOf<String?>(null) }
            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json")
            ) { uri -> if (uri != null) vm.exportTo(uri, pendingExportName) }
            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    pendingImportUri = uri
                    vm.previewImport(uri)
                }
            }

            Button(
                onClick = {
                    val name = "moyun-backup-" +
                        java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                            .format(java.util.Date()) + ".json"
                    pendingExportName = name
                    exportLauncher.launch(name)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.busy
            ) { Text("导出备份到文件") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.busy
            ) { Text("从文件恢复") }
            Spacer(Modifier.height(6.dp))
            Text(
                "备份包含掌握度、复习排期、作答记录与卡组，可换机带走。恢复前会先给你摘要，确认后才覆盖。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(16.dp))

        Section("数据") {
            OutlinedButton(
                onClick = { showResetConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.busy
            ) { Text("清空学习进度", color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(6.dp))
            Text(
                "会重置全部知识点掌握度与复习排期，清空作答记录与卡组。题库内容不会被删除，但进度无法恢复。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(16.dp))

        // J3 数值配置
        Section("数值配置") {
            Text(
                "全部数值集中在 BalanceConfig，可被 assets/config/balance.json 覆盖，重载即生效。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(32.dp))
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("清空学习进度？") },
            text = { Text("此操作不可撤销。建议先确认已了解影响范围。") },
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
                            "注意：${p.warnings.take(3).joinToString("；")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        "恢复是合并覆盖：不会删除备份之后新增的本地记录，但同名进度会被备份覆盖。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
