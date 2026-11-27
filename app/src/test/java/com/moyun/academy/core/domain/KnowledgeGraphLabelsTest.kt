package com.moyun.academy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P46：图谱朗读文案单测。
 *
 * 这些断言等价于读屏用户实际听到的句子——文案一旦漂移（少个逗号、把「锁定」写成「锁」、
 * 忘了说「建议先学」），TalkBack 用户就拿不到信息，而 Canvas 上什么都看不出来。
 */
class KnowledgeGraphLabelsTest {

    private fun placed(
        id: String,
        title: String = "标题-$id",
        mastery: Float = 0f,
        state: NodeState = NodeState.LOCKED,
        prereqs: List<String> = emptyList(),
        suggest: List<String> = emptyList()
    ) = PlacedNode(
        kpId = id,
        title = title,
        mastery = mastery,
        layer = 0,
        state = state,
        prereqIds = prereqs,
        suggestFirst = suggest
    )

    @Test
    fun `lit node reads state without suggestion`() {
        val s = KnowledgeGraphLabels.nodeLabel(
            placed("D1.1.1.001", "存储程序思想", 1f, NodeState.LIT, suggest = listOf("X")),
            crossChapter = false
        )
        assertEquals("D1.1.1.001 存储程序思想，掌握度 100%，已点亮", s)
    }

    @Test
    fun `ready node is spelled 可点亮`() {
        val s = KnowledgeGraphLabels.nodeLabel(
            placed("D2.3.1.002", "递归出口", 0.5f, NodeState.READY),
            crossChapter = false
        )
        assertTrue("必须用完整词「可点亮」：$s", s.endsWith("，可点亮"))
        assertTrue(s.contains("掌握度 50%"))
    }

    @Test
    fun `locked node carries actionable suggestion`() {
        val s = KnowledgeGraphLabels.nodeLabel(
            placed(
                "D3.2.1.004", "页表", 0.2f, NodeState.LOCKED,
                suggest = listOf("D3.1.2.001", "D3.1.2.002")
            ),
            crossChapter = false
        )
        assertEquals(
            "D3.2.1.004 页表，掌握度 20%，锁定，建议先学 D3.1.2.001、D3.1.2.002",
            s
        )
    }

    @Test
    fun `locked node without suggestion omits the clause`() {
        val s = KnowledgeGraphLabels.nodeLabel(
            placed("D3.2.1.004", "页表", 0f, NodeState.LOCKED, suggest = emptyList()),
            crossChapter = false
        )
        assertFalse("没有建议时不应出现空壳「建议先学」：$s", s.contains("建议先学"))
        assertEquals("D3.2.1.004 页表，掌握度 0%，锁定", s)
    }

    @Test
    fun `cross chapter prerequisite is spoken not just drawn`() {
        val s = KnowledgeGraphLabels.nodeLabel(
            placed("D4.1.1.003", "虚拟 DOM", 0.1f, NodeState.LOCKED, prereqs = listOf("D3.1.1.001")),
            crossChapter = true
        )
        assertTrue("「⛓」必须转成文字：$s", s.contains("含跨章前置"))
        // 跨章标记排在状态之后、建议之前，顺序乱了读起来像两件事
        assertTrue(s.indexOf("锁定") < s.indexOf("含跨章前置"))
    }

    @Test
    fun `mastery is truncated to whole percent like the list view`() {
        // 列表视图口径是 (mastery * 100).toInt()：0.799 → 79，0.8 → 80，不四舍五入
        assertEquals(79, percentOf(0.799f))
        assertEquals(80, percentOf(0.8f))
        assertEquals(0, percentOf(0.009f))
        assertEquals(100, percentOf(1f))
    }

    private fun percentOf(m: Float): Int =
        KnowledgeGraphLabels.nodeLabel(
            placed("D1.1.1.001", "t", m, NodeState.LIT), crossChapter = false
        ).substringAfter("掌握度 ").substringBefore('%').toInt()

    @Test
    fun `chapter label counts the three states itself`() {
        val nodes = listOf(
            placed("D1.1.1.001", state = NodeState.LIT, mastery = 0.9f),
            placed("D1.1.1.002", state = NodeState.READY),
            placed("D1.1.1.003", state = NodeState.LOCKED),
            placed("D1.1.1.004", state = NodeState.LOCKED)
        )
        assertEquals(
            "D1.1 编程语言 章节图谱，共 4 个节点，已点亮 1、可点亮 1、锁定 2",
            KnowledgeGraphLabels.chapterLabel("D1.1", "编程语言", nodes)
        )
    }

    @Test
    fun `chapter label omits blank domain instead of leaving double space`() {
        val s = KnowledgeGraphLabels.chapterLabel("D6.4", "", emptyList())
        assertEquals("D6.4 章节图谱，共 0 个节点，已点亮 0、可点亮 0、锁定 0", s)
        assertFalse("空白领域名不应留下两个连续空格：$s", s.contains("  "))
    }

    @Test
    fun `chapter label is self consistent with node count`() {
        // 三态计数之和必须等于「共 N 个节点」，否则读屏会听到自相矛盾的章节
        val nodes = (1..7).map { i ->
            placed("D8.1.1.00$i", state = NodeState.entries[i % 3])
        }
        val s = KnowledgeGraphLabels.chapterLabel("D8.1", "安全合规", nodes)
        val total = Regex("共 (\\d+) 个节点").find(s)!!.groupValues[1].toInt()
        val parts = Regex("已点亮 (\\d+)、可点亮 (\\d+)、锁定 (\\d+)").find(s)!!.groupValues
        assertEquals(7, total)
        assertEquals(total, parts[1].toInt() + parts[2].toInt() + parts[3].toInt())
    }

    @Test
    fun `legend explains colors and the chain mark in one sentence`() {
        // 视觉上是四个色块 + 一个符号；读屏只应听到一句有上下文的话
        assertTrue(KnowledgeGraphLabels.LEGEND.startsWith("图例："))
        listOf("已点亮", "可点亮", "锁定", "跨章前置").forEach {
            assertTrue("图例缺少「$it」：${KnowledgeGraphLabels.LEGEND}", KnowledgeGraphLabels.LEGEND.contains(it))
        }
    }
}
