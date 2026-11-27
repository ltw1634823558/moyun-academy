package com.moyun.academy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P18：回炉补漏引擎单测（纯 JVM，无 Android 依赖）。 */
class RemediationEngineTest {

    private val now = 1_700_000_000_000L
    private val day = 86_400_000L

    private fun wrong(id: String, kp: String) = RemediationWrong(id, kp)
    private fun cand(id: String, kp: String, dueIn: Long) =
        RemediationCandidate(id, kp, now + dueIn)

    private val defaultConfig = RemediationConfig()

    @Test
    fun `empty wrong cards yields empty result`() {
        val r = RemediationEngine.evaluate(
            wrongCards = emptyList(),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0f),
            candidates = listOf(cand("c1", "kpPre", day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertTrue(r.groups.isEmpty())
        assertEquals(0, r.pulledCount)
    }

    @Test
    fun `kp without prereqs yields empty result`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to emptyList()),
            masteryOf = emptyMap(),
            candidates = listOf(cand("c1", "kpPre", day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertTrue(r.groups.isEmpty())
    }

    @Test
    fun `strong prereq is not remediated`() {
        // 前置掌握度 0.85 ≥ 0.8 → 不算「低」，不回炉
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.85f),
            candidates = listOf(cand("c1", "kpPre", day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertTrue(r.groups.isEmpty())
    }

    @Test
    fun `weak prereq pulls future-due cards`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.3f),
            kpTitles = mapOf("kpPre" to "前置点"),
            candidates = listOf(cand("c1", "kpPre", day), cand("c2", "kpPre", 2 * day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertEquals(1, r.groups.size)
        val g = r.groups.single()
        assertEquals("kpPre", g.kpId)
        assertEquals("前置点", g.kpTitle)
        assertEquals(0.3f, g.mastery, 1e-6f)
        assertEquals(listOf("w1"), g.triggeredBy)
        assertEquals(2, r.pulledCount)
    }

    @Test
    fun `already-due cards are skipped and counted`() {
        // dueAt <= now 的卡本就在复习队列里，不重复拉入
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.2f),
            candidates = listOf(cand("c1", "kpPre", 0), cand("c2", "kpPre", -day), cand("c3", "kpPre", day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertEquals(listOf("c3"), r.groups.single().cardIds)
        assertEquals(1, r.pulledCount)
        assertEquals(2, r.skippedAlreadyDue)
    }

    @Test
    fun `cards answered this battle are excluded`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.2f),
            candidates = listOf(cand("c1", "kpPre", day), cand("c2", "kpPre", 2 * day)),
            answeredCardIds = setOf("c1", "w1"),
            now = now
        )
        assertEquals(listOf("c2"), r.groups.single().cardIds)
    }

    @Test
    fun `per-kp limit caps cards`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.2f),
            candidates = (1..5).map { cand("c$it", "kpPre", it * day) },
            answeredCardIds = emptySet(),
            now = now
        )
        assertEquals(defaultConfig.maxCardsPerKp, r.groups.single().cardIds.size)
        assertEquals(5 - defaultConfig.maxCardsPerKp, r.skippedOverLimit)
    }

    @Test
    fun `global limit caps total across kps`() {
        // 三个薄弱前置 KP，每 KP 3 张候选；maxCardsTotal=5 → 只能取 5 张
        val prereqs = listOf("p1", "p2", "p3")
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to prereqs),
            masteryOf = prereqs.associateWith { 0.1f },
            candidates = prereqs.flatMap { p -> (1..3).map { cand("${p}_c$it", p, it * day) } },
            answeredCardIds = emptySet(),
            now = now
        )
        assertEquals(defaultConfig.maxCardsTotal, r.pulledCount)
    }

    @Test
    fun `shared weak prereq across wrong answers is deduped`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA"), wrong("w2", "kpB")),
            prereqsOf = mapOf("kpA" to listOf("kpPre"), "kpB" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.1f),
            candidates = listOf(cand("c1", "kpPre", day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertEquals(1, r.groups.size)
        assertEquals(listOf("c1"), r.groups.single().cardIds)
        assertEquals(1, r.pulledCount)
        // 触发归因包含两条错题
        assertEquals(listOf("w1", "w2"), r.groups.single().triggeredBy)
    }

    @Test
    fun `weakest kp is remediated first under global pressure`() {
        // p1(0.1) p2(0.7) p3(0.3)：按掌握度升序 p1 → p3 → p2；预算 2 → p1、p3 各 1 张后耗尽
        val config = RemediationConfig(maxCardsPerKp = 1, maxCardsTotal = 2)
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("p1", "p2", "p3")),
            masteryOf = mapOf("p1" to 0.1f, "p2" to 0.7f, "p3" to 0.3f),
            candidates = listOf(
                cand("c1", "p1", day), cand("c2", "p2", day), cand("c3", "p3", day)
            ),
            answeredCardIds = emptySet(),
            now = now,
            config = config
        )
        assertEquals(listOf("p1", "p3"), r.groups.map { it.kpId })
        assertEquals(2, r.pulledCount)
    }

    @Test
    fun `furthest due card is pulled first within a kp`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.2f),
            candidates = listOf(
                cand("near", "kpPre", day), cand("far", "kpPre", 30 * day), cand("mid", "kpPre", 5 * day)
            ),
            answeredCardIds = emptySet(),
            now = now
        )
        // maxCardsPerKp=2 → 取到期最远的 far、mid
        assertEquals(listOf("far", "mid"), r.groups.single().cardIds)
    }

    @Test
    fun `missing mastery is treated as low`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpGhost")),
            masteryOf = emptyMap(),  // 掌握度查不到 → 按 0f（低）
            candidates = listOf(cand("c1", "kpGhost", day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertEquals(1, r.groups.size)
        assertEquals(0f, r.groups.single().mastery, 1e-6f)
    }

    @Test
    fun `shuffled input is deterministic`() {
        val wrongs = listOf(wrong("w1", "kpA"), wrong("w2", "kpB"), wrong("w3", "kpA"))
        val prereqs = mapOf("kpA" to listOf("p1", "p2"), "kpB" to listOf("p2", "p3"))
        val mastery = mapOf("p1" to 0.1f, "p2" to 0.5f, "p3" to 0.2f)
        val candidates = listOf(
            cand("c1", "p1", day), cand("c2", "p1", 2 * day),
            cand("c3", "p2", day), cand("c4", "p3", day)
        )
        val x = RemediationEngine.evaluate(
            wrongs, prereqs, mastery, emptyMap(), candidates, emptySet(), now
        )
        val y = RemediationEngine.evaluate(
            wrongs.shuffled(), prereqs, mastery, emptyMap(), candidates.shuffled(), emptySet(), now
        )
        assertEquals(x, y) // data class 全字段相等：组序/卡序/计数均稳定
    }

    @Test
    fun `duplicate candidate cards are deduped`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.1f),
            candidates = listOf(cand("c1", "kpPre", day), cand("c1", "kpPre", day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertEquals(listOf("c1"), r.groups.single().cardIds)
        assertEquals(1, r.pulledCount)
    }

    @Test
    fun `weak kp with no candidate cards creates no group`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("kpPre")),
            masteryOf = mapOf("kpPre" to 0.1f),
            candidates = emptyList(),  // 该前置 KP 无候选卡
            answeredCardIds = emptySet(),
            now = now
        )
        assertTrue(r.groups.isEmpty())
        assertEquals(0, r.pulledCount)
    }

    @Test
    fun `all weak prereqs of one wrong kp are remediated`() {
        val r = RemediationEngine.evaluate(
            wrongCards = listOf(wrong("w1", "kpA")),
            prereqsOf = mapOf("kpA" to listOf("p1", "p2")),
            masteryOf = mapOf("p1" to 0.1f, "p2" to 0.2f),
            candidates = listOf(cand("c1", "p1", day), cand("c2", "p2", day)),
            answeredCardIds = emptySet(),
            now = now
        )
        assertEquals(listOf("p1", "p2"), r.groups.map { it.kpId }.sorted())
        assertEquals(2, r.pulledCount)
    }
}
