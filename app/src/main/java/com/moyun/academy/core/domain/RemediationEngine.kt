package com.moyun.academy.core.domain

/**
 * P18 回炉补漏（设计方案 6.3「补漏」条目，P17 核实的欠账）：
 * 答错时，若其前置 KP 掌握度低，自动把前置卡加入复习（"回炉"）。
 *
 * 设计原则：
 *  - 纯 Kotlin，零 Android / 零时区（now 由调用方注入），同一输入恒同输出（含乱序输入）；
 *  - 只做**选卡**决策，不写库；真正把 dueAt 提前由 SettleBattleUseCase 执行，
 *    且只改 dueAt、绝不碰 repetitions/intervalDays/ease/lapses——不伪造学习历史；
 *  - 「加入复习」= 把**尚未到期**的前置卡提前到现在；已到期的卡本就在复习队列里，无需重复拉入。
 *
 * 节流：每前置 KP 限 [RemediationConfig.maxCardsPerKp] 张、每场限 [RemediationConfig.maxCardsTotal] 张，
 * 防止一次错题连环把整段题库冲进复习队列。
 */

/** 一条答错记录：cardId + 该卡所属 KP。 */
data class RemediationWrong(val cardId: String, val kpId: String)

/** 候选回炉卡（某前置 KP 下的卡及其当前排期）。 */
data class RemediationCandidate(val cardId: String, val kpId: String, val dueAt: Long)

/**
 * 一个被回炉的前置 KP 及其选中的卡。
 * @param triggeredBy 触发本条补漏的答错卡 id（UI 用作「因答错 X」的归因）
 */
@kotlinx.serialization.Serializable
data class RemediationGroup(
    val kpId: String,
    val kpTitle: String,
    val mastery: Float,
    val cardIds: List<String>,
    val triggeredBy: List<String>
)

/**
 * @param groups            被回炉的前置 KP 组（按 mastery 升序——最弱的排最前）
 * @param pulledCount       实际拉入复习的卡总数
 * @param skippedAlreadyDue 因已到期（本就在复习队列）而跳过的卡数
 * @param skippedOverLimit  因节流上限而跳过的卡数
 */
@kotlinx.serialization.Serializable
data class RemediationResult(
    val groups: List<RemediationGroup> = emptyList(),
    val pulledCount: Int = 0,
    val skippedAlreadyDue: Int = 0,
    val skippedOverLimit: Int = 0
)

data class RemediationConfig(
    /** 前置 KP 掌握度低于此值视为「低」；默认与全项目点亮口径一致（<0.8 即未点亮，待补漏）。 */
    val lowMasteryThreshold: Float = KnowledgeGraphEngine.LIT_THRESHOLD,
    /** 每个薄弱前置 KP 最多拉入几张卡。 */
    val maxCardsPerKp: Int = 2,
    /** 每场战斗最多拉入几张卡（跨所有前置 KP 全局限流）。 */
    val maxCardsTotal: Int = 5
) {
    companion object { val Default = RemediationConfig() }
}

object RemediationEngine {

    /**
     * 选卡决策。
     *
     * @param wrongCards      本场答错的卡（cardId + 所属 kpId）
     * @param prereqsOf       kpId → 前置 kpId 列表（只需覆盖答错卡涉及的 KP；悬空前置自然被 mastery 缺失过滤）
     * @param masteryOf       kpId → 当前掌握度（查不到按 0f，即「低」）
     * @param kpTitles        kpId → 标题（仅用于 UI 呈现，缺失用空串）
     * @param candidates      候选卡（各前置 KP 的卡 + 当前 dueAt）
     * @param answeredCardIds 本场作答过的卡 id（刚被 SRS 重排，不得再拉入）
     * @param now             当前时间（判断是否已到期）
     */
    fun evaluate(
        wrongCards: List<RemediationWrong>,
        prereqsOf: Map<String, List<String>>,
        masteryOf: Map<String, Float>,
        kpTitles: Map<String, String> = emptyMap(),
        candidates: List<RemediationCandidate>,
        answeredCardIds: Set<String>,
        now: Long,
        config: RemediationConfig = RemediationConfig.Default
    ): RemediationResult {
        if (wrongCards.isEmpty() || candidates.isEmpty()) return RemediationResult()

        // ① 汇总薄弱前置 KP → 触发它的答错卡（去重、稳定序）
        val triggeredBy = LinkedHashMap<String, LinkedHashSet<String>>()
        wrongCards
            .sortedWith(compareBy({ it.kpId }, { it.cardId }))   // 输入乱序也能稳定
            .forEach { w ->
                prereqsOf[w.kpId].orEmpty().forEach { pre ->
                    if ((masteryOf[pre] ?: 0f) < config.lowMasteryThreshold) {
                        triggeredBy.getOrPut(pre) { LinkedHashSet() }.add(w.cardId)
                    }
                }
            }
        if (triggeredBy.isEmpty()) return RemediationResult()

        // 候选卡去重（首见为准）并按 kpId 建索引
        val byKp: Map<String, List<RemediationCandidate>> = candidates
            .distinctBy { it.cardId }
            .groupBy { it.kpId }

        // ② 逐薄弱前置 KP 选卡：KP 按掌握度升序（最弱优先），同分按 kpId 升序
        val order = triggeredBy.keys.sortedWith(
            compareBy({ masteryOf[it] ?: 0f }, { it })
        )
        val groups = mutableListOf<RemediationGroup>()
        var budget = config.maxCardsTotal
        var skippedDue = 0
        var skippedLimit = 0

        for (kpId in order) {
            val pool = byKp[kpId].orEmpty()
                .filter { it.cardId !in answeredCardIds }
            val (due, future) = pool.partition { it.dueAt <= now }
            skippedDue += due.size

            // 到期最远的优先：排期越远越容易被遗忘，最该被回炉；同 dueAt 按 cardId 稳定
            val ranked = future.sortedWith(
                compareByDescending<RemediationCandidate> { it.dueAt }.thenBy { it.cardId }
            )
            // 预算耗尽时 room=0 → 自然不选，剩余未来卡全部计入超限跳过
            val room = minOf(config.maxCardsPerKp, budget)
            val taken = ranked.take(room)
            skippedLimit += ranked.size - taken.size
            budget -= taken.size

            if (taken.isNotEmpty()) {
                groups += RemediationGroup(
                    kpId = kpId,
                    kpTitle = kpTitles[kpId].orEmpty(),
                    mastery = masteryOf[kpId] ?: 0f,
                    cardIds = taken.map { it.cardId },
                    triggeredBy = triggeredBy.getValue(kpId).toList()
                )
            }
        }

        return RemediationResult(
            groups = groups,
            pulledCount = groups.sumOf { it.cardIds.size },
            skippedAlreadyDue = skippedDue,
            skippedOverLimit = skippedLimit
        )
    }
}
