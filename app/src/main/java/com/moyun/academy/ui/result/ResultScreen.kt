package com.moyun.academy.ui.result

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
                    if (r.accuracy >= 0.6f) "本场完成" else "本场完成",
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
                        if (r.accuracy >= 0.6f) "节奏不错，明天见" else "错题已进错题本，接着来",
                        style = MaterialTheme.typography.labelMedium,
                        color = s.textTertiary
                    )
                }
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
                r.logs.forEachIndexed { i, log ->
                    Row(
                        Modifier.fillMaxWidth().height(MSpace.rowSingle.dp)
                            .padding(horizontal = MSpace.lg.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "第 ${i + 1} 题",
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
                    }
                    if (i != r.logs.lastIndex) {
                        Box(Modifier.padding(horizontal = MSpace.lg.dp).fillMaxWidth().height(0.5.dp).background(s.hairline))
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
