package com.moyun.academy.core.model

import kotlinx.serialization.Serializable

/**
 * 周/月挑战（设计 11 节「周/月挑战」，P30）领域模型。
 * 与 Room 的 ChallengeEntity 解耦，保证 core-domain 不依赖 android/room。
 *
 * 与 [Achievement] 的分工：
 *  - 成就 = 长期里程碑 + 通用周计数，达标即自动发奖（AchievementService）；
 *  - 挑战 = 主题化周期目标（「算法周」式定向补弱），达标后由用户显式领取
 *    （沿用每日任务 P3 的「可领取」反馈模式，不静默发奖）。
 */
@Serializable
data class Challenge(
    val id: String,
    /** 周键 2026W47 或月键 2026-11。 */
    val periodKey: String,
    /** 0 = 周挑战，1 = 月挑战。 */
    val periodType: Int,
    val title: String,
    val description: String,
    /** 周挑战主题领域（如 "D2"）；月挑战为 null。 */
    val themeDomain: String? = null,
    val target: Int,
    val progress: Int = 0,
    val rewardToken: Int = 0,
    val claimed: Boolean = false,
    val createdAt: Long = 0L
) {
    /** 达标且未领取。 */
    val claimable: Boolean get() = !claimed && progress >= target && target > 0

    val ratio: Float get() = if (target <= 0) 1f else (progress.toFloat() / target).coerceIn(0f, 1f)

    companion object {
        const val TYPE_WEEK = 0
        const val TYPE_MONTH = 1
    }
}
