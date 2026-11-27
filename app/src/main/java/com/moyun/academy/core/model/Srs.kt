package com.moyun.academy.core.model

/**
 * SRS 状态（17.1，简化 SM-2）。P0 只定义数据结构，P1-4 实现调度器。
 */
data class SrsState(
    val cardId: String,
    val repetitions: Int = 0,
    val intervalDays: Int = 0,
    val easeFactor: Float = 2.5f,
    val lapses: Int = 0,
    val dueAt: Long = 0L,
    val lastGrade: Int = -1
)
