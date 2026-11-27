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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moyun.academy.core.usecase.AcademyProgressUseCase.AcademySnapshot
import com.moyun.academy.ui.theme.*

/**
 * P21：主页门头「书院状态条」——等级 + 经验进度 / 体力（含恢复倒计时）/ 金币。
 *
 * 兑现设计方案 20.1「顶部：角色头像/等级、体力、金币、连续复习天数」的后三项。
 * 纯只读展示，数据来自 [AcademyProgressUseCase.snapshot]（体力已按时间懒惰恢复）；
 * 体力低时描朱砂提醒，但**不阻止任何复习入口**——设计明确「到期复习不消耗体力」。
 */
@Composable
fun AcademyChip(snapshot: AcademySnapshot, modifier: Modifier = Modifier) {
    val staminaLow = snapshot.stamina * 3 <= snapshot.staminaMax
    val nextMinutes = if (snapshot.secondsToNextPoint <= 0) 0
    else ((snapshot.secondsToNextPoint + 59) / 60).toInt()
    val staminaText = if (snapshot.staminaFull) "已满" else "$nextMinutes 分后 +1"
    val expDesc = if (snapshot.isMaxLevel) "，已满级" else "，经验 ${snapshot.expIntoLevel}/${snapshot.expToNext}"
    val desc = "书院等级 ${snapshot.level}$expDesc" +
        "；体力 ${snapshot.stamina}/${snapshot.staminaMax}（$staminaText）；金币 ${snapshot.gold}"

    Column(
        modifier
            .fillMaxWidth()
            .clip(MoyunShapes.Md)
            .background(SurfaceDeepSoft)
            .border(Strokes.Hair, Gold.copy(alpha = 0.35f), MoyunShapes.Md)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { contentDescription = desc },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Segment(
                label = "书院",
                value = "Lv.${snapshot.level}",
                valueColor = GoldLight,
                sub = if (snapshot.isMaxLevel) "已满级" else "经验 ${snapshot.expIntoLevel}/${snapshot.expToNext}",
                modifier = Modifier.weight(1f)
            )
            ThinDivider()
            Segment(
                label = "体力",
                value = "${snapshot.stamina}/${snapshot.staminaMax}",
                valueColor = if (staminaLow) CinnabarLight else JadeLight,
                sub = staminaText,
                modifier = Modifier.weight(1f)
            )
            ThinDivider()
            Segment(
                label = "金币",
                value = "${snapshot.gold}",
                valueColor = GoldLight,
                sub = "补体力 1 点 / ${snapshot.refillGoldCost} 金币",
                modifier = Modifier.weight(1f)
            )
        }
        // 经验条：满级时画满并置灰，避免出现「0/0」的空条
        LinearProgressIndicator(
            progress = { snapshot.expRatio },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(MoyunShapes.Sm),
            color = if (snapshot.isMaxLevel) Gold.copy(alpha = 0.4f) else Gold,
            trackColor = DaiInkLine
        )
    }
}

@Composable
private fun Segment(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    sub: String,
    modifier: Modifier = Modifier
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = TextOnDarkDim, style = MaterialTheme.typography.labelSmall)
        Text(value, color = valueColor, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium)
        Text(sub, color = TextOnDarkDim.copy(alpha = 0.85f),
            style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun ThinDivider() {
    Box(Modifier.width(1.dp).height(30.dp).background(DaiInkLine))
}
