package com.moyun.academy.ui.practice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.StartSessionUseCase
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.MoyunTopBar
import com.moyun.academy.ui.components.PillButton
import com.moyun.academy.ui.components.Pressable
import com.moyun.academy.ui.components.SectionHeader
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace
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

/**
 * 专项练习（表单页骨架）：标题 + 分组输入 + 底部固定主按钮。
 * 策略是「三选一」的整行卡片，不再用 RadioButton；领域/题型是胶囊筛选。
 */
@Composable
fun PracticeScreen(
    onStart: (StartSessionUseCase.PickStrategy, Int, Domain?, CardType?) -> Unit,
    onBack: () -> Unit,
    vm: PracticeViewModel = hiltViewModel()
) {
    var limit by remember { mutableStateOf(5) }
    var strategy by remember { mutableStateOf(StartSessionUseCase.PickStrategy.WEAK_KP) }
    var domain by remember { mutableStateOf<Domain?>(null) }
    var type by remember { mutableStateOf<CardType?>(null) }
    val domainList by vm.domains.collectAsState()

    Column(Modifier.fillMaxSize()) {
        MoyunTopBar(title = "专项练习", onBack = onBack)

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = MSpace.gutter.dp)
        ) {
            // ── 策略 ──
            SectionHeader("选择策略")
            GlassSurface(tier = GlassTier.card) {
                StrategyRow("弱项特训", "掌握度最低的知识点优先", strategy == StartSessionUseCase.PickStrategy.WEAK_KP) {
                    strategy = StartSessionUseCase.PickStrategy.WEAK_KP
                }
                StrategyRow("题型专练", "只做某一类题", strategy == StartSessionUseCase.PickStrategy.BY_TYPE) {
                    strategy = StartSessionUseCase.PickStrategy.BY_TYPE
                }
                StrategyRow("宿敌卡清剿", "错得最多的先练", strategy == StartSessionUseCase.PickStrategy.NEMESIS) {
                    strategy = StartSessionUseCase.PickStrategy.NEMESIS
                }
            }

            Spacer(Modifier.height(MSpace.xxl.dp))

            // ── 题数与范围 ──
            SectionHeader("题数与范围")
            GlassSurface(tier = GlassTier.card) {
                Column(Modifier.padding(MSpace.lg.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "题数",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "$limit",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = limit.toFloat(),
                        onValueChange = { limit = it.toInt().coerceIn(3, 20) },
                        valueRange = 3f..20f,
                        steps = 16
                    )

                    Spacer(Modifier.height(MSpace.md.dp))
                    Text(
                        "按领域出题",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "不选则覆盖全部领域",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalMoyunSurfaces.current.textTertiary
                    )
                    Spacer(Modifier.height(MSpace.sm.dp))
                    val entries = listOf<Pair<Domain?, String>>(null to "全部领域") +
                        domainList.map { (d, n) -> d as Domain? to d.label }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        entries.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { (d, label) ->
                                    PillChip(
                                        text = label,
                                        selected = domain == d,
                                        modifier = Modifier.weight(1f)
                                    ) { domain = if (domain == d) null else d }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (strategy == StartSessionUseCase.PickStrategy.BY_TYPE) {
                        Spacer(Modifier.height(MSpace.lg.dp))
                        Text(
                            "题型",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(MSpace.sm.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CardType.entries.chunked(3).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    row.forEach { t ->
                                        PillChip(
                                            text = t.label(),
                                            selected = type == t,
                                            modifier = Modifier.weight(1f)
                                        ) { type = if (type == t) null else t }
                                    }
                                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(MSpace.xxl.dp))
        }

        // 底部固定主按钮（键盘/滚动都不影响）
        Column(Modifier.padding(horizontal = MSpace.gutter.dp, vertical = MSpace.md.dp)) {
            PillButton(
                text = "开始练习",
                onClick = {
                    vm.prepare(strategy, limit, domain, type)
                    // 题型必须一起传下去：BY_TYPE 的 Params.typeFilter 是必填
                    onStart(strategy, limit, domain, type)
                },
                enabled = strategy != StartSessionUseCase.PickStrategy.BY_TYPE || type != null
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "自测不计入复习排期",
                style = MaterialTheme.typography.labelSmall,
                color = LocalMoyunSurfaces.current.textTertiary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** 一整行的策略选择：选中时左侧出现主色圆点，行底淡主色。 */
@Composable
private fun StrategyRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    val s = LocalMoyunSurfaces.current
    Pressable(onClick = onClick) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = MSpace.lg.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(if (selected) 10.dp else 8.dp)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary else s.hairline,
                            CircleShape
                        )
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = s.textTertiary)
            }
        }
    }
}

/** 胶囊筛选：选中 = 淡主色底 + 主色文字。 */
@Composable
private fun PillChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val s = LocalMoyunSurfaces.current
    Pressable(onClick = onClick, modifier = modifier) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MShape.pill,
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else s.cardFill,
            border = BorderStroke(0.5.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else s.hairline)
        ) {
            Box(Modifier.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                Text(
                    text,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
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
