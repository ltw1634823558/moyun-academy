package com.moyun.academy.core.domain

import com.moyun.academy.core.model.SrsState

/**
 * SRS 调度引擎（设计方案 17.1，Q6：P1 用简化 SM-2）。
 * 纯函数，输入 SrsState + grade(0-5) + now，输出新 SrsState。
 */
class SrsScheduler(private val config: SrsConfig = SrsConfig.Default) {

    /**
     * grade 映射（17.1）：答对<3s=5 / 3-8s=4 / >8s=3 / 答错自评会=2 / 不会或超时=0-1。
     */
    fun schedule(state: SrsState, grade: Int, now: Long): SrsState {
        require(grade in 0..5) { "grade 必须在 0..5，实际=$grade" }
        val g = grade.coerceIn(0, 5)

        return if (g < 3) {
            // 遗忘：重置 repetitions、间隔归 1 天、ease 下调、lapses +1
            val newEase = (state.easeFactor - config.easePenalty).coerceAtLeast(config.easeMin)
            SrsState(
                cardId = state.cardId,
                repetitions = 0,
                intervalDays = config.lapseIntervalDays,
                easeFactor = newEase,
                lapses = state.lapses + 1,
                dueAt = now + config.lapseIntervalDays * DAY_MS,
                lastGrade = g
            )
        } else {
            // 记住：按 repetitions 递增 interval
            val rep = state.repetitions + 1
            val interval = when (rep) {
                1 -> config.firstIntervalDays
                2 -> config.secondIntervalDays
                else -> {
                    val grown = (state.intervalDays * state.easeFactor).toInt()
                    grown.coerceAtLeast(config.secondIntervalDays + 1)
                }
            }.coerceAtMost(config.maxIntervalDays)
            val newEase = (state.easeFactor + config.easeBonus).coerceAtMost(config.easeMax)
            // 答对若干次后清空 lapses：错题本的自动项以 lapses>0 为准，不清的话答错的卡
            // 永远留在错题本里（旧实现正是如此，与「答对重练后移出」的注释相反）。
            // 答错会把 repetitions 归零，所以 rep 达到阈值就等于「自上次答错起连续答对」。
            val lapses = if (rep >= config.lapseClearRepetitions) 0 else state.lapses
            SrsState(
                cardId = state.cardId,
                repetitions = rep,
                intervalDays = interval,
                easeFactor = newEase,
                lapses = lapses,
                dueAt = now + interval * DAY_MS,
                lastGrade = g
            )
        }
    }

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

data class SrsConfig(
    val firstIntervalDays: Int = 1,
    val secondIntervalDays: Int = 6,
    val maxIntervalDays: Int = 365,
    val easeMin: Float = 1.3f,
    val easeMax: Float = 3.0f,
    val easePenalty: Float = 0.2f,
    val easeBonus: Float = 0.1f,
    val lapseIntervalDays: Int = 1,
    /**
     * 自上次答错起连续答对达到这个次数，就把 lapses 清零（错题本自动项随之移出）。
     * 设 2 而不是 1：答错后隔一天再答对一次，才算真的记住；只对一次就移出太松。
     */
    val lapseClearRepetitions: Int = 2
) {
    companion object { val Default = SrsConfig() }
}
