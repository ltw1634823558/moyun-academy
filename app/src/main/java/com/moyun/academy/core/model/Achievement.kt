package com.moyun.academy.core.model

import kotlinx.serialization.Serializable

/**
 * 成就（P2-5）领域模型。与 Room 的 AchievementEntity 解耦，保证 core-domain 不依赖 android/room。
 */
@Serializable
data class Achievement(
    val id: String,
    val title: String,
    val description: String,
    val target: Int,
    val progress: Int = 0,
    val unlocked: Boolean = false,
    val unlockedAt: Long = 0L
) {
    val weekly: Boolean get() = id.startsWith("week_")
    val ratio: Float get() = if (target <= 0) 1f else (progress.toFloat() / target).coerceIn(0f, 1f)
}
