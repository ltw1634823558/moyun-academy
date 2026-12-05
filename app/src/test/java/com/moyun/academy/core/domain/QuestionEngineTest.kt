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

    private fun srs(cardId: String, dueAt: Long, lapses: Int = 0) = SrsState(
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

    // ---------- 新卡节奏：先清复习任务，新卡按每局上限放行 ----------

    @Test
    fun `includeNew 为 false 时只取学过的到期卡`() {
        val now = 1_000_000L
        val cards = listOf(card("fresh", "K1"), card("lapsed", "K1"), card("seen", "K1"), card("locked", "K2"))
        val srsMap = mapOf(
            "fresh" to srs("fresh", now - 1, lapses = 0),      // 从没见过 → 新卡
            "lapsed" to srs("lapsed", now - 1, lapses = 1),    // 答错过 → 学过
            "seen" to SrsState("seen", repetitions = 2, dueAt = now - 1),
            "locked" to srs("locked", now - 1, lapses = 0)
        )
        // 默认行为不变：到期卡全取（宿敌优先，再按 cardId）
        assertThat(engine.pickDueCards(cards, srsMap, now, 10, setOf("K1")).map { it.cardId })
            .containsExactly("lapsed", "fresh", "seen").inOrder()
        assertThat(engine.pickDueCards(cards, srsMap, now, 10, setOf("K1"), includeNew = false).map { it.cardId })
            .containsExactly("lapsed", "seen").inOrder()
    }

    @Test
    fun `新卡每局限量 只进取得到且没学过的卡`() {
        val now = 1_000_000L
        val cards = (1..8).map { card("n$it", "K1") } + card("locked", "K2")
        val srsMap = cards.associate { c ->
            // n8 的首见日期还没到，其余都已到
            c.cardId to srs(c.cardId, if (c.cardId == "n8") now + 50 else now - 10)
        }
        assertThat(engine.pickNewCards(cards, srsMap, now, 3, setOf("K1")).map { it.cardId })
            .containsExactly("n1", "n2", "n3").inOrder()
        // 还没到首见日期的排在已到的后面
        assertThat(engine.pickNewCards(cards, srsMap, now, 8, setOf("K1")).map { it.cardId }.last()).isEqualTo("n8")
        // 排除已选的卡
        assertThat(engine.pickNewCards(cards, srsMap, now, 8, setOf("K1"), excludeCardIds = setOf("n1")))
            .doesNotContain(cards[0])
    }

    @Test
    fun `首见日期全都没到时也照样放行 不至于开不了局`() {
        // 首见日期按 UTC 零点算，东八区早上八点前装的用户当天的卡都「还没到」
        val now = 1_000_000L
        val cards = listOf(card("u1", "K1"), card("u2", "K1"))
        val srsMap = cards.associate { it.cardId to srs(it.cardId, now + 100) }
        assertThat(engine.pickNewCards(cards, srsMap, now, 5, setOf("K1"))).hasSize(2)
        assertThat(engine.pickNewCards(cards, srsMap, now, 0, setOf("K1"))).isEmpty()
    }

    @Test
    fun `学过的判定 答对过或答错过都算`() {
        assertThat(engine.isSeen(null)).isFalse()
        assertThat(engine.isSeen(srs("c", 0, lapses = 0))).isFalse()
        assertThat(engine.isSeen(SrsState("c", repetitions = 1))).isTrue()
        assertThat(engine.isSeen(srs("c", 0, lapses = 1))).isTrue()
    }
}
