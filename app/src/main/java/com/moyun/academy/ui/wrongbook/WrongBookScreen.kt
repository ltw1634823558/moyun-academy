package com.moyun.academy.ui.wrongbook

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.ManualWrongEntity
import com.moyun.academy.core.data.toCard
import com.moyun.academy.core.domain.AnswerEvaluator
import com.moyun.academy.core.model.CardType
import com.moyun.academy.ui.components.EmptyView
import com.moyun.academy.ui.components.FadeSlideIn
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.MoyunTopBar
import com.moyun.academy.ui.components.PillButton
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.tabular
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 错题本条目。
 *
 * [manual] 区分来源：自动项（答错过）不能手动删，手动项（用户自己钉的）可以。
 * 两条路径共享同一个列表，因为用户眼里它们都是「我要盯着的题」。
 *
 * 从列表点进详情还需要：知识点出处、参考答案、解析、掌握度/等级——
 * 这些在列表里不展示，但详情页要能「顺着题目回到知识点」。
 */
data class WrongItem(
    val cardId: String,
    val kpId: String,
    val kpTitle: String,
    val question: String,
    val lapses: Int,
    val manual: Boolean = false,
    val typeLabel: String = "",
    val answerText: String = "",
    val explanation: String = "",
    val mastery: Float = 0f,
    val level: Int = 1
)

/** 错题本「重练」的单局上限：题再多也要能在一次坐下来练完，剩下的下一局接着来。 */
const val WRONG_REPRACTICE_LIMIT: Int = 20

data class WrongBookUiState(
    val loading: Boolean = true,
    val items: List<WrongItem> = emptyList(),
    val message: String? = null
)

/**
 * 错题本。
 *
 * 两个来源取并集：
 *  ① 自动收集（`srs_states.lapses > 0`）——答错过的卡，只能靠重练答对移出，
 *     不提供手动删除：删一行 SRS 会让排期与真实答题历史脱节。
 *  ② 手动加入（`manual_wrong` 表，v10）——用户显式钉进来的题，答对了也留在本子里
 *     （「我现在会做但容易忘」是真实需求），可随时移出。
 *
 * 一键重练仍走**真实复习结算**，答对修复排期。
 */
@HiltViewModel
class WrongBookViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val refresh: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(WrongBookUiState())
    val ui: StateFlow<WrongBookUiState> = _ui.asStateFlow()

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            runCatching {
                val auto = learningDao.nemesisCards()
                val manual = learningDao.manualWrongCards()
                val srs = learningDao.allSrs().associateBy { it.cardId }
                val kps = learningDao.allKps()
                val kpById = kps.associateBy { it.kpId }
                val manualIds = manual.map { it.cardId }.toSet()

                fun row(card: CardEntity, isManual: Boolean): WrongItem {
                    val kp = kpById[card.kpId]
                    // 判分器需要领域 Card 才能把「正确项下标」变成可读答案；
                    // 解析失败就退回数据库里的原始 answer，详情页不至于空白。
                    val detail = runCatching { card.toCard(kpById) }.getOrNull()
                    val answerText = when (detail?.type) {
                        CardType.MATCHING -> AnswerEvaluator.matchingTextOf(detail)
                        CardType.ORDERING -> AnswerEvaluator.orderingTextOf(detail)
                        null -> card.answer
                        else -> AnswerEvaluator.correctTextOf(detail)
                    }
                    return WrongItem(
                        cardId = card.cardId,
                        kpId = card.kpId,
                        kpTitle = kp?.title ?: card.kpId,
                        question = card.question,
                        lapses = srs[card.cardId]?.lapses ?: 0,
                        manual = isManual,
                        typeLabel = detail?.type?.let { AnswerEvaluator.typeLabel(it) }.orEmpty(),
                        answerText = answerText,
                        explanation = card.explanation,
                        mastery = kp?.mastery ?: 0f,
                        level = kp?.currentLevel ?: 1
                    )
                }

                // 同一张卡两边都有时只显示一次，标成手动——可删除的那个语义更贴近用户意图。
                val merged = buildList {
                    manual.forEach { add(row(it, true)) }
                    auto.filter { it.cardId !in manualIds }.forEach { add(row(it, false)) }
                }.sortedWith(compareByDescending<WrongItem> { it.manual }.thenByDescending { it.lapses })

                _ui.value = WrongBookUiState(loading = false, items = merged)
            }.onFailure { e ->
                _ui.value = WrongBookUiState(loading = false, message = e.message ?: "读取错题失败")
            }
        }
    }

    /** 手动移出（只对手动项开放；自动项在界面上不提供该入口）。 */
    fun removeManual(cardId: String) {
        viewModelScope.launch {
            runCatching { learningDao.removeManualWrong(cardId) }
            load()
        }
    }

    /** 把自动项「钉住」：之后即使重练答对，也仍留在本子里。 */
    fun pin(cardId: String) {
        viewModelScope.launch {
            runCatching {
                learningDao.addManualWrong(ManualWrongEntity(cardId, System.currentTimeMillis()))
            }
            load()
        }
    }
}

/**
 * 错题本（列表页 + 详情弹层）。
 *
 * 需求：错题可单点查看，详情里必须给**知识点出处**，并能直接跳到该知识点的讲解页复习。
 * 因此列表行可点，弹层里给「去复习这个知识点」主按钮——一条路从「这题我错了」走到「这块知识我没掌握」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WrongBookScreen(
    onStartPractice: (List<String>) -> Unit,
    onBack: () -> Unit,
    /** 跳到知识点讲解页（p17 讲解 → 测验）。 */
    onOpenKp: (String, String) -> Unit = { _, _ -> },
    vm: WrongBookViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()
    val s = LocalMoyunSurfaces.current
    // 详情弹层始终取列表里的最新一条：钉住之后列表会刷新，弹层里的状态要跟着变。
    // 以前存的是点开那一刻的快照，钉完还写着「钉住」，看起来像没生效。
    var detailCardId by remember { mutableStateOf<String?>(null) }
    val detail = ui.items.firstOrNull { it.cardId == detailCardId }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val capped = ui.items.size > WRONG_REPRACTICE_LIMIT

    Column(Modifier.fillMaxSize()) {
        MoyunTopBar(title = "错题本", onBack = onBack)

        if (ui.items.isEmpty()) {
            // 读取失败以前也显示「还没有错题」，会让人以为错题都丢了
            EmptyView(
                title = when {
                    ui.loading -> "正在读取…"
                    ui.message != null -> "错题本读取失败"
                    else -> "还没有错题"
                },
                message = when {
                    ui.loading -> null
                    ui.message != null -> ui.message
                    else -> "答错的卡会自动收进来；答题时也能手动钉住任意一题"
                },
                icon = Icons.Rounded.Bookmarks,
                actionLabel = if (!ui.loading && ui.message != null) "重试" else null,
                onAction = if (!ui.loading && ui.message != null) ({ vm.load() }) else null
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = MSpace.gutter.dp, end = MSpace.gutter.dp,
                    top = MSpace.xs.dp, bottom = MSpace.xxl.dp
                ),
                verticalArrangement = Arrangement.spacedBy(MSpace.sm.dp)
            ) {
                item {
                    Column {
                        Text(
                            "${ui.items.size}",
                            style = MaterialTheme.typography.displaySmall.tabular,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "道题在盯着你",
                            style = MaterialTheme.typography.bodySmall,
                            color = s.textTertiary
                        )
                        Spacer(Modifier.height(MSpace.md.dp))
                        Text(
                            "点开任意一题能看到出处，也能直接回去复习对应知识点",
                            style = MaterialTheme.typography.labelSmall,
                            color = s.textTertiary
                        )
                        Spacer(Modifier.height(MSpace.lg.dp))
                        // 题目多于一局上限时如实说：按钮写着「全部」却只练 20 题，会让人以为剩下的丢了
                        PillButton(
                            text = if (capped) "重练其中 $WRONG_REPRACTICE_LIMIT 题" else "重练全部",
                            onClick = { onStartPractice(ui.items.map { it.cardId }) }
                        )
                        if (capped) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "错题较多，一局最多练 $WRONG_REPRACTICE_LIMIT 题；练完回来再点一次接着练",
                                style = MaterialTheme.typography.labelSmall,
                                color = s.textTertiary
                            )
                        }
                        Spacer(Modifier.height(MSpace.md.dp))
                    }
                }
                items(ui.items, key = { it.cardId }) { item ->
                    FadeSlideIn {
                        GlassSurface(tier = GlassTier.card, onClick = { detailCardId = item.cardId }) {
                            Column(Modifier.padding(MSpace.lg.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        item.kpTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    PinAction(if (item.manual) "移出" else "钉住") {
                                        if (item.manual) vm.removeManual(item.cardId) else vm.pin(item.cardId)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    item.question,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    when {
                                        item.manual && item.lapses > 0 -> "手动收藏 · 答错 ${item.lapses} 次"
                                        item.manual -> "手动收藏 · 尚未答错"
                                        else -> "答错 ${item.lapses} 次"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.lapses > 0) MaterialTheme.colorScheme.error else s.textTertiary
                                )
                            }
                        }
                    }
                }
                ui.message?.let {
                    item {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    detail?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { detailCardId = null },
            sheetState = sheetState,
            containerColor = s.sheetFill,
            shape = MShape.sheet
        ) {
            WrongDetailSheet(
                item = item,
                onOpenKp = {
                    detailCardId = null
                    onOpenKp(item.kpId, item.kpTitle)
                },
                onRetry = {
                    detailCardId = null
                    onStartPractice(listOf(item.cardId))
                },
                onRemove = {
                    detailCardId = null
                    vm.removeManual(item.cardId)
                },
                onPin = { vm.pin(item.cardId) }
            )
        }
    }
}

/** 「钉住 / 移出」小动作：字不大，但点按区要够手指，并且先 clip 再 clickable 才整块点得到。 */
@Composable
private fun PinAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(MShape.pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    )
}

/** 错题详情：题干 → 参考答案 → 知识点出处 → 两个动作。 */
@Composable
private fun WrongDetailSheet(
    item: WrongItem,
    onOpenKp: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onPin: () -> Unit
) {
    val s = LocalMoyunSurfaces.current
    Column(Modifier.fillMaxWidth().padding(horizontal = MSpace.xl.dp).padding(bottom = MSpace.xxl.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.typeLabel.isNotBlank()) {
                Text(
                    item.typeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                when {
                    item.manual && item.lapses > 0 -> "手动收藏 · 答错 ${item.lapses} 次"
                    item.manual -> "手动收藏 · 尚未答错"
                    else -> "答错 ${item.lapses} 次"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (item.lapses > 0) MaterialTheme.colorScheme.error else s.textTertiary,
                modifier = Modifier.weight(1f)
            )
            PinAction(if (item.manual) "移出" else "钉住") { if (item.manual) onRemove() else onPin() }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            item.question,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(Modifier.height(MSpace.lg.dp))
        GlassSurface(tier = GlassTier.card) {
            Column(Modifier.padding(MSpace.lg.dp)) {
                Text(
                    "参考答案",
                    style = MaterialTheme.typography.labelSmall,
                    color = s.textTertiary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    item.answerText.ifBlank { "（这道题没有参考答案）" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (item.explanation.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "解析",
                        style = MaterialTheme.typography.labelSmall,
                        color = s.textTertiary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(MSpace.md.dp))
        // 知识点出处：这就是需求里「错题点进去要有出处，且能直接索引过去」的那一条
        GlassSurface(tier = GlassTier.card, onClick = onOpenKp) {
            Row(
                Modifier.fillMaxWidth().padding(MSpace.lg.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "知识点出处",
                        style = MaterialTheme.typography.labelSmall,
                        color = s.textTertiary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.kpTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${item.kpId} · 掌握 ${(item.mastery * 100).toInt()}% · L${item.level}",
                        style = MaterialTheme.typography.labelSmall.tabular,
                        color = s.textTertiary
                    )
                }
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(20.dp)
                )
            }
        }

        Spacer(Modifier.height(MSpace.lg.dp))
        PillButton("去复习这个知识点", onClick = onOpenKp)
        Spacer(Modifier.height(MSpace.sm.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(MSpace.sm.dp)) {
            PillButton(
                "重练这题",
                onClick = onRetry,
                primary = false,
                modifier = Modifier.weight(1f)
            )
            if (item.manual) {
                PillButton(
                    "移出",
                    onClick = onRemove,
                    primary = false,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
