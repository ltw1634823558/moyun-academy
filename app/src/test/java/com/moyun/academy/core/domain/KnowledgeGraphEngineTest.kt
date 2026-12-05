package com.moyun.academy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P17：知识图谱引擎单测（纯 JVM，无 Android 依赖）。 */
class KnowledgeGraphEngineTest {

    private fun node(id: String, mastery: Float = 0f, vararg prereqs: String) =
        GraphNode(kpId = id, title = "T-$id", mastery = mastery, prereqIds = prereqs.toList())

    @Test
    fun `empty graph yields empty result`() {
        val r = KnowledgeGraphEngine.compute(emptyList())
        assertTrue(r.nodes.isEmpty())
        assertTrue(r.edges.isEmpty())
        assertEquals(0, r.layerCount)
    }

    @Test
    fun `single node without prereqs is layer zero and lit when mastered`() {
        val r = KnowledgeGraphEngine.compute(listOf(node("a", mastery = 0.9f)))
        val n = r.nodes.single()
        assertEquals(0, n.layer)
        assertEquals(NodeState.LIT, n.state)
        assertEquals(1, r.layerCount)
        assertTrue(r.edges.isEmpty())
    }

    @Test
    fun `chain layers follow longest prereq path`() {
        // b←a, c←b, d←a,c → d 在最长链 a→b→c→d 上为 layer 3
        val r = KnowledgeGraphEngine.compute(
            listOf(
                node("a", 1f),
                node("b", 1f, "a"),
                node("c", 1f, "b"),
                node("d", 1f, "a", "c")
            )
        )
        val layerOf = r.nodes.associate { it.kpId to it.layer }
        assertEquals(0, layerOf["a"])
        assertEquals(1, layerOf["b"])
        assertEquals(2, layerOf["c"])
        assertEquals(3, layerOf["d"])
        assertEquals(4, r.layerCount)
    }

    @Test
    fun `three states are correct`() {
        // a 已点亮；b 前置 a 全亮→可点亮；c 无前置未达标→可点亮；x 前置 c 未亮→锁定
        val r = KnowledgeGraphEngine.compute(
            listOf(
                node("a", 0.9f),
                node("b", 0.1f, "a"),
                node("c", 0.1f),
                node("x", 0f, "c")
            )
        )
        val stateOf = r.nodes.associate { it.kpId to it.state }
        assertEquals(NodeState.LIT, stateOf["a"])
        assertEquals(NodeState.READY, stateOf["b"])
        assertEquals(NodeState.READY, stateOf["c"])
        assertEquals(NodeState.LOCKED, stateOf["x"])
    }

    @Test
    fun `locked node suggests actionable ancestors`() {
        // 链 a→b→c，全未点亮：c 锁定；a 无可行动前置（根节点无前置→a 自己就是 actionable）
        val r = KnowledgeGraphEngine.compute(
            listOf(node("a", 0f), node("b", 0f, "a"), node("c", 0f, "b"))
        )
        val c = r.nodes.first { it.kpId == "c" }
        assertEquals(NodeState.LOCKED, c.state)
        // c 的直接前置 b 仍被 a 锁 → 上溯到 a（其前置已空全亮）为可行动
        assertEquals(listOf("a"), c.suggestFirst)
        val b = r.nodes.first { it.kpId == "b" }
        assertEquals(listOf("a"), b.suggestFirst)
        val a = r.nodes.first { it.kpId == "a" }
        assertTrue(a.suggestFirst.isEmpty()) // READY 不给建议
    }

    @Test
    fun `suggest dedupes diamond ancestors and is sorted`() {
        // 菱形：d←b,c；b,c←a。d 锁定时可行动祖先只有 a
        val r = KnowledgeGraphEngine.compute(
            listOf(
                node("a", 0f),
                node("b", 0f, "a"),
                node("c", 0f, "a"),
                node("d", 0f, "b", "c")
            )
        )
        val d = r.nodes.first { it.kpId == "d" }
        assertEquals(listOf("a"), d.suggestFirst)
    }

    @Test
    fun `mixed actionable ancestors are sorted by kpId`() {
        // d←b,c；b 无前置（可行动）、c←a 且 a 未亮（上溯到 a 可行动）
        val r = KnowledgeGraphEngine.compute(
            listOf(
                node("a", 0f),
                node("b", 0f),
                node("c", 0f, "a"),
                node("d", 0f, "b", "c")
            )
        )
        val d = r.nodes.first { it.kpId == "d" }
        assertEquals(listOf("a", "b"), d.suggestFirst) // 升序稳定
    }

    @Test
    fun `cycle is tolerated and layers stay nonnegative`() {
        // a→b→a 环；c←a
        val r = KnowledgeGraphEngine.compute(
            listOf(node("a", 0f, "b"), node("b", 0f, "a"), node("c", 0f, "a"))
        )
        assertTrue(r.nodes.all { it.layer >= 0 })
        assertEquals(3, r.nodes.size)
        // 环内节点安全回退；c 的 layer 来自 a 的截断值，不抛异常即可
        assertTrue(r.layerCount >= 1)
    }

    @Test
    fun `dangling prereq is ignored not fatal`() {
        // 悬空前置「ghost」被忽略：b 按无前置处理 → READY
        val r = KnowledgeGraphEngine.compute(listOf(node("b", 0.1f, "ghost")))
        val b = r.nodes.single()
        assertEquals(NodeState.READY, b.state)
        assertTrue(b.suggestFirst.isEmpty())
        assertTrue(r.edges.isEmpty()) // 悬空不产生边
    }

    @Test
    fun `self loop is tolerated`() {
        val r = KnowledgeGraphEngine.compute(listOf(node("a", 0f, "a")))
        assertEquals(1, r.nodes.size)
        assertTrue(r.nodes.single().layer >= 0)
    }

    @Test
    fun `edges only cover live prereqs and are sorted`() {
        val r = KnowledgeGraphEngine.compute(
            listOf(node("b", 0f, "a", "ghost"), node("a", 1f))
        )
        assertEquals(listOf(GraphEdge("a", "b")), r.edges)
    }

    @Test
    fun `duplicate kpId keeps first occurrence`() {
        val r = KnowledgeGraphEngine.compute(
            listOf(node("a", 0.9f), node("a", 0.1f, "z"))
        )
        assertEquals(1, r.nodes.size)
        assertEquals(NodeState.LIT, r.nodes.single().state) // 首见的 a
    }

    @Test
    fun `shuffled input is deterministic`() {
        val base = listOf(
            node("a", 0.9f), node("b", 0.1f, "a"),
            node("c", 0f, "b"), node("d", 0f, "c")
        )
        val x = KnowledgeGraphEngine.compute(base)
        val y = KnowledgeGraphEngine.compute(base.shuffled())
        assertEquals(x, y) // data class 全字段相等：节点序/边序/分层均稳定
    }

    @Test
    fun `nodes and edges are sorted by kpId`() {
        val r = KnowledgeGraphEngine.compute(
            listOf(node("c", 0f, "a"), node("a", 0f), node("b", 0f, "a"))
        )
        assertEquals(listOf("a", "b", "c"), r.nodes.map { it.kpId })
        assertEquals(listOf(GraphEdge("a", "b"), GraphEdge("a", "c")), r.edges)
    }

    @Test
    fun `cross chapter prereq is preserved in prereqIds but has no edge`() {
        // 模拟跨章：b 的前置 a 不在传入集合（UI 分章切片后引擎只见章内节点）
        val r = KnowledgeGraphEngine.compute(listOf(node("b", 0f, "a")))
        val b = r.nodes.single()
        assertEquals(listOf("a"), b.prereqIds) // 原始前置保留，供 UI 标 ⛓
        assertTrue(r.edges.isEmpty())          // 但不产生图内边
    }

    @Test
    fun `lit threshold boundary`() {
        val r = KnowledgeGraphEngine.compute(
            listOf(node("a", 0.5f), node("b", 0.49f))
        )
        val stateOf = r.nodes.associate { it.kpId to it.state }
        assertEquals(NodeState.LIT, stateOf["a"])       // 达到兜底阈值即点亮
        assertEquals(NodeState.READY, stateOf["b"])     // 略低于阈值，无前置→可点亮
    }

    @Test
    fun `answered node is lit regardless of mastery`() {
        // 有作答即点亮：掌握度 0 但答过题也算亮。
        val r = KnowledgeGraphEngine.compute(
            listOf(
                node("a", 0f).copy(answered = true),
                node("b", 0f, "a")
            )
        )
        assertEquals(NodeState.LIT, r.nodes.first { it.kpId == "a" }.state)
    }

    @Test
    fun `可点亮按掌握度判定 与出题引擎的解锁口径一致`() {
        // 前置答过一题（已点亮）但掌握度 0.2，没到解锁线 0.5：
        // 出题引擎不会给后继出题，图谱不能显示成「可点亮」。
        val weakParent = listOf(
            node("a", 0.2f).copy(answered = true),
            node("b", 0f, "a")
        )
        val b = KnowledgeGraphEngine.compute(weakParent).nodes.first { it.kpId == "b" }
        assertEquals(NodeState.LOCKED, b.state)
        assertEquals(listOf("a"), b.suggestFirst) // 亮了但没练够，仍然建议先回去练它

        val engine = QuestionEngine()
        val mastery = weakParent.associate { it.kpId to it.mastery }
        assertEquals(false, engine.isUnlocked(listOf("a"), mastery))

        // 掌握度到了解锁线：图谱可点亮，出题引擎也解锁
        val strong = listOf(node("a", 0.5f).copy(answered = true), node("b", 0f, "a"))
        val ready = KnowledgeGraphEngine.compute(strong).nodes.first { it.kpId == "b" }
        assertEquals(NodeState.READY, ready.state)
        assertEquals(true, engine.isUnlocked(listOf("a"), strong.associate { it.kpId to it.mastery }))
    }

    @Test
    fun `chapter slice keeps internal edges only`() {
        // 与 UI 切片逻辑等价：跨章边被过滤，章内边保留
        val all = KnowledgeGraphEngine.compute(
            listOf(node("a", 1f), node("b", 0f, "a"), node("x", 0f))
        )
        val chapterIds = setOf("b", "x")
        val internal = all.edges.filter { it.from in chapterIds && it.to in chapterIds }
        assertTrue(internal.isEmpty()) // a→b 是跨章边（a 不在章内）→ 被过滤
    }
}
