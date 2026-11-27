package com.moyun.academy.core.domain

import com.moyun.academy.core.model.CardType

/**
 * 检定选题计划（P25 建立，P26 接入能力等级）。
 *
 * 设计要求（第 5 节）：从题库抽 2–3 道**该级**题，全对才算通过。
 *
 * P25 的实现只做到「难题优先」；P26 补上等级语义：
 *  - 优先抽 `cardLevel == 当前等级` 的题（**该级题**）；
 *  - 该级题不足时，按「最接近等级」补位，**并如实计数**交给界面说明，
 *    而不是静默拿一道更浅/更深的题冒充该级题。
 *
 * 补位方向的取舍：同距离下**优先更低级**。理由是检定的目的是「证明你到了这一级」，
 * 用一道更浅的题兜底只是缩小证明力度（可接受），用一道更深的题兜底则变成「考你没学过的东西」
 * （不可接受，且会让人误以为通过一次就等于掌握了更高一级）。
 *
 * 纯函数便于单测，也保证同一输入必得同一题序（便于复现「我上次就是这几题」的疑问）。
 */
object ExamPlanner {

    data class Candidate(
        val cardId: String,
        val kpId: String,
        val type: CardType,
        val difficulty: Int
    ) {
        /** 这张卡考的是哪一级（与 UI 显示、结算加成同一口径）。 */
        val level: Int get() = AbilityLevelRules.cardLevel(type, difficulty)
    }

    /**
     * @param cardIds 按作答顺序排列的题目
     * @param exactCount 其中「正好是该级」的题数
     * @param fillerCount 其中「补位」的题数（等级不同）
     * @param level 本次检定针对的能力等级
     */
    data class Selection(
        val cardIds: List<String>,
        val exactCount: Int,
        val fillerCount: Int,
        val level: Int
    ) {
        val total: Int get() = cardIds.size

        /** 是否整场都是该级题（UI 据此决定要不要显示补位说明）。 */
        val allExact: Boolean get() = fillerCount == 0
    }

    /**
     * @param candidates 候选卡（同一 cardId 只保留一次）
     * @param limit 题量，默认 [PromotionRules.MAX_EXAM_QUESTIONS]
     * @param rotation 轮换量（通常传当前等级），同一知识点内把队列转过 rotation 位
     * @param level 本次检定的目标能力等级；该级题不足时用最接近的题补位
     * @return 选题结果；候选不足时 `cardIds` 可能少于 2 道，由调用方拒绝
     */
    fun plan(
        candidates: List<Candidate>,
        limit: Int = PromotionRules.MAX_EXAM_QUESTIONS,
        rotation: Int = 0,
        level: Int = 1
    ): Selection {
        if (limit <= 0 || candidates.isEmpty()) return Selection(emptyList(), 0, 0, level)

        val unique = candidates.distinctBy { it.cardId }
        // 每个知识点内部：难度降序 + cardId 升序（稳定），再按 rotation 轮换起点
        val queues = unique
            .groupBy { it.kpId }
            .toSortedMap()
            .mapValues { (_, list) -> rotate(sortCards(list), rotation).toMutableList() }
            .toMutableMap()
        val kpOrder = queues.keys.sorted()

        // ① 先抽该级题：轮转取题，第 1 轮每个 KP 各取 1 道，避免 3 道全来自同一个 KP
        val exactQueues = kpOrder.associateWith { kp ->
            queues[kp].orEmpty().filter { it.level == level }.toMutableList()
        }.toMutableMap()
        val picked = mutableListOf<Candidate>()
        roundRobin(kpOrder, exactQueues, limit, picked)
        val exactCount = picked.size

        // ② 该级题不够时补位：距离近的优先，同距离优先更低级（见类注释）
        if (picked.size < limit) {
            val taken = picked.map { it.cardId }.toSet()
            unique
                .filter { it.cardId !in taken && it.level != level }
                .sortedWith(
                    compareBy<Candidate> { kotlin.math.abs(it.level - level) }
                        .thenBy { if (it.level > level) 1 else 0 }
                        .thenByDescending { it.difficulty }
                        .thenBy { it.cardId }
                )
                .take(limit - picked.size)
                .forEach { picked += it }
        }

        return Selection(
            cardIds = picked.map { it.cardId },
            exactCount = exactCount,
            fillerCount = picked.size - exactCount,
            level = level
        )
    }

    private fun sortCards(list: List<Candidate>): List<Candidate> =
        list.sortedWith(compareByDescending<Candidate> { it.difficulty }.thenBy { it.cardId })

    /** 轮转取题：每轮每个 KP 各取 1 道，直到够数或取空。 */
    private fun roundRobin(
        kpOrder: List<String>,
        queues: Map<String, MutableList<Candidate>>,
        limit: Int,
        into: MutableList<Candidate>
    ) {
        var cursor = 0
        while (into.size < limit) {
            var taken = false
            for (i in kpOrder.indices) {
                if (into.size >= limit) break
                val kp = kpOrder[(cursor + i) % kpOrder.size]
                val q = queues[kp]
                if (!q.isNullOrEmpty()) {
                    into += q.removeAt(0)
                    taken = true
                }
            }
            if (!taken) break
            cursor++
        }
    }

    private fun <T> rotate(list: List<T>, n: Int): List<T> {
        if (list.size <= 1) return list
        val k = ((n % list.size) + list.size) % list.size
        return list.drop(k) + list.take(k)
    }
}
