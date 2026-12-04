package com.moyun.academy.ui.settings

import android.net.Uri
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.AppPrefs
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.PrefsStore
import com.moyun.academy.core.data.ThemeMode
import com.moyun.academy.core.usecase.BackupUseCase
import com.moyun.academy.core.usecase.DeckUseCase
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
    fun setThemeMode(mode: ThemeMode) = prefsStore.setThemeMode(mode)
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
    val s = LocalMoyunSurfaces.current
    var showResetConfirm by remember { mutableStateOf(false) }
    // 已选中的备份文件：预览确认框确认后用它真正恢复。
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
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
                    selectedIndex = scales.indexOf(nearest).coerceAtLeast(1),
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
                MoyunSwitchRow("开启每日提醒", ui.prefs.reminderEnabled) { vm.setReminderEnabled(it) }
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
                        valueRange = 0f..23f,
                        steps = 22
                    )
                    Text(
                        "只在有到期卡时才通知",
                        style = MaterialTheme.typography.labelSmall,
                        color = s.textTertiary
                    )
                }
            }
        }

        Spacer(Modifier.height(MSpace.xxl.dp))

        // ── 学习目标 ──
        SectionHeader("学习目标")
        GlassSurface(tier = GlassTier.card) {
            MoyunRow(
                title = "每日答题目标",
                subtitle = "完成目标后统计页会显示连续打卡",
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
                    enabled = !ui.busy,
                    primary = false
                )
                Row(horizontalArrangement = Arrangement.spacedBy(MSpace.sm.dp)) {
                    PillButton(
                        "导出备份",
                        onClick = {
                            val name = "moyun-backup-" +
                                java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                                    .format(java.util.Date()) + ".json"
                            pendingExportName = name
                            exportLauncher.launch(name)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !ui.busy,
                        primary = false
                    )
                    PillButton(
                        "从文件恢复",
                        onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                        modifier = Modifier.weight(1f),
                        enabled = !ui.busy,
                        primary = false
                    )
                }
                MoyunRow(
                    title = "清空学习进度",
                    subtitle = "重置掌握度与排期，清空作答与卡组；题库内容不删",
                    icon = Icons.Rounded.DeleteOutline,
                    iconTint = MaterialTheme.colorScheme.error,
                    onClick = { showResetConfirm = true }
                )
            }
        }

        Spacer(Modifier.height(MSpace.xxl.dp))

        // ── 数值配置 ──
        SectionHeader("数值配置")
        GlassSurface(tier = GlassTier.card) {
            MoyunRow(
                title = "BalanceConfig",
                subtitle = "可由 assets/config/balance.json 覆盖，重载即生效",
                icon = Icons.Rounded.Tune
            )
        }

        Spacer(Modifier.height(MSpace.xxxl.dp))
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
