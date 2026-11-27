package com.moyun.academy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P46：图谱章节排序单测。
 *
 * 这一条是设备端走查用例发现真问题的产物：换成数值序之前，图谱里 D2.10~D2.19 排在 D2.2 之前，
 * 8 个领域里 3 个跨两位数，学习路径整段错位。
 */
class ChapterOrderingTest {

    @Test
    fun `two digit chapter sorts after single digit`() {
        val actual = ChapterOrdering.sorted(listOf("D2.10", "D2.2", "D2.1"))
        assertEquals(listOf("D2.1", "D2.2", "D2.10"), actual)
    }

    @Test
    fun `domains are ordered by number not by string`() {
        // 字符串序下 "D10.1" < "D9.9"；数值序必须反过来
        assertEquals(
            listOf("D9.9", "D10.1"),
            ChapterOrdering.sorted(listOf("D10.1", "D9.9"))
        )
    }

    @Test
    fun `full device chapter set is monotonic after sorting`() {
        // 设备实测的 8 个领域章数（D2 19 / D3 18 / D6 31 …），构造乱序输入再排
        val chapters = buildList {
            (1..8).forEach { d ->
                val count = mapOf(1 to 3, 2 to 19, 3 to 18, 4 to 3, 5 to 3, 6 to 31, 7 to 3, 8 to 3).getValue(d)
                (1..count).forEach { add("D$d.$it") }
            }
        }.shuffled(java.util.Random(7))

        val sorted = ChapterOrdering.sorted(chapters)
        assertEquals(chapters.size, sorted.size)
        assertEquals(sorted.toSortedSet().size, sorted.size)
        // 逐项检查 key 单调不减
        sorted.zipWithNext { a, b ->
            val (kaD, kaI) = ChapterOrdering.key(a)
            val (kbD, kbI) = ChapterOrdering.key(b)
            assertTrue("$a 排在了 $b 前面", kaD < kbD || (kaD == kbD && kaI <= kbI))
        }
        assertEquals("D2.2", sorted[sorted.indexOf("D2.1") + 1])
    }

    @Test
    fun `malformed chapter goes last without throwing`() {
        val sorted = ChapterOrdering.sorted(listOf("D1.1", "乱码", "D.x", "D2"))
        assertEquals(listOf("D1.1", "D2", "乱码", "D.x"), sorted)
    }

    @Test
    fun `same input yields same output`() {
        val input = listOf("D3.2", "D1.1", "D3.1", "D1.2")
        assertEquals(ChapterOrdering.sorted(input), ChapterOrdering.sorted(input))
    }
}
