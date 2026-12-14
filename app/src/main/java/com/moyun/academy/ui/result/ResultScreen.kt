package com.moyun.academy.ui.result

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.PillButton
import com.moyun.academy.ui.components.SectionHeader
import com.moyun.academy.ui.study.SettleUi
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MSpace
import com.moyun.academy.ui.theme.MoyunPalette
import com.moyun.academy.ui.theme.tabular

/**
 * 结算页（详情页骨架）：一个主角（正确率）+ 一行统计 + 逐题结果 + 回炉说明。
 * 旧版是「大标题 + 三张指标卡 + 列表卡」，层级偏平；这里把数字和结论提到最前。
 */
@Composable
fun ResultScreen(settle: SettleUi, onContinue: () -> Unit) {
    val r = settle.result
    val s = LocalMoyunSurfaces.current
    val pct = (r.accuracy * 100).toInt()
    // 展开了哪一题的回看（题干 / 参考答案 / 解析）；只允许同时展开一题，列表不会被撑得很长
    var expanded by rememberSaveable { mutableIntStateOf(-1) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = MSpace.gutter.dp, end = MSpace.gutter.dp,
            top = MSpace.xl.dp, bottom = MSpace.xxl.dp
        ),
        verticalArrangement = Arrangement.spacedBy(MSpace.md.dp)
    ) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (settle.practice) "本场自测完成" else "本场复习完成",
                    style = MaterialTheme.typography.labelMedium,
                    color = s.textTertiary
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "$pct",
                        style = MaterialTheme.typography.displayMedium.tabular,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "%",
                        style = MaterialTheme.typography.titleLarge,
                        color = s.textTertiary,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "答对 ${r.correct}/${r.total} · 最高连击 ${r.maxCombo}",
                    style = MaterialTheme.typography.bodySmall,
                    color = s.textTertiary
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).background(
                        if (r.accuracy >= 0.6f) MoyunPalette.success else MoyunPalette.warning, CircleShape
                    ))
                    Text(
                        if (r.total == 0) "本场无有效作答" else resultClosingLine(settle.practice, r.accuracy),
                        style = MaterialTheme.typography.labelMedium,
                        color = s.textTertiary
                    )
                }
            }
        }

        if (r.skipped.isNotEmpty()) {
            item {
                Text("判题不可用，已跳过 ${r.skipped.size} 题，不计入正确率。")
                r.skipped.forEach { (id, reason) -> Text("$id · $reason", style = MaterialTheme.typography.bodySmall) }
            }
        }
        if (settle.practice) {
            item {
                GlassSurface(tier = GlassTier.card) {
                    Text(
                        "练习模式：本场计入掌握度与点亮，但不改变复习排期",
                        style = MaterialTheme.typography.bodySmall,
                        color = s.textTertiary,
                        modifier = Modifier.padding(MSpace.lg.dp)
                    )
                }
            }
        }

        if (settle.error != null) {
            item {
                GlassSurface(tier = GlassTier.card, color = MaterialTheme.colorScheme.errorContainer) {
                    Column(Modifier.padding(MSpace.lg.dp)) {
                        Text(
                            "结算未保存",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            settle.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(MSpace.xs.dp))
            SectionHeader("逐题结果")
            GlassSurface(tier = GlassTier.card) {
                Column {
                    r.logs.forEachIndexed { i, log ->
                        // 逐题回看与结算结果取自同一份作答日志，下标一一对应
                        val review = settle.reviews.getOrNull(i)
                        val open = i == expanded
                        // 整行可点：展开后看题干、参考答案和解析（以前只有「第 N 题 正确/错误」）
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = review != null) { expanded = if (open) -1 else i }
                        ) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = MSpace.rowSingle.dp)
                                    .padding(horizontal = MSpace.lg.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "第 ${i + 1} 题" + (review?.typeLabel?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    if (log.correct) "正确" else "错误",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (log.correct) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.error
                                )
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    Modifier.size(6.dp).background(
                                        if (log.correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                        CircleShape
                                    )
                                )
                                if (review != null) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (open) "收起这一题" else "展开这一题",
                                        tint = s.textTertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (open && review != null) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = MSpace.lg.dp, end = MSpace.lg.dp, bottom = MSpace.md.dp)
                                ) {
                                    Text(
                                        review.question,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (review.submitted.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text("你的作答：${review.submitted}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (review.referenceAnswer.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "参考答案：${review.referenceAnswer}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (review.explanation.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            review.explanation,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = s.textTertiary
                                        )
                                    }
                                }
                            }
                        }
                        if (i != r.logs.lastIndex) {
                            Box(Modifier.padding(horizontal = MSpace.lg.dp).fillMaxWidth().height(0.5.dp).background(s.hairline))
                        }
                    }
                }
            }
        }

        if (settle.remediatedTitles.isNotEmpty()) {
            item {
                SectionHeader("已回炉补漏")
                GlassSurface(tier = GlassTier.card) {
                    Text(
                        settle.remediatedTitles.joinToString("、"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(MSpace.lg.dp)
                    )
                    Text(
                        "这些前置知识点较薄弱，已提前加入复习",
                        style = MaterialTheme.typography.bodySmall,
                        color = s.textTertiary,
                        modifier = Modifier.padding(horizontal = MSpace.lg.dp).padding(bottom = MSpace.lg.dp)
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(MSpace.sm.dp))
            PillButton("继续", onContinue)
        }
    }
}

/**
 * 结算页的结论句。
 *
 * 练习局不写复习排期，答错的题**不会**自动进错题本——照搬复习局那句「错题已进错题本」是假话。
 */
internal fun resultClosingLine(practice: Boolean, accuracy: Float): String = when {
    practice && accuracy >= 0.6f -> "自测完成，这个手感保持住"
    practice -> "答错的题回讲解页补一补，再来一轮"
    accuracy >= 0.6f -> "节奏不错，明天见"
    else -> "错题已进错题本，接着来"
}
