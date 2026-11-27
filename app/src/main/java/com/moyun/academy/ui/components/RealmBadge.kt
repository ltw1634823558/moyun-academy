package com.moyun.academy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.RealmEngine
import com.moyun.academy.core.domain.RealmResult
import com.moyun.academy.ui.theme.*

/**
 * P12：学者境界展示组件。
 *  - [RealmChip]：主页门头紧凑徽章——「境界 · 学衔名」+ 到下一阶的细进度；
 *  - [RealmDetailCard]：统计页详情卡——学力值/四维贡献/下一阶门槛，让进度可解释。
 * 两者均为纯只读展示，数据由 RealmEngine 派生；无动画，减少动效天然兼容。
 */

/** 主页紧凑境界的徽章。 */
@Composable
fun RealmChip(realm: RealmResult, modifier: Modifier = Modifier) {
    val desc = "当前境界 ${realm.tier.name}，学力值 ${realm.power}" +
        if (realm.next != null) "，距${realm.next.name}还差 ${realm.toNext}" else "，已达最高境界"
    Row(
        modifier
            .clip(MoyunShapes.Sm)
            .background(SurfaceDeepSoft)
            .border(Strokes.Hair, Gold.copy(alpha = 0.5f), MoyunShapes.Sm)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { contentDescription = desc },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 朱砂描金小印
        Box(
            Modifier
                .size(26.dp)
                .clip(MoyunShapes.Sm)
                .background(Brush.verticalGradient(listOf(Gold, Cinnabar))),
            contentAlignment = Alignment.Center
        ) {
            Text(realm.tier.name.take(1), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Column {
            Text(
                "境界 · ${realm.tier.name}",
                color = GoldLight, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                if (realm.next != null) "距${realm.next.name} 还差 ${realm.toNext} 学力" else "已臻 · ${realm.tier.title}",
                color = TextOnDarkDim, style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

/** 统计页境界详情：学力值 + 四维贡献 + 下一阶进度。 */
@Composable
fun RealmDetailCard(realm: RealmResult, modifier: Modifier = Modifier) {
    val pct = RealmEngine.progressPercent(realm)
    Column(
        modifier
            .fillMaxWidth()
            .clip(MoyunShapes.Md)
            .background(Brush.verticalGradient(InkGradient))
            .border(Strokes.Hair, Gold.copy(alpha = 0.45f), MoyunShapes.Md)
            .padding(Spacing.Lg)
            .semantics { contentDescription =
                "境界 ${realm.tier.name}，${realm.tier.title}。学力值 ${realm.power}。" +
                "掌握 ${realm.contributions.mastery}，答题 ${realm.contributions.answers}，" +
                "闯关 ${realm.contributions.quests}，成就 ${realm.contributions.achievements}。" +
                if (realm.next != null) "距${realm.next.name}还差 ${realm.toNext}。" else "已达最高境界。"
            },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(MoyunShapes.Sm)
                    .background(Brush.verticalGradient(listOf(Gold, Cinnabar)))
                    .border(Strokes.Accent, GoldLight, MoyunShapes.Sm),
                contentAlignment = Alignment.Center
            ) {
                Text(realm.tier.name.take(1), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp)
            }
            Spacer(Modifier.width(Spacing.Md))
            Column(Modifier.weight(1f)) {
                Text("${realm.tier.name} · ${realm.tier.title}", color = GoldLight,
                    fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Text(realm.tier.description, color = TextOnDarkDim, style = MaterialTheme.typography.labelMedium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${realm.power}", color = GoldLight, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineMedium)
                Text("学力值", color = TextOnDarkDim, style = MaterialTheme.typography.labelSmall)
            }
        }

        val next = realm.next
        if (next != null) {
            Text("距「${next.name}」还差 ${realm.toNext} 学力（$pct%）", color = TextOnDark,
                style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(
                progress = { realm.progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(MoyunShapes.Sm),
                color = Gold, trackColor = DaiInkLine
            )
        } else {
            Text("学海无涯，已臻境界之巅。", color = GoldLight, style = MaterialTheme.typography.labelMedium)
        }

        // 四维贡献：让玩家清楚「学力从哪来」，引导补齐短板
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ContributionCell("掌握", realm.contributions.mastery, Modifier.weight(1f))
            ContributionCell("答题", realm.contributions.answers, Modifier.weight(1f))
            ContributionCell("闯关", realm.contributions.quests, Modifier.weight(1f))
            ContributionCell("成就", realm.contributions.achievements, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ContributionCell(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(MoyunShapes.Sm)
            .background(SurfaceDeep)
            .border(Strokes.Hair, DaiInkLine, MoyunShapes.Sm)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("+$value", color = JadeLight, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleSmall)
        Text(label, color = TextOnDarkDim, style = MaterialTheme.typography.labelSmall)
    }
}
