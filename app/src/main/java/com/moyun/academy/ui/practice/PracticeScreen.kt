package com.moyun.academy.ui.practice

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.StartBattleUseCase

/**
 * 专项练习配置页（P6）：范围 × 策略 × 题数。
 *
 * 与日常复习的本质区别：练习**不计 SRS / 不写战斗记录 / 不加掌握度**——
 * 它是「面试自测」，答错不该消耗复习排期，答对也不该虚增真实进度。
 */
@Composable
fun PracticeScreen(
    onStart: () -> Unit,
    onOpenDecks: () -> Unit = {},
    vm: PracticeViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("专项练习", style = MaterialTheme.typography.titleLarge)
        Text(
            "自测模式：作答不计复习排期、不入战斗记录、不加掌握度。想真正修复一道错题，去「错题本」重练。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // P22：自选卡组入口——临时筛选之外，还需要「攒下来反复刷同一批」的路径
        OutlinedCard(
            onClick = onOpenDecks,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("我的卡组", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "把要一起攻的知识点攒成一个组（如「操作系统-进程调度」），随时反复刷",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text("›", style = MaterialTheme.typography.titleLarge)
            }
        }

        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("范围", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = ui.domain == null,
                        onClick = { vm.setDomain(null) },
                        label = { Text("全部") }
                    )
                    // 由实际内容反推可用领域（P19-K）。
                    // 此前这里逐个写死了 D3 与 D6 两个 FilterChip，D2 的 167 个知识点
                    // 在专项练习里根本选不到——同一个模式在本项目已出现第五次。
                    ui.availableDomains.forEach { d ->
                        FilterChip(
                            selected = ui.domain == d,
                            onClick = { vm.setDomain(d) },
                            label = { Text(d.label) }
                        )
                    }
                }

                Text("策略", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StrategyRow(
                        title = "弱项特训",
                        desc = "从掌握度最低的知识点出题，专啃没学会的",
                        selected = ui.strategy == StartBattleUseCase.PickStrategy.WEAK_KP,
                        onClick = { vm.setStrategy(StartBattleUseCase.PickStrategy.WEAK_KP) }
                    )
                    StrategyRow(
                        title = "题型专练",
                        desc = "只练选定的题型，面试突击某一类题",
                        selected = ui.strategy == StartBattleUseCase.PickStrategy.BY_TYPE,
                        onClick = { vm.setStrategy(StartBattleUseCase.PickStrategy.BY_TYPE) }
                    )
                    StrategyRow(
                        title = "宿敌卡清剿",
                        desc = "只出答错过的卡，错得最多的排最前",
                        selected = ui.strategy == StartBattleUseCase.PickStrategy.NEMESIS,
                        onClick = { vm.setStrategy(StartBattleUseCase.PickStrategy.NEMESIS) }
                    )
                }

                if (ui.strategy == StartBattleUseCase.PickStrategy.BY_TYPE) {
                    Text("题型", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PRACTICE_TYPES.forEach { t ->
                            FilterChip(
                                selected = ui.type == t,
                                onClick = { vm.setType(t) },
                                label = { Text(typeLabel(t)) }
                            )
                        }
                    }
                }

                Text("题数", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10).forEach { n ->
                        FilterChip(
                            selected = ui.limit == n,
                            onClick = { vm.setLimit(n) },
                            label = { Text("$n 题") }
                        )
                    }
                }
            }
        }

        Button(
            onClick = { if (vm.start()) onStart() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            enabled = ui.ready
        ) {
            Text("开始练习", fontWeight = FontWeight.Bold)
        }
        if (!ui.ready) {
            Text(
                ui.readyHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

/** 练习可选的题型子集：主观类（C7/C8/C9）与代码输出依赖 AI/文本判定，练习里保留完整体验。 */
private val PRACTICE_TYPES = listOf(
    CardType.SINGLE_CHOICE, CardType.MULTIPLE_CHOICE, CardType.TRUE_FALSE,
    CardType.FILL_BLANK, CardType.MATCHING, CardType.ORDERING, CardType.CODE_IMPL
)

private fun typeLabel(t: CardType): String = when (t) {
    CardType.SINGLE_CHOICE -> "单选"
    CardType.MULTIPLE_CHOICE -> "多选"
    CardType.TRUE_FALSE -> "判断"
    CardType.FILL_BLANK -> "填空"
    CardType.MATCHING -> "匹配"
    CardType.ORDERING -> "排序"
    CardType.CODE_FILL -> "代码填空"
    CardType.CODE_OUTPUT -> "代码输出"
    CardType.SCENARIO -> "情景分析"
    CardType.CODE_IMPL -> "代码实现"
}

@Composable
private fun StrategyRow(title: String, desc: String, selected: Boolean, onClick: () -> Unit) {
    OutlinedCard(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
