package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import org.junit.Test

/** 出题引擎单测（17.4 单测重点 + TC-P1-01/02/05）。纯 JVM。 */
class QuestionEngineTest {

    private val engine = QuestionEngine()

    private fun kp(id: String, mastery: Float = 0f, sort: Int = 0) = KnowledgePoint(
        kpId = id, domain = Domain.D3, title = id, statement = "", difficulty = 2,
        targetLevel = 3, currentLevel = 1, mastery = mastery, sourceRef = "", sortOrder = sort
    )

    private fun card(id: String, kpId: String) = Card(
        cardId = id, kpId = kpId, domain = Domain.D3, type = CardType.SINGLE_CHOICE,
        question = id, options = listOf("A", "B"), correctOptionIndexes = listOf(0),
        explanation = "", difficulty = 2, mastery = 0.5f
    )

    private fun srs(cardId: String, dueAt: Long, lapses: Int) = SrsState(
        cardId = cardId, dueAt = dueAt, lapses = lapses
    )

    // TC-P1-01：含环 KP 包被拒，并给出环路径
    @Test
    fun `TC-P1-01 DAG 环检测拒绝环包`() {
        val kps = listOf(kp("A"), kp("B"), kp("C"))
        val withCycle = mapOf("A" to listOf("C"), "B" to listOf("A"), "C" to listOf("B"))
        val result = engine.validateDAG(kps, withCycle)
        assertThat(result.valid).isFalse()
        assertThat(result.cyclePath).isNotEmpty()
    }

    @Test
    fun `validateDAG 无环且引用存在则通过`() {
        val kps = listOf(kp("A"), kp("B"), kp("C"))
        val acyclic = mapOf("A" to emptyList<String>(), "B" to listOf("A"), "C" to listOf("A", "B"))
        assertThat(engine.validateDAG(kps, acyclic).valid).isTrue()
    }

    @Test
    fun `validateDAG 前置引用未知KP被拒`() {
        val result = engine.validateDAG(listOf(kp("A")), mapOf("A" to listOf("GHOST")))
        assertThat(result.valid).isFalse()
    }

    // TC-P1-02：前置 mastery < 0.8 不进入抽题池（解锁判定）
    @Test
    fun `TC-P1-02 前置掌握度不足则不解锁`() {
        assertThat(engine.isUnlocked(listOf("A"), mapOf("A" to 0.49f))).isFalse()
        assertThat(engine.isUnlocked(listOf("A"), mapOf("A" to 0.5f))).isTrue()
        assertThat(engine.isUnlocked(listOf("A", "B"), mapOf("A" to 0.9f, "B" to 0.81f))).isTrue()
        assertThat(engine.isUnlocked(emptyList(), emptyMap())).isTrue()
    }

    // TC-P1-05：宿敌卡(lapses 高)排在到期卡前面
    @Test
    fun `TC-P1-05 宿敌卡优先于普通到期卡`() {
        val now = 1_000_000L
        val nemesis = card("nemesis", "K1")
        val normal = card("normal", "K1")
        val locked = card("locked", "K2")
        val srsMap = mapOf(
            "nemesis" to srs("nemesis", now - 5000, lapses = 5),
            "normal" to srs("normal", now - 9000, lapses = 0),
            "locked" to srs("locked", now - 9000, lapses = 9)
        )
        val picked = engine.pickDueCards(
            listOf(normal, nemesis, locked), srsMap, now, limit = 10, unlockedKpIds = setOf("K1")
        )
        assertThat(picked.map { it.cardId }).containsExactly("nemesis", "normal").inOrder()
    }

    @Test
    fun `pickDueCards limit 边界与未到期过滤`() {
        val now = 1_000_000L
        val cards = (1..5).map { card("c$it", "K1") }
        val srsMap = cards.associate { it.cardId to srs(it.cardId, now - 1, lapses = 0) }
        assertThat(engine.pickDueCards(cards, srsMap, now, 0, setOf("K1"))).isEmpty()
        assertThat(engine.pickDueCards(cards, srsMap, now, 2, setOf("K1"))).hasSize(2)
        val future = mapOf("c1" to srs("c1", now + 1, lapses = 0))
        assertThat(engine.pickDueCards(listOf(cards[0]), future, now, 10, setOf("K1"))).isEmpty()
    }

    @Test
    fun `recommendNext 推荐已掌握KP的直接后继`() {
        val kps = listOf(kp("A", 0.9f, 0), kp("B", 0f, 1), kp("C", 0f, 2))
        val prereq = mapOf("A" to emptyList<String>(), "B" to listOf("A"), "C" to listOf("B"))
        val next = engine.recommendNext(setOf("A"), kps, prereq)
        assertThat(next.map { it.kpId }).containsExactly("B")
    }

    // P2 修复：到期卡不足时补练，但绝不越过解锁门槛
    @Test
    fun `补练只取已解锁范围且排除已选卡`() {
        val cards = listOf(card("c1", "K1"), card("c2", "K1"), card("c3", "K2"))
        val srsMap = mapOf(
            "c1" to srs("c1", 1_000L, 0),
            "c2" to srs("c2", 2_000L, 0),
            "c3" to srs("c3", 500L, 0)
        )
        val picked = engine.pickTopUpCards(
            candidates = cards, srsMap = srsMap, limit = 5,
            unlockedKpIds = setOf("K1"), excludeCardIds = setOf("c1")
        )
        assertThat(picked.map { it.cardId }).containsExactly("c2")
    }

    @Test
    fun `补练按最久未复习优先并遵守limit`() {
        val cards = listOf(card("c1", "K1"), card("c2", "K1"), card("c3", "K1"))
        val srsMap = mapOf(
            "c1" to srs("c1", 9_000L, 0),
            "c2" to srs("c2", 1_000L, 0),
            "c3" to srs("c3", 5_000L, 0)
        )
        val picked = engine.pickTopUpCards(cards, srsMap, limit = 2, unlockedKpIds = setOf("K1"))
        assertThat(picked.map { it.cardId }).containsExactly("c2", "c3").inOrder()
    }

    @Test
    fun `补练limit为0或无可用卡时返回空`() {
        val cards = listOf(card("c1", "K1"))
        val srsMap = mapOf("c1" to srs("c1", 0L, 0))
        assertThat(engine.pickTopUpCards(cards, srsMap, 0, setOf("K1"))).isEmpty()
        assertThat(engine.pickTopUpCards(cards, srsMap, 3, setOf("K9"))).isEmpty()
    }
}
