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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.domain.DiagnosisEngine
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

/**
 * 专项练习（E1 保留）：弱项特训 / 题型专练 / 宿敌卡清剿。
 *
 * 练习是**自测**：不计复习排期，但计入掌握度与知识点点亮（做完待复习数不变）。
 * 已移除：按领域闯关（E4）。
 */
@HiltViewModel
class PracticeViewModel @Inject constructor(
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
}

/**
 * 别处带到练习页的预填配置（目前只有统计页的学习诊断）。
 * 只填表单，最终仍由用户点「开始练习」。跨页面传递时序列化成 JSON 字符串。
 */
@Serializable
data class PracticePreset(
    val strategyName: String,
    val limit: Int = PRESET_LIMIT,
    val domainName: String? = null,
    val typeName: String? = null
) {
    companion object {
        /** 按诊断建议专练：题量比默认的 5 题多一点，一轮下来才够形成手感。 */
        const val PRESET_LIMIT = 10

        /** 诊断建议 → 表单预填。DAILY 不是专项练习，返回 null（只打开练习页，不预填）。 */
        fun from(r: DiagnosisEngine.Recommendation): PracticePreset? = when (r.action) {
            DiagnosisEngine.Action.WEAK_KP -> PracticePreset(
                strategyName = StartSessionUseCase.PickStrategy.WEAK_KP.name,
                domainName = r.domain?.name
            )
            DiagnosisEngine.Action.BY_TYPE -> r.type?.let {
                PracticePreset(strategyName = StartSessionUseCase.PickStrategy.BY_TYPE.name, typeName = it.name)
            }
            DiagnosisEngine.Action.DAILY -> null
        }
    }
}

/**
 * 专项练习（表单页骨架）：标题 + 分组输入 + 底部固定主按钮。
 * 策略是「三选一」的整行卡片，不再用 RadioButton；领域/题型是胶囊筛选。
 *
 * 表单状态用 rememberSaveable：旋转 / 进程重建后用户选好的策略、领域、题数都在。
 */
@Composable
fun PracticeScreen(
    onStart: (StartSessionUseCase.PickStrategy, Int, Domain?, CardType?) -> Unit,
    onBack: () -> Unit,
    vm: PracticeViewModel = hiltViewModel(),
    /** 预填配置（[PracticePreset] 的 JSON），由统计页诊断写入；进入后消费一次。 */
    presetJson: String? = null,
    onPresetConsumed: () -> Unit = {}
) {
    var limit by rememberSaveable { mutableIntStateOf(5) }
    var strategyName by rememberSaveable { mutableStateOf(StartSessionUseCase.PickStrategy.WEAK_KP.name) }
    var domainName by rememberSaveable { mutableStateOf<String?>(null) }
    var typeName by rememberSaveable { mutableStateOf<String?>(null) }
    // 预填来源的提示语；用户一动表单就撤掉
    var presetNote by rememberSaveable { mutableStateOf<String?>(null) }
    val domainList by vm.domains.collectAsState()

    val strategy = strategyOf(strategyName)
    val domain = domainName?.let { n -> Domain.entries.firstOrNull { it.name == n } }
    val type = typeName?.let { n -> CardType.entries.firstOrNull { it.name == n } }

    LaunchedEffect(presetJson) {
        val p = presetJson?.let { runCatching { Json.decodeFromString(PracticePreset.serializer(), it) }.getOrNull() }
            ?: return@LaunchedEffect
        strategyName = strategyOf(p.strategyName).name
        limit = p.limit.coerceIn(MIN_LIMIT, MAX_LIMIT)
        domainName = p.domainName
        typeName = p.typeName
        presetNote = "已按学习诊断的建议预填，可以直接开始，也可以自己调整"
        onPresetConsumed()
    }

    Column(Modifier.fillMaxSize()) {
        MoyunTopBar(title = "专项练习", onBack = onBack)

        presetNote?.let { note ->
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = MSpace.gutter.dp, vertical = MSpace.xs.dp)
            )
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = MSpace.gutter.dp)
        ) {
            // ── 策略 ──
            SectionHeader("选择策略")
            GlassSurface(tier = GlassTier.card) {
                StrategyRow("弱项特训", "掌握度最低的知识点优先", strategy == StartSessionUseCase.PickStrategy.WEAK_KP) {
                    strategyName = StartSessionUseCase.PickStrategy.WEAK_KP.name
                    presetNote = null
                }
                StrategyRow("题型专练", "只做某一类题", strategy == StartSessionUseCase.PickStrategy.BY_TYPE) {
                    strategyName = StartSessionUseCase.PickStrategy.BY_TYPE.name
                    presetNote = null
                }
                StrategyRow("宿敌卡清剿", "错得最多的先练", strategy == StartSessionUseCase.PickStrategy.NEMESIS) {
                    strategyName = StartSessionUseCase.PickStrategy.NEMESIS.name
                    presetNote = null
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
                        onValueChange = {
                            limit = it.toInt().coerceIn(MIN_LIMIT, MAX_LIMIT)
                            presetNote = null
                        },
                        valueRange = MIN_LIMIT.toFloat()..MAX_LIMIT.toFloat(),
                        steps = MAX_LIMIT - MIN_LIMIT - 1,
                        modifier = Modifier.semantics { contentDescription = "题数" }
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
                                    ) {
                                        domainName = if (domain == d) null else d?.name
                                        presetNote = null
                                    }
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
                                        ) {
                                            typeName = if (type == t) null else t.name
                                            presetNote = null
                                        }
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
                onClick = { onStart(strategy, limit, domain, type) },
                enabled = strategy != StartSessionUseCase.PickStrategy.BY_TYPE || type != null
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "自测计入掌握度与点亮，但不改变复习排期",
                style = MaterialTheme.typography.labelSmall,
                color = LocalMoyunSurfaces.current.textTertiary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** 题数滑块的范围。 */
private const val MIN_LIMIT = 3
private const val MAX_LIMIT = 20

/** 存下来的策略名认不出（旧版本写入的）就退回弱项特训，不让页面崩。 */
private fun strategyOf(name: String): StartSessionUseCase.PickStrategy =
    StartSessionUseCase.PickStrategy.entries.firstOrNull { it.name == name }
        ?: StartSessionUseCase.PickStrategy.WEAK_KP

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
