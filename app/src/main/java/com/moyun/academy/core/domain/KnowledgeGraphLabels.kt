package com.moyun.academy.core.domain

/**
 * P46 技能树图谱的朗读文案（唯一来源，纯 Kotlin 可单测）。
 *
 * 为什么单独抽一个 object：
 *  - Canvas 图谱没有文本节点，读屏用户能从图里"看到"什么，完全取决于这几句话；
 *  - 文案要能被 JVM 单测逐字断言（格式、三态、跨章、建议先学），放 UI 文件里就得跑 instrumentation；
 *  - UI 只负责摆放，措辞改动集中在同一处，避免「节点这么念、章节那么念」的口径漂移。
 *
 * 三条口径（与 `KnowledgeGraphEngine` 一致）：
 *  - 掌握度按百分数取整（`(mastery * 100).toInt()`），与列表视图的「掌握度 62%」同源；
 *  - 三态用完整词（已点亮/可点亮/锁定），不用「亮/学/锁」这种只有配色语境下才认得的简写；
 *  - 句子以句读分隔（逗号），TalkBack 整句念完即是一个完整语义，不用用户脑内拼接碎片。
 */
object KnowledgeGraphLabels {

    /** 图例：三态配色 + 跨章标记的一次性说明。视觉上是四个色块，读屏应该只听到一句话。 */
    const val LEGEND: String = "图例：已点亮为碧色，可点亮为金色，锁定为灰色，⛓ 表示跨章前置"

    /** 三态的自然语言标签。 */
    fun stateLabel(state: NodeState): String = when (state) {
        NodeState.LIT -> "已点亮"
        NodeState.READY -> "可点亮"
        NodeState.LOCKED -> "锁定"
    }

    /**
     * 章节概览：`D1.1 编程语言 章节图谱，共 25 个节点，已点亮 0、可点亮 12、锁定 13`。
     *
     * `domainLabel` 是本轮补上的——原先只有 `D1.1`，读屏用户听到编号无法知道这是哪一块知识。
     * 三态计数由 [nodes] 现算，不信任调用方传入，避免「说 25 个节点、却只列出 24 个」这种自相矛盾。
     */
    fun chapterLabel(chapter: String, domainLabel: String, nodes: List<PlacedNode>): String = buildString {
        append(chapter)
        if (domainLabel.isNotBlank()) append(' ').append(domainLabel)
        append(" 章节图谱，共 ").append(nodes.size).append(" 个节点")
        append("，已点亮 ").append(nodes.count { it.state == NodeState.LIT })
        append("、可点亮 ").append(nodes.count { it.state == NodeState.READY })
        append("、锁定 ").append(nodes.count { it.state == NodeState.LOCKED })
    }

    /**
     * 单个节点：`D1.1.1.001 存储程序思想，掌握度 0%，锁定，含跨章前置，建议先学 D1.1.2.003`。
     *
     * 合成一句的原因：节点卡片视觉上有 3~4 段文字（编号标题 / 掌握度 / 三态 / 建议先学），
     * 不合成的话读屏要滑 4 次才能读完一个节点，一章 25 个节点就是 100 次滑动——图谱等于不可用。
     *
     * @param crossChapter 是否含跨章前置（视觉是「⛓」，读屏必须说出来，否则这个符号毫无意义）
     */
    fun nodeLabel(node: PlacedNode, crossChapter: Boolean): String = buildString {
        append(node.kpId).append(' ').append(node.title)
        append("，掌握度 ").append((node.mastery * 100).toInt()).append('%')
        append("，").append(stateLabel(node.state))
        if (crossChapter) append("，含跨章前置")
        // 只有锁定节点才需要「建议先学」；其余状态下引擎本就返回空列表，这里再判一次是防御
        if (node.state == NodeState.LOCKED && node.suggestFirst.isNotEmpty()) {
            append("，建议先学 ").append(node.suggestFirst.joinToString("、"))
        }
    }
}
