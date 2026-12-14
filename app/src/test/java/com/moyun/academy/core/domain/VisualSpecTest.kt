package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 分步可视化解析器测试。
 *
 * 重点不是「能否解析正确数据」，而是**脏数据不能拖垮整份文件**——
 * kp_visual.json 是手写内容，一个知识点写错不该让所有讲义页变空白。
 */
class VisualSpecTest {
    @Test fun indexZeroDoesNotHighlightEveryZeroValue() {
        val state = FrameState(numbers = listOf(40, 0, 0, 0, 0, 0), marks = listOf("0"))
        assertThat(state.numbers.indices.filter(state::markedIndex)).containsExactly(0)
    }


    @Test
    fun `解析数组图元的多帧`() {
        val text = """
        {
          "D2.1.1.001": {
            "title": "冒泡排序一轮",
            "kind": "array",
            "caption": "相邻两两比较，大的往后挪",
            "frames": [
              {"caption": "比较 5 与 2", "state": {"array": [5,2,4,1], "highlight": [0,1]}},
              {"caption": "交换后", "state": {"array": [2,5,4,1], "highlight": [1,2]}}
            ]
          }
        }
        """.trimIndent()
        val all = VisualSpecParser.parseAll(text)
        assertThat(all).hasSize(1)
        val spec = all.getValue("D2.1.1.001")
        assertThat(spec.kind).isEqualTo("array")
        assertThat(spec.supported).isTrue()
        assertThat(spec.usable).isTrue()
        assertThat(spec.frames).hasSize(2)
        assertThat(spec.frames[0].state.numbers).containsExactly(5, 2, 4, 1).inOrder()
        assertThat(spec.frames[0].state.marks).containsExactly("0", "1").inOrder()
        assertThat(spec.frames[1].state.numbers).containsExactly(2, 5, 4, 1).inOrder()
        assertThat(spec.frames[0].caption).isEqualTo("比较 5 与 2")
    }

    @Test
    fun `解析指针与标记`() {
        val text = """
        {
          "D2.2.2.001": {
            "kind": "pointer",
            "frames": [
              {"caption": "双指针向内收", "state": {"array": [1,3,5,7],
                "pointers": {"left": "0", "right": "3"}, "visited": ["0"]}}
            ]
          }
        }
        """.trimIndent()
        val spec = VisualSpecParser.parseAll(text).getValue("D2.2.2.001")
        assertThat(spec.frames[0].state.pointers).containsExactly("left", "0", "right", "3")
        // visited 与 highlight 都收进 marks
        assertThat(spec.frames[0].state.marks).contains("0")
    }

    @Test
    fun `解析树节点与布尔标记`() {
        val text = """
        {
          "D2.3.1.001": {
            "kind": "tree",
            "frames": [
              {"caption": "访问根", "state": {"nodes": ["A","B","C"],
                "highlight": ["A"], "flags": {"visitedA": true}}}
            ]
          }
        }
        """.trimIndent()
        val spec = VisualSpecParser.parseAll(text).getValue("D2.3.1.001")
        assertThat(spec.kind).isEqualTo("tree")
        assertThat(spec.frames[0].state.labels).containsExactly("A", "B", "C").inOrder()
        assertThat(spec.frames[0].state.flags).containsEntry("visitedA", true)
    }

    @Test
    fun `未知图元类型标为不支持但不崩`() {
        val text = """{"X.1": {"kind": "hologram", "frames": [{"caption":"c","state":{}}]}}"""
        val spec = VisualSpecParser.parseAll(text).getValue("X.1")
        assertThat(spec.supported).isFalse()
        // 不支持 → 不可用，渲染层据此不画
        assertThat(spec.usable).isFalse()
    }

    @Test
    fun `没有帧的数据被判为不可用`() {
        val text = """{"X.2": {"kind": "array", "frames": []}}"""
        // 空帧没有展示价值，解析阶段就丢掉整条
        assertThat(VisualSpecParser.parseAll(text)).doesNotContainKey("X.2")
    }

    @Test
    fun `缺 state 的帧被丢弃其余帧保留`() {
        val text = """
        {
          "X.3": {
            "kind": "array",
            "frames": [
              {"caption": "坏帧"},
              {"caption": "好帧", "state": {"array": [1,2]}}
            ]
          }
        }
        """.trimIndent()
        val spec = VisualSpecParser.parseAll(text).getValue("X.3")
        assertThat(spec.frames).hasSize(1)
        assertThat(spec.frames[0].caption).isEqualTo("好帧")
    }

    @Test
    fun `单个知识点坏数据不影响其它知识点`() {
        val text = """
        {
          "GOOD": {"kind": "array", "frames": [{"caption":"ok","state":{"array":[1]}}]},
          "BAD":  "这不是对象",
          "GOOD2": {"kind": "tree", "frames": [{"caption":"ok","state":{"nodes":["A"]}}]}
        }
        """.trimIndent()
        val all = VisualSpecParser.parseAll(text)
        assertThat(all).containsKey("GOOD")
        assertThat(all).containsKey("GOOD2")
        assertThat(all).doesNotContainKey("BAD")
    }

    @Test
    fun `整份文件不是合法 JSON 时返回空表而不是抛异常`() {
        assertThat(VisualSpecParser.parseAll("{ not json")).isEmpty()
        assertThat(VisualSpecParser.parseAll("")).isEmpty()
    }
}
