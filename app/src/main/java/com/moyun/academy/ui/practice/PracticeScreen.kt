package com.moyun.academy.ui.practice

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
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.moyun.academy.core.usecase.StartSessionUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 专项练习（E1 保留）：弱项特训 / 题型专练 / 宿敌卡清剿。
 *
 * 练习是**自测**：不计 SRS、不写战绩、不加掌握度（练完待复习数不变）。
 * 已移除：按领域闯关（E4）。
 */
@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val startSession: StartSessionUseCase,
    private val learningDao: com.moyun.academy.core.data.room.dao.LearningDao
) : ViewModel() {

    /** 实际有内容的领域（从知识点反推，不写死名单）。 */
    private val _domains = kotlinx.coroutines.flow.MutableStateFlow<List<Pair<Domain, Int>>>(emptyList())
    val domains: kotlinx.coroutines.flow.StateFlow<List<Pair<Domain, Int>>> = _domains

    init {
        viewModelScope.launch {
            runCatching {
                learningDao.allKps()
                    .groupBy { Domain.from(it.domainPath.take(2)) }
                    .toList()
                    .sortedBy { it.first.ordinal }
                    .map { (d, list) -> d to list.size }
            }.onSuccess { _domains.value = it }
        }
    }

    /** 练习配置暂存，由答题页读取后开局。 */
    data class Config(
        val strategy: StartSessionUseCase.PickStrategy,
        val limit: Int,
        val domain: Domain?,
        val type: CardType?
    )

    var pending: Config? = null
        private set

    fun prepare(strategy: StartSessionUseCase.PickStrategy, limit: Int, domain: Domain?, type: CardType?) {
        pending = Config(strategy, limit, domain, type)
    }
}

@Composable
fun PracticeScreen(
    onStart: (StartSessionUseCase.PickStrategy, Int, Domain?) -> Unit,
    onBack: () -> Unit,
    vm: PracticeViewModel = hiltViewModel()
) {
    var limit by remember { mutableStateOf(5) }
    var strategy by remember { mutableStateOf(StartSessionUseCase.PickStrategy.WEAK_KP) }
    var domain by remember { mutableStateOf<Domain?>(null) }
    var type by remember { mutableStateOf<CardType?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("返回") }
            Spacer(Modifier.weight(1f))
            Text("专项练习", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))

        Text("选择策略", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        listOf(
            StartSessionUseCase.PickStrategy.WEAK_KP to "弱项特训（掌握度最低优先）",
            StartSessionUseCase.PickStrategy.BY_TYPE to "题型专练",
            StartSessionUseCase.PickStrategy.NEMESIS to "宿敌卡清剿（错得最多的先练）"
        ).forEach { (s, label) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = strategy == s, onClick = { strategy = s })
                Text(label, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("题数：$limit", style = MaterialTheme.typography.titleSmall)
        Slider(
            value = limit.toFloat(),
            onValueChange = { limit = it.toInt().coerceIn(3, 20) },
            valueRange = 3f..20f,
            steps = 16
        )

        Spacer(Modifier.height(16.dp))
        Text("按领域出题", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "不选则覆盖全部领域；选定后只从该领域出题",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        val domainList by vm.domains.collectAsState()
        Column {
            // 「全部领域 + 八领域」按三列排布
            (listOf<Pair<Domain?, String>>(null to "全部领域") +
                domainList.map { (d, n) -> d as Domain? to "${d.code} ${d.label} ($n)" })
                .chunked(2)
                .forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (d, label) ->
                            val selected = domain == d
                            FilterChip(
                                selected = selected,
                                onClick = { domain = if (selected) null else d },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                }
        }

        if (strategy == StartSessionUseCase.PickStrategy.BY_TYPE) {
            Spacer(Modifier.height(12.dp))
            Text("题型", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            FlowRowSimple(CardType.entries.map { it to it.label() }) { picked ->
                type = if (type == picked) null else picked
            }
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                vm.prepare(strategy, limit, domain, type)
                onStart(strategy, limit, domain)
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = strategy != StartSessionUseCase.PickStrategy.BY_TYPE || type != null
        ) { Text("开始练习（自测，不计入排期）") }
    }
}

/** 简易流式标签（避免引入 FlowRow 实验 API）。 */
@Composable
private fun <T> FlowRowSimple(items: List<Pair<T, String>>, onPick: (T) -> Unit) {
    Column {
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (v, label) ->
                    OutlinedButton(onClick = { onPick(v) }, modifier = Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.labelSmall)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

private fun CardType.label(): String = when (this) {
    CardType.SINGLE_CHOICE -> "单选"
    CardType.MULTIPLE_CHOICE -> "多选"
    CardType.TRUE_FALSE -> "判断"
    CardType.FILL_BLANK -> "填空"
    CardType.MATCHING -> "匹配"
    CardType.ORDERING -> "排序"
    CardType.CODE_FILL -> "代码填空"
    CardType.CODE_OUTPUT -> "代码输出"
    CardType.SCENARIO -> "情景"
    CardType.CODE_IMPL -> "代码实现"
}
