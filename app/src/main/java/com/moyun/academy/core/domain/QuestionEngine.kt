package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint
import com.moyun.academy.core.model.SrsState

/**
 * 出题引擎（设计方案 17.4，纯 Kotlin，无 Android 依赖）：
 *  1. validateDAG：拓扑排序环检测，入库前调用（TC-P1-01）。
 *  2. isUnlocked：所有前置 mastery 达阈值（0.5）才解锁（TC-P1-02）；点亮口径见 KnowledgeGraphEngine。
 *  3. pickDueCards：到期 + 解锁 + 宿敌(lapses 高)优先（TC-P1-05），limit 边界。
 *  4. recommendNext：按后继 KP 推荐。
 *
 * 纯函数：只接收数据快照，不读写库、不持有状态，便于 JVM 单测。
 */
class QuestionEngine(private val config: QuestionConfig = QuestionConfig.Default) {

    /** DAG 校验结果：无环时 valid=true；有环时给出环路径片段用于提示。 */
    data class DagValidation(val valid: Boolean, val cyclePath: List<String> = emptyList())

    /**
     * 拓扑排序环检测（Kahn）。edge: prereq -> kp。
     * 前置引用不存在的 KP 视为无效依赖（拒绝导入，防脏数据）。
     */
    fun validateDAG(
        kps: List<KnowledgePoint>,
        prereqMap: Map<String, List<String>>
    ): DagValidation {
        val ids = kps.map { it.kpId }.toSet()
        // 前置指向未知 KP → 拒绝
        prereqMap.values.flatten().forEach { p ->
            if (p !in ids) return DagValidation(false, listOf(p))
        }
        val indegree = kps.associate { it.kpId to prereqMap[it.kpId].orEmpty().size }.toMutableMap()
        val adj = mutableMapOf<String, MutableList<String>>()
        kps.forEach { adj[it.kpId] = mutableListOf() }
        prereqMap.forEach { (kp, pres) ->
            pres.forEach { p -> adj[p]?.add(kp) }
        }
        val queue = java.util.ArrayDeque<String>()
        indegree.filter { it.value == 0 }.keys.forEach { queue.add(it) }
        val order = mutableListOf<String>()
        while (!queue.isEmpty()) {
            val cur = queue.removeFirst()
            order += cur
            adj[cur].orEmpty().forEach { next ->
                val d = (indegree[next] ?: 0) - 1
                indegree[next] = d
                if (d == 0) queue.add(next)
            }
        }
        if (order.size == kps.size) return DagValidation(true)
        // 取一个未消解节点，沿前置回溯给出可读环路径片段
        val stuck = indegree.filter { it.value > 0 }.keys.firstOrNull() ?: return DagValidation(false)
        val path = mutableListOf(stuck)
        var cur = stuck
        repeat(kps.size) {
            val pre = prereqMap[cur].orEmpty().firstOrNull { it in indegree } ?: return@repeat
            path.add(0, pre)
            cur = pre
        }
        return DagValidation(false, path)
    }

    /** 解锁判定：所有前置 KP 的 mastery >= 阈值（第 10 节 / TC-P1-02）。 */
    fun isUnlocked(
        prereqs: List<String>,
        kpMastery: Map<String, Float>,
        threshold: Float = config.unlockMasteryThreshold
    ): Boolean = prereqs.all { (kpMastery[it] ?: 0f) >= threshold }

    /**
     * 到期抽题（16.3 / 17.4）：仅 status 发布、到期、且所属 KP 已解锁；
     * 排序 宿敌(lapses 降序) → 到期时间升序 → cardId 稳定序；limit 边界（<=0 返回空）。
     */
    fun pickDueCards(
        candidates: List<Card>,
        srsMap: Map<String, SrsState>,
        now: Long,
        limit: Int,
        unlockedKpIds: Set<String>
    ): List<Card> {
        if (limit <= 0) return emptyList()
        return candidates
            .asSequence()
            .filter { it.kpId in unlockedKpIds }
            .filter { card -> srsMap[card.cardId]?.dueAt?.let { it <= now } ?: false }
            .sortedWith(
                compareByDescending<Card> { srsMap[it.cardId]?.lapses ?: 0 }
                    .thenBy { srsMap[it.cardId]?.dueAt ?: Long.MAX_VALUE }
                    .thenBy { it.cardId }
            )
            .take(limit)
            .toList()
    }

    /**
     * 补练抽题（P2）：只做「已解锁范围」内的补练，绝不越过解锁门槛。
     * 到期卡不足以凑满一场时，把最久未复习（dueAt 最早）的已解锁卡补进来，
     * 避免出现「主页显示有待复习、进战斗却无题可打」的死路。
     */
    fun pickTopUpCards(
        candidates: List<Card>,
        srsMap: Map<String, SrsState>,
        limit: Int,
        unlockedKpIds: Set<String>,
        excludeCardIds: Set<String> = emptySet()
    ): List<Card> {
        if (limit <= 0) return emptyList()
        return candidates
            .asSequence()
            .filter { it.kpId in unlockedKpIds && it.cardId !in excludeCardIds }
            .sortedWith(
                compareBy<Card> { srsMap[it.cardId]?.dueAt ?: Long.MAX_VALUE }
                    .thenByDescending { srsMap[it.cardId]?.lapses ?: 0 }
                    .thenBy { it.cardId }
            )
            .take(limit)
            .toList()
    }

    /** 后继推荐：completedKps 中已 mastered 的 KP 的直接后继，且自身未 mastered。 */
    fun recommendNext(        completedKps: Set<String>,
        allKps: List<KnowledgePoint>,
        prereqMap: Map<String, List<String>>
    ): List<KnowledgePoint> {
        val mastered = allKps.filter { it.kpId in completedKps && it.mastery >= config.unlockMasteryThreshold }
            .map { it.kpId }.toSet()
        return allKps
            .filter { it.kpId !in mastered }
            .filter { kp -> prereqMap[kp.kpId].orEmpty().any { it in mastered } }
            .sortedBy { it.sortOrder }
    }

    // ---------------- 专项练习选卡（P6） ----------------

    /** 领域过滤：null 表示不过滤。 */
    fun filterByDomain(candidates: List<Card>, domain: Domain?): List<Card> =
        if (domain == null) candidates else candidates.filter { it.domain == domain }

    /**
     * 弱项特训：按所属 KP 掌握度升序（最薄弱的先练），同 KP 内按 cardId 稳定序。
     * 不看到期时间——练习的意义就是主动去碰还没掌握的内容。
     */
    fun pickWeakCards(
        candidates: List<Card>,
        kpMastery: Map<String, Float>,
        limit: Int
    ): List<Card> {
        if (limit <= 0) return emptyList()
        return candidates
            .sortedWith(
                compareBy<Card> { kpMastery[it.kpId] ?: 0f }
                    .thenBy { it.cardId }
            )
            .take(limit)
    }

    /** 题型专练：只取指定题型（面试突击某类题时用），按 KP 掌握度升序。 */
    fun pickByType(candidates: List<Card>, type: CardType, limit: Int): List<Card> {
        if (limit <= 0) return emptyList()
        return candidates.filter { it.type == type }.take(limit)
    }

    /**
     * 宿敌卡清剿：只取 lapses>0 的卡，按 lapses 降序（错得最多的先练）。
     * 与 pickDueCards 不同：不看到期时间，lapses>0 的卡随时可重练。
     */
    fun pickNemesisCards(
        candidates: List<Card>,
        srsMap: Map<String, SrsState>,
        limit: Int
    ): List<Card> {
        if (limit <= 0) return emptyList()
        return candidates
            .filter { (srsMap[it.cardId]?.lapses ?: 0) > 0 }
            .sortedWith(
                compareByDescending<Card> { srsMap[it.cardId]?.lapses ?: 0 }
                    .thenBy { srsMap[it.cardId]?.dueAt ?: Long.MAX_VALUE }
                    .thenBy { it.cardId }
            )
            .take(limit)
    }
}

data class QuestionConfig(
    val unlockMasteryThreshold: Float = 0.5f,
    val defaultDueLimit: Int = 20
) {
    companion object { val Default = QuestionConfig() }
}
