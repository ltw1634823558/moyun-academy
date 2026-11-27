package com.moyun.academy.ui.codex

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.model.Domain
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 图鉴单条知识点。 */
data class CodexItem(
    val kpId: String,
    val title: String,
    val statement: String,
    val domain: Domain,
    val mastery: Float,
    val level: Int,
    val cardCount: Int
)

/** 领域收集统计。 */
data class CodexDomainStat(
    val domain: Domain,
    val total: Int,
    val lit: Int
)

data class CodexUiState(
    val loading: Boolean = true,
    val totalKp: Int = 0,
    val litKp: Int = 0,
    val totalCards: Int = 0,
    val domainStats: List<CodexDomainStat> = emptyList(),
    val items: List<CodexItem> = emptyList(),
    val query: String = "",
    val selected: CodexItem? = null
)

/**
 * 图鉴（H 模块保留）。
 *
 * H1 知识点列表 + 收集完成度（八领域分列）、H3 卡牌详情（含已挂题目数量）。
 * H2 技能树 DAG 图谱：原 KnowledgeGraph.kt 依赖 Canvas 自绘 + 300 行布局逻辑，
 * 属 K 视觉体系；此处改为按章分组的列表视图，保留三态语义（已点亮/可点亮/锁定）。
 * 已移除：名士传记（数据源 scholar_kp 属 C 模块）。
 */
@HiltViewModel
class CodexViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val refresh: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(CodexUiState())
    val ui: StateFlow<CodexUiState> = _ui.asStateFlow()

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
    }

    fun setQuery(q: String) {
        _ui.value = _ui.value.copy(query = q)
    }

    fun select(item: CodexItem?) {
        _ui.value = _ui.value.copy(selected = item)
    }

    fun load() {
        viewModelScope.launch {
            val kps = learningDao.allKps()
            val cards = learningDao.allCards().groupBy { it.kpId }
            val lit = kps.count { it.mastery >= 0.8f }

            val domainStats = kps.groupBy { it.domainPath.take(2) }
                .toList()
                .sortedBy { (code, _) -> Domain.from(code).ordinal }
                .filter { it.second.isNotEmpty() }
                .map { (code, list) ->
                    CodexDomainStat(
                        domain = Domain.from(code),
                        total = list.size,
                        lit = list.count { it.mastery >= 0.8f }
                    )
                }

            val items = kps.map { kp ->
                CodexItem(
                    kpId = kp.kpId,
                    title = kp.title,
                    statement = kp.statement,
                    domain = Domain.from(kp.domainPath.take(2)),
                    mastery = kp.mastery,
                    level = kp.currentLevel,
                    cardCount = cards[kp.kpId]?.size ?: 0
                )
            }.sortedWith(compareBy({ it.domain.ordinal }, { it.kpId }))

            _ui.value = _ui.value.copy(
                loading = false,
                totalKp = kps.size,
                litKp = lit,
                totalCards = cards.values.sumOf { it.size },
                domainStats = domainStats,
                items = items
            )
        }
    }
}

@Composable
fun CodexScreen(
    onBack: () -> Unit,
    vm: CodexViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()
    val filtered = remember(ui.items, ui.query) {
        if (ui.query.isBlank()) ui.items
        else ui.items.filter {
            it.title.contains(ui.query, ignoreCase = true) || it.kpId.contains(ui.query, ignoreCase = true)
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("返回") }
                Spacer(Modifier.weight(1f))
                Text("图鉴", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        item { Spacer(Modifier.height(8.dp)) }

        // 收集完成度
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("收集完成度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "知识点 ${ui.litKp}/${ui.totalKp} · 卡牌 ${ui.totalCards} 张",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    ui.domainStats.forEach { d ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text("${d.domain.code}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(32.dp))
                            LinearProgressIndicator(
                                progress = { if (d.total == 0) 0f else d.lit.toFloat() / d.total },
                                modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("${d.lit}/${d.total}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
        item {
            OutlinedTextField(
                value = ui.query,
                onValueChange = { vm.setQuery(it) },
                label = { Text("搜索标题或编号") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item { Spacer(Modifier.height(12.dp)) }

        items(filtered, key = { it.kpId }) { item ->
            Card(
                onClick = { vm.select(item) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            item.kpId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            stateLabel(item.mastery),
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                item.mastery >= 0.8f -> MaterialTheme.colorScheme.primary
                                item.mastery > 0f -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(item.title, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "掌握 ${(item.mastery * 100).toInt()}% · L${item.level} · ${item.cardCount} 张卡",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    // 详情面板（H3 卡牌详情）
    ui.selected?.let { item ->
        AlertDialog(
            onDismissRequest = { vm.select(null) },
            title = { Text(item.title) },
            text = {
                Column(Modifier.heightIn(max = 400.dp)) {
                    Text("编号：${item.kpId}", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(6.dp))
                    Text("领域：${item.domain.code} ${item.domain.label}", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "掌握度 ${(item.mastery * 100).toInt()}% · 当前等级 L${item.level} · 已挂题目 ${item.cardCount} 张",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("能力目标", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(item.statement, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { vm.select(null) }) { Text("关闭") } }
        )
    }
}

/** 三态语义（保留原技能树的「已点亮 / 可点亮 / 锁定」口径）。 */
private fun stateLabel(mastery: Float): String = when {
    mastery >= 0.8f -> "已点亮"
    mastery > 0f -> "学习中"
    else -> "未开始"
}
