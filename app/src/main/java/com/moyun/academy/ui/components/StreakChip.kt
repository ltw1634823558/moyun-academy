package com.moyun.academy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.sp
import com.moyun.academy.ui.theme.*

/**
 * P16：主页门头「连续复习天数」徽标（设计方案 20.1 节承诺）。
 * 纯只读展示，数据由 P15 HabitEngine 派生；当前连续为 0 时显示「今日尚未研习」，
 * 7 天及以上描金强调。无动画，减少动效天然兼容。
 */
@Composable
fun StreakChip(
    currentStreak: Int,
    longestStreak: Int,
    modifier: Modifier = Modifier
) {
    val active = currentStreak > 0
    val accent = if (currentStreak >= 7) Gold else JadeGreen
    val desc = if (active)
        "已连续复习 $currentStreak 天，历史最长 $longestStreak 天"
    else
        "今日尚未研习，历史最长 $longestStreak 天"
    Row(
        modifier
            .clip(MoyunShapes.Sm)
            .background(SurfaceDeepSoft)
            .border(Strokes.Hair, accent.copy(alpha = 0.5f), MoyunShapes.Sm)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { contentDescription = desc },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            if (active) "$currentStreak" else "—",
            color = accent, fontWeight = FontWeight.Bold, fontSize = 15.sp
        )
        Column {
            Text(
                if (active) "连续复习 · 天" else "今日尚未研习",
                color = if (active) GoldLight else TextOnDarkDim,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (active) {
                Text(
                    "最长 $longestStreak 天",
                    color = TextOnDarkDim,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
