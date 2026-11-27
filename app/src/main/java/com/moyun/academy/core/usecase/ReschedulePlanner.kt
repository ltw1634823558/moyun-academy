package com.moyun.academy.core.usecase

import com.moyun.academy.core.model.SrsState

/**
 * 到期卡分摊（P3 学习闭环）。
 *
 * 场景：出差/断更几天后，到期卡堆到上百张，一次性「清空」会让人直接弃玩。
 * 做法：按掌握度从低到高优先（弱项先复习），把到期卡均匀摊到未来 N 天。
 * 纯函数，便于单测；真正的写库在 [RescheduleUseCase]。
 */
object ReschedulePlanner {

    const val DAY_MS = 86_400_000L

    data class Slot(val cardId: String, val dueAt: Long)

    /**
     * @param cards 到期卡（cardId + 所属 KP 掌握度）
     * @param now   当前时间
     * @param days  分摊天数（>=1）
     */
    fun plan(cards: List<Pair<String, Float>>, now: Long, days: Int = 7): List<Slot> {
        if (cards.isEmpty()) return emptyList()
        val d = days.coerceAtLeast(1)
        // 掌握度低的排前面（弱项先练），掌握度相同按 cardId 稳定排序，保证可复现
        val ordered = cards.sortedWith(compareBy({ it.second }, { it.first }))
        return ordered.mapIndexed { index, (cardId, _) ->
            val bucket = index * d / ordered.size          // 0..d-1，均匀分布
            // 第 0 天给 1 小时缓冲，避免刚分摊又立刻全部到期
            val dueAt = if (bucket == 0) now + 3_600_000L else now + bucket * DAY_MS
            Slot(cardId, dueAt)
        }
    }

    /** 把分摊结果写回 SRS 状态（保留 ease/lapses，仅改 dueDate 与 repetitions 语义）。 */
    fun apply(states: List<SrsState>, slots: List<Slot>): List<SrsState> {
        val byId = slots.associate { it.cardId to it.dueAt }
        return states.mapNotNull { s ->
            byId[s.cardId]?.let { due -> s.copy(dueAt = due) }
        }
    }
}
