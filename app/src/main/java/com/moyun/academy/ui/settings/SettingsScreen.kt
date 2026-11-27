package com.moyun.academy.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.notify.ReminderScheduler
import com.moyun.academy.core.data.AppPrefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 设置页（20.5）：备份 / 阅读与画面（P2-14）/ 数值配置（P2-6）/ 内容包状态。 */
@Composable
fun SettingsScreen(vm: SettingsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var showResetConfirm by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var exportName by remember { mutableStateOf("moyun-backup.json") }
    // P20：导出前的可选口令。留空 = 明文 JSON；非空 = 加密容器（.moyun）
    var showExportDialog by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var importPassword by remember { mutableStateOf("") }

    // P5：导出到系统文件选择器（Download/网盘），让备份真正能换机带走
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { vm.exportTo(it, exportName, null) } }

    // P20：加密备份走二进制 MIME，避免文件管理器把它当文本打开
    val exportEncryptedLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> uri?.let { vm.exportTo(it, exportName, exportPassword) } }

    // P5：从任意位置选文件恢复，先预检再确认（覆盖进度不可逆）
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { vm.inspectBackup(it) } }

    // P32 / 设计 20.5：内容包导入（ImportPackageScreen 的设置页内联入口）
    val contentImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { vm.importContentPackage(it) } }

    // 换了一份待解锁的文件时清空上次输入，避免把上一份的口令带过去
    LaunchedEffect(ui.passwordRequest?.uri) { importPassword = "" }

    // 打开设置页时显式刷新一次内容包清单与到期数：首启导入事务与页面订阅存在时间差，
    // 只靠 Room 失效通知可能漏掉（曾出现「共 0 个包」）。
    LaunchedEffect(Unit) {
        vm.refreshPackagesOnce()
        vm.refreshDueOnce()
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        Text("设置 · 书院事务", style = MaterialTheme.typography.titleLarge)

        // ---------------- 阅读与画面（P2-1 / P2-14） ----------------
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("阅读与画面", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "字号影响全局排版；减少动效会让飘字与过渡直接切换，低端机更流畅。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("字号", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppPrefs.FONT_SCALES.forEach { scale ->
                        FilterChip(
                            selected = kotlin.math.abs(ui.prefs.fontScale - scale) < 0.01f,
                            onClick = { vm.setFontScale(scale) },
                            label = { Text("${(scale * 100).toInt()}%") }
                        )
                    }
                }

                SettingSwitch(
                    title = "减少动效",
                    desc = "关闭伤害飘字位移与过渡动画",
                    checked = ui.prefs.reduceMotion,
                    onChange = { vm.setReduceMotion(it) }
                )
                SettingSwitch(
                    title = "每日复习提醒",
                    desc = "每天 ${ui.prefs.reminderHour}:00 若存在到期卡则本地通知提醒",
                    checked = ui.prefs.reminderEnabled,
                    onChange = { vm.setReminder(it) }
                )
                // 提醒时间选择（P19-D）：仅在提醒开启时显示，避免关了还占位置
                if (ui.prefs.reminderEnabled) {
                    SettingHourPicker(
                        hour = ui.prefs.reminderHour,
                        onChange = { vm.setReminderHour(it) }
                    )
                }
                SettingSwitch(
                    title = "高对比度",
                    desc = "正文纯黑、描边加深，强光下更清晰",
                    checked = ui.prefs.highContrast,
                    onChange = { vm.setHighContrast(it) }
                )
            }
        }

        // ---------------- 数值配置（P2-6） ----------------
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("数值配置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "来源：${ui.balanceSource}" + if (ui.balanceHasOverride) "（外部覆盖生效中）" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (ui.balanceError != null) {
                    Text(ui.balanceError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                ui.balanceSummary.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(v, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { vm.reloadBalance() }, modifier = Modifier.weight(1f)) { Text("重载配置") }
                    OutlinedButton(onClick = { vm.resetBalance() }, modifier = Modifier.weight(1f)) { Text("恢复内置") }
                }
                Button(onClick = { showImport = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("导入配置 JSON")
                }
                Text(
                    "改数值不必改代码：粘贴只含想改项（如 {\"enemyBaseAtk\": 20}）的 JSON 即可，非法配置会被拒绝且不生效。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---------------- 复习排期（P3 学习闭环） ----------------
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("复习排期（SRS）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "当前有 ${ui.dueCount} 张卡到期。断更几天后积压过多时，可把到期卡按掌握度从弱到强均匀分摊到未来 7 天。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { vm.rescheduleDue() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = ui.dueCount > 0
                ) { Text(if (ui.dueCount > 0) "把到期卡分摊到 7 天" else "暂无到期卡") }
            }
        }

        // ---------------- 数据备份（P1-16） ----------------
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("数据备份（本地，不上云）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("导出掌握度/名士养成/货币/保底/战斗记录。App 目录内的备份用于快速回滚；「导出到文件」可存到 Download 或网盘，换机时再「从文件恢复」。导出到文件时可设口令加密（P20），加密备份恢复时需要同一口令。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { vm.export() }, modifier = Modifier.weight(1f)) { Text("导出备份") }
                    OutlinedButton(onClick = { vm.importLatest() }, modifier = Modifier.weight(1f)) { Text("恢复最新备份") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            exportPassword = ""
                            showExportDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("导出到文件…") }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("从文件恢复…") }
                }
                Text(
                    "从文件恢复会先校验并给出摘要，确认后才覆盖当前进度；API Key 不在备份内，恢复后需重新填写。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("清空学习进度") }
                Text(
                    "只清进度：题库与已拥有名士保留；掌握度归零、排期重置、战斗记录/成就清空、货币回到初始值。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("现有备份 ${ui.backups.size} 份：", style = MaterialTheme.typography.labelMedium)
                ui.backups.take(5).forEach { f ->
                    Text(
                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(f.lastModified())) + " · ${f.name}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("已导入内容包", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "共 ${ui.packages.size} 个包（题库在启动时自动补齐，新增包不会覆盖本地进度）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ui.packages.forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium) }
                // P32 / 设计 19 节 ImportPackageScreen：选本地 JSON 包 → 校验 → 事务导入
                TextButton(
                    onClick = { contentImportLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.align(Alignment.Start)
                ) { Text("从文件导入内容包…") }
                if (ui.contentImportResult.isNotEmpty()) {
                    Text(
                        ui.contentImportResult,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        // ---------------- AI 接入（P2-7~10） ----------------
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("AI 接入（LiteLLM / OpenAI 兼容）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            if (ui.ai.enabled) "已开启：出题/讲解可用" else "已关闭：所有 AI 功能走本地降级，零网络请求",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = ui.ai.enabled,
                        onCheckedChange = { vm.toggleAi(it) },
                        modifier = Modifier.semantics {
                            contentDescription = "AI 总开关"
                            stateDescription = if (ui.ai.enabled) "已开启" else "已关闭"
                        }
                    )
                }

                OutlinedTextField(
                    value = ui.ai.baseUrl,
                    onValueChange = { vm.updateAi(baseUrl = it) },
                    label = { Text("网关地址 base_url") },
                    placeholder = { Text("http://192.168.1.10:4000/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (ui.ai.baseUrl.startsWith("http://")) {
                    Text(
                        "当前使用明文 http：仅建议用于本机/局域网网关；公网请改用 https",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = ui.ai.model,
                    onValueChange = { vm.updateAi(model = it) },
                    label = { Text("模型名 model") },
                    placeholder = { Text("如 gpt-4o-mini / claude-3-5-sonnet") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ui.ai.keyInput,
                    onValueChange = { vm.updateAi(keyInput = it) },
                    label = { Text("API Key（加密存储，不进备份）") },
                    placeholder = { Text("已保存：${ui.ai.maskedKey}；留空则保持不变") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                // P33：设计 20.5 要求的超时与温度，此前只在 AiConfig 里存在、界面无法修改
                OutlinedTextField(
                    value = ui.ai.timeoutMs.toString(),
                    onValueChange = { text -> text.toIntOrNull()?.let { vm.updateAi(timeoutMs = it) } },
                    label = { Text("超时 timeout（毫秒，3000–120000）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ui.ai.temperature.toString(),
                    onValueChange = { text -> text.toDoubleOrNull()?.let { vm.updateAi(temperature = it) } },
                    label = { Text("温度 temperature（0.0–2.0）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "配置仅存本机，不进备份，不发往你指定网关以外的任何地址。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { vm.saveAi() }, modifier = Modifier.weight(1f)) { Text("保存配置") }
                    OutlinedButton(onClick = { vm.testAi() }, enabled = !ui.aiBusy, modifier = Modifier.weight(1f)) {
                        Text(if (ui.aiBusy) "连接中…" else "连接测试")
                    }
                }

                if (ui.aiResult.isNotEmpty()) {
                    Text(ui.aiResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                HorizontalDivider()

                Text("AI 出题（补强掌握度最低的知识点，先入草稿）", style = MaterialTheme.typography.labelLarge)
                Text(
                    "当前草稿 ${ui.draftCount} 道。五步质检：结构校验 → 去重 → 来源锚定 → 代码用例结构 → 人工抽检。" +
                        "提示未命中来源锚点或代码题未经离线闸门时不自动放行，需你确认。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // P33：题型选择（设计 7 节 C1–C10 中可由模型结构化产出的七类）
                Text("题型：", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("C1", "C2", "C3", "C4", "C7", "C8", "C9").forEach { type ->
                        FilterChip(
                            selected = ui.aiCardType == type,
                            onClick = { vm.setAiCardType(type) },
                            label = { Text(type) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { vm.generateAi() },
                        enabled = !ui.aiBusy,
                        modifier = Modifier.weight(1f)
                    ) { Text("生成 3 道草稿题") }
                    OutlinedButton(
                        onClick = { vm.publishAiDrafts() },
                        enabled = ui.draftCount > 0,
                        modifier = Modifier.weight(1f)
                    ) { Text("发布全部") }
                }

                // P33：人工抽检——逐条给出警示与「通过 / 退回」，不替用户做事实判断
                if (ui.draftItems.isNotEmpty()) {
                    HorizontalDivider()
                    Text("草稿抽检（${ui.draftItems.size}）", style = MaterialTheme.typography.labelLarge)
                    ui.draftItems.forEach { draft ->
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${draft.type} · ${draft.kpId}", style = MaterialTheme.typography.labelSmall)
                                Text(draft.question.take(100), style = MaterialTheme.typography.bodySmall)
                                Text("答案：${draft.answer.take(60)}", style = MaterialTheme.typography.labelSmall)
                                if (draft.warnings.isEmpty()) {
                                    Text("未发现机器可检问题；事实仍需人工确认", style = MaterialTheme.typography.labelSmall)
                                } else {
                                    draft.warnings.forEach { w ->
                                        Text("需核对：$w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { vm.publishOneDraft(draft.cardId) }) { Text("通过并发布") }
                                    OutlinedButton(onClick = { vm.rejectOneDraft(draft.cardId) }) { Text("退回待修") }
                                }
                            }
                        }
                    }
                }
            }
        }

        }

        // P20 修复：提示条原先排在滚动内容最末尾（AI 卡片之后），用户在备份区点完「导出/恢复」
        // 其实看不到任何反馈——消息被放在了一屏之外。改为固定在屏幕底部浮层，反馈才真的可见。
        if (ui.message.isNotEmpty()) {
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 12.dp),
                action = { TextButton(onClick = { vm.dismiss() }) { Text("知道了") } }
            ) { Text(ui.message) }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("清空学习进度？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("将重置全部知识点掌握度与复习排期，清空战斗记录、成就与每日任务，货币回到初始值。")
                    Text("题库内容与已拥有名士不会被删除，但进度无法恢复。")
                    Text("建议先「导出备份」。", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    vm.resetProgress()
                }) { Text("确认清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("取消") } }
        )
    }

    if (showImport) {
        BalanceImportDialog(
            initial = remember { vm.currentBalanceJson() },
            onDismiss = { showImport = false },
            onConfirm = { json ->
                vm.importBalance(json)
                showImport = false
            }
        )
    }

    // P5：从文件恢复前的确认（先预检再覆盖，避免选错文件把进度冲掉）
    val pending = ui.pendingImport
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { vm.cancelImport() },
            title = { Text("恢复这份备份？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "导出时间：${
                            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(pending.exportedAt))
                        }${if (pending.encrypted) "（已加密备份）" else ""}"
                    )
                    Text("包含 ${pending.kpCount} 个知识点进度、${pending.scholarCount} 位名士")
                    if (pending.srsCount > 0) {
                        Text("含 ${pending.srsCount} 张卡的复习排期（到期时间会一并还原）")
                    }
                    if (pending.questCount > 0) {
                        Text("含 ${pending.questCount} 关领域闯关记录（星级会一并还原）")
                    }
                    if (pending.missingKps > 0) {
                        Text(
                            "其中 ${pending.missingKps} 个知识点本地题库里没有，会被跳过（不影响其它进度）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    pending.warnings.forEach {
                        Text("注意：$it", style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        "恢复会覆盖当前的学习进度与货币，且不可撤销；建议先导出当前进度。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = { TextButton(onClick = { vm.confirmImport() }) { Text("确认恢复") } },
            dismissButton = { TextButton(onClick = { vm.cancelImport() }) { Text("取消") } }
        )
    }

    // P20：导出前可选设口令（留空 = 明文 JSON，保持 P0~P19 的行为不变）
    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("导出备份") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "可给备份设一个口令加密。加密后的文件即使被传到网盘或聊天工具，没有口令也打不开。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = exportPassword,
                        onValueChange = { exportPassword = it },
                        singleLine = true,
                        label = { Text("备份口令（可留空）") },
                        placeholder = { Text("留空则导出明文 JSON") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        if (exportPassword.isBlank()) {
                            "当前：不加密，文件为 .json，可直接用文本编辑器查看。"
                        } else {
                            "当前：加密，文件为 .moyun。口令请自行记牢——忘记后这份备份无法恢复。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (exportPassword.isBlank()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val enc = exportPassword.isNotBlank()
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date())
                    exportName = "moyun-backup-$stamp" + if (enc) ".moyun" else ".json"
                    showExportDialog = false
                    if (enc) exportEncryptedLauncher.launch(exportName) else exportLauncher.launch(exportName)
                }) { Text("选择保存位置") }
            },
            dismissButton = { TextButton(onClick = { showExportDialog = false }) { Text("取消") } }
        )
    }

    // P20：加密备份需要口令才能预检；口令错时留在本框重试，不必重选文件
    val pwdReq = ui.passwordRequest
    if (pwdReq != null) {
        AlertDialog(
            onDismissRequest = { vm.cancelPassword() },
            title = { Text("这份备份已加密") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("输入导出这份备份时设置的口令。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = importPassword,
                        onValueChange = { importPassword = it },
                        singleLine = true,
                        label = { Text("备份口令") },
                        visualTransformation = PasswordVisualTransformation(),
                        isError = pwdReq.error.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pwdReq.error.isNotEmpty()) {
                        Text(pwdReq.error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.submitImportPassword(importPassword) }) { Text("解锁") }
            },
            dismissButton = { TextButton(onClick = { vm.cancelPassword() }) { Text("取消") } }
        )
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // 开关本身没有文本：TalkBack 只能读「开关，已开启」，不知道是哪个设置——
        // 把标题挂到开关上，焦点落在开关时才有意义
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = if (checked) "已开启" else "已关闭"
            }
        )
    }
}

/**
 * 提醒时间选择器（P19-D）。
 * 用「减 / 显示 / 加」而不是 TimePicker 弹窗：提醒只需精确到小时，
 * 加减按钮对 0-23 的闭区间更直观，也便于 TalkBack 逐次播报当前值。
 * 步进是循环的（23 点再加回到 0 点），符合「时间」的心理模型。
 */
@Composable
private fun SettingHourPicker(hour: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("提醒时间", style = MaterialTheme.typography.bodyLarge)
            Text(
                "按本地时区，每小时整点触发；仅在存在到期卡时才通知",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(
            onClick = { onChange(ReminderScheduler.stepHour(hour, -1)) },
            modifier = Modifier.semantics {
                contentDescription = "提醒时间减一小时，当前 ${hour} 点"
            }
        ) { Text("−", style = MaterialTheme.typography.titleLarge) }

        Text(
            "%02d:00".format(hour),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { contentDescription = "当前提醒时间 ${hour} 点" }
        )

        TextButton(
            onClick = { onChange(ReminderScheduler.stepHour(hour, 1)) },
            modifier = Modifier.semantics {
                contentDescription = "提醒时间加一小时，当前 ${hour} 点"
            }
        ) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
private fun BalanceImportDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入数值配置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "只改需要的项，未写的沿用当前值。导入前会校验（稀有度概率之和必须为 1）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 320.dp),
                    textStyle = MaterialTheme.typography.labelSmall,
                    label = { Text("JSON") }
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text("导入并生效") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
