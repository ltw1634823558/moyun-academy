package com.moyun.academy.core.domain

/**
 * P17 知识图谱：技能树 DAG 布局与解锁状态（设计方案 20.4 / 第 10 节）。
 *
 * 把 KP 前置依赖 DAG 转成「分层布局 + 三态节点 + 建议先学」的图谱数据，供 UI 绘制技能树：
 *  - 分层：layer = 最长前置路径深度（根节点 0），同层节点可横向排列、层间画前置→后继连线；
 *  - 三态：LIT（已点亮：有真实作答，或 mastery ≥ 阈值）/ READY（可点亮，前置全亮）/ LOCKED（锁定，有前置未亮）；
 *  - 建议先学：锁定节点回溯到「当前就能学」的前置（其前置已全亮），让跨级挑战有可行动的提示。
 *
 * 设计原则：
 *  - 纯 Kotlin，零 Android / 零时区 / 不写库，同一输入恒同输出（含乱序输入）；
 *  - 脏数据容错：环、自环、悬空前置引用均安全回退，不抛异常；
 *  - 点亮口径（2026-12 调整）：**有过真实作答即点亮**，掌握度只作为展示与「已掌握」参考；
 *    阈值 0.5 仅用于没有作答记录的历史数据兜底（与目录 / 主页 / 图鉴同一口径）。
 */

/** 图谱输入节点；prereqIds 可含悬空引用（悬空前置按忽略处理，不参与分层与判定）。 */
data class GraphNode(
    val kpId: String,
    val title: String,
    val mastery: Float,
    /** 是否有过真实作答（练习/自测不计）。有作答即点亮，掌握度另算。 */
    val answered: Boolean = false,
    val prereqIds: List<String> = emptyList()
)

/** 节点三态（设计方案 20.4：已点亮/可点亮/锁定）。 */
enum class NodeState {
    /** 已点亮：有过真实作答；无作答记录时 mastery ≥ 阈值（历史数据兜底）。 */
    LIT,
    /** 可点亮：尚未达标，但全部前置已点亮，现在就能学。 */
    READY,
    /** 锁定：尚有前置未点亮；允许跨级挑战，但给出「建议先学」。 */
    LOCKED
}

/**
 * @param layer          最长前置路径深度（根节点 0；环/脏数据节点安全回退到 0）
 * @param state          三态
 * @param prereqIds      原始前置 id（含跨章/悬空引用，供 UI 标注「跨章前置」；判定与分层只用图内前置）
 * @param suggestFirst   LOCKED 时的「建议先学」kpId 列表（当前就能学的前置），其余状态为空
 */
data class PlacedNode(
    val kpId: String,
    val title: String,
    val mastery: Float,
    val layer: Int,
    val state: NodeState,
    val prereqIds: List<String> = emptyList(),
    val suggestFirst: List<String> = emptyList()
)

/** 图内边：from（前置）→ to（后继）；跨章/悬空前置不产生边，由 [PlacedNode.prereqIds] 标注。 */
data class GraphEdge(val from: String, val to: String)

/**
 * @param nodes      全部节点，按 kpId 升序（可复现）
 * @param edges      图内前置→后继边，按 (from,to) 升序（可复现）
 * @param layerCount 层数（layer 最大值 + 1；空图为 0）
 */
data class GraphResult(
    val nodes: List<PlacedNode>,
    val edges: List<GraphEdge> = emptyList(),
    val layerCount: Int
)

object KnowledgeGraphEngine {

    /** 历史数据兜底阈值：没有 battle_answers 时，掌握度达到该值也算点亮。 */
    const val LIT_THRESHOLD: Float = 0.5f

    /**
     * 计算图谱布局与状态。
     *
     * @param nodes      KP 节点（kpId 应唯一；重复时以首见为准，后见忽略）
     * @param litThreshold 点亮阈值，默认与全项目口径一致 [LIT_THRESHOLD]
     */
    fun compute(
        nodes: List<GraphNode>,
        litThreshold: Float = LIT_THRESHOLD
    ): GraphResult {
        val byId = LinkedHashMap<String, GraphNode>()
        nodes.forEach { if (!byId.containsKey(it.kpId)) byId[it.kpId] = it }
        if (byId.isEmpty()) return GraphResult(nodes = emptyList(), layerCount = 0)

        // 每个节点指向「仅存在于图内的前置」：悬空引用直接忽略（内容校验器本就拒绝悬空前置入库）；
        // 忽略比「当作未点亮」更安全——后者会让节点永久锁死、无路可解。
        val livePrereqs: Map<String, List<String>> = byId.mapValues { (_, n) ->
            n.prereqIds.filter { it in byId }
        }

        // 分层 = 最长前置路径深度；memo DFS + 访问栈防环（后向边截断为 0）
        val layerMemo = HashMap<String, Int>()
        val onStack = HashSet<String>()
        fun layerOf(id: String): Int {
            layerMemo[id]?.let { return it }
            if (id !in byId) return 0
            if (!onStack.add(id)) return 0 // 环：截断
            val base = livePrereqs[id].orEmpty().maxOfOrNull { layerOf(it) + 1 } ?: 0
            onStack.remove(id)
            layerMemo[id] = base
            return base
        }

        // 点亮集合只算一次：有作答 → 亮；没有作答记录的历史数据再看掌握度兜底。
        val litIds = byId.values
            .filter { it.answered || it.mastery >= litThreshold }
            .mapTo(HashSet()) { it.kpId }

        val placed = byId.keys.sorted().map { id ->
            val n = byId.getValue(id)
            val state = when {
                id in litIds -> NodeState.LIT
                livePrereqs[id].orEmpty().all { it in litIds } -> NodeState.READY
                else -> NodeState.LOCKED
            }
            PlacedNode(
                kpId = id,
                title = n.title,
                mastery = n.mastery,
                layer = layerOf(id),
                state = state,
                prereqIds = n.prereqIds,
                suggestFirst = if (state == NodeState.LOCKED) suggestFirst(id, byId, livePrereqs, litIds) else emptyList()
            )
        }

        // 图内边：前置 → 后继，升序稳定（UI 据此画连线）
        val edges = buildList {
            livePrereqs.forEach { (to, pres) ->
                pres.forEach { from -> add(GraphEdge(from, to)) }
            }
        }.sortedWith(compareBy({ it.from }, { it.to }))

        return GraphResult(
            nodes = placed,
            edges = edges,
            layerCount = (placed.maxOfOrNull { it.layer } ?: -1) + 1
        )
    }

    /**
     * 「建议先学」：从锁定节点沿未点亮前置回溯，收集**当前就能学**的祖先
     * （即自身未点亮、但其前置已全点亮的节点）。若因环/悬空找不到可行动节点，
     * 回退为直接未点亮前置，保证提示非空、可行动。
     */
    private fun suggestFirst(
        id: String,
        byId: Map<String, GraphNode>,
        livePrereqs: Map<String, List<String>>,
        litIds: Set<String>
    ): List<String> {
        val actionable = LinkedHashSet<String>()
        val visited = HashSet<String>()
        val queue = ArrayDeque(livePrereqs[id].orEmpty().filter { it !in litIds })
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (!visited.add(cur)) continue
            val node = byId[cur] ?: continue
            val prereqs = livePrereqs[cur].orEmpty()
            val unlit = prereqs.filter { it !in litIds }
            if (unlit.isEmpty()) {
                actionable += cur // 前置已全亮（或无前置）→ 现在就能学
            } else {
                unlit.forEach { queue.add(it) } // 自己也被锁 → 继续上溯
            }
        }
        if (actionable.isNotEmpty()) return actionable.sorted()
        // 兜底：直接未点亮前置（即便也被锁，仍给出可读提示而非空列表）
        return livePrereqs[id].orEmpty()
            .filter { it !in litIds }
            .sorted()
    }
}
