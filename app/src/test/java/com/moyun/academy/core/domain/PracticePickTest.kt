package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import org.junit.Test

/**
 * 专项练习选卡（P6）：弱项特训 / 题型专练 / 宿敌卡清剿 / 领域过滤。
 * 纯 JVM；与日常复习（pickDueCards）的语义差异在这里锁死——
 * 练习不看到期时间，宿敌卡不要求到期。
 */
class PracticePickTest {

    private val engine = QuestionEngine()

    private fun card(id: String, kpId: String, type: CardType = CardType.SINGLE_CHOICE, domain: Domain = Domain.D3) = Card(
        cardId = id, kpId = kpId, domain = domain, type = type,
        question = id, options = listOf("A", "B"), correctOptionIndexes = listOf(0),
        explanation = "", difficulty = 2, mastery = 0.5f
    )

    private fun srs(cardId: String, lapses: Int, dueAt: Long = 0L) = SrsState(
        cardId = cardId, dueAt = dueAt, lapses = lapses
    )

    // ---------- 弱项特训 ----------

    @Test
    fun `弱项特训按所属KP掌握度升序出题`() {
        val cards = listOf(
            card("c-strong", "kp-strong"),   // 0.9
            card("c-weak", "kp-weak"),       // 0.1
            card("c-mid", "kp-mid")          // 0.4
        )
        val mastery = mapOf("kp-strong" to 0.9f, "kp-weak" to 0.1f, "kp-mid" to 0.4f)
        val picked = engine.pickWeakCards(cards, mastery, 2)
        assertThat(picked.map { it.cardId }).containsExactly("c-weak", "c-mid").inOrder()
    }

    @Test
    fun `弱项特训不看到期时间`() {
        // 该卡排期在两周后（未到期），练习依然要能选中它——这正是练习与复习的区别
        val cards = listOf(card("c-future", "kp-a"))
        val mastery = mapOf("kp-a" to 0.2f)
        assertThat(engine.pickWeakCards(cards, mastery, 5)).hasSize(1)
    }

    @Test
    fun `弱项特训同KP内按cardId稳定序`() {
        val cards = listOf(card("c-b", "kp-1"), card("c-a", "kp-1"), card("c-c", "kp-1"))
        val picked = engine.pickWeakCards(cards, mapOf("kp-1" to 0.3f), 3)
        assertThat(picked.map { it.cardId }).containsExactly("c-a", "c-b", "c-c").inOrder()
    }

    // ---------- 题型专练 ----------

    @Test
    fun `题型专练只出指定题型`() {
        val cards = listOf(
            card("c1", "kp-1", CardType.SINGLE_CHOICE),
            card("c2", "kp-2", CardType.MULTIPLE_CHOICE),
            card("c3", "kp-3", CardType.MULTIPLE_CHOICE)
        )
        val picked = engine.pickByType(cards, CardType.MULTIPLE_CHOICE, 5)
        assertThat(picked.map { it.cardId }).containsExactly("c2", "c3")
    }

    // ---------- 宿敌卡清剿 ----------

    @Test
    fun `宿敌卡只出lapses大于0且按答错次数降序`() {
        val cards = listOf(card("c-clean", "kp-1"), card("c-nem2", "kp-2"), card("c-nem3", "kp-3"))
        val srsMap = mapOf(
            "c-clean" to srs("c-clean", lapses = 0),
            "c-nem2" to srs("c-nem2", lapses = 2),
            "c-nem3" to srs("c-nem3", lapses = 3)
        )
        val picked = engine.pickNemesisCards(cards, srsMap, 5)
        assertThat(picked.map { it.cardId }).containsExactly("c-nem3", "c-nem2").inOrder()
    }

    @Test
    fun `宿敌卡不要求到期`() {
        // 排期在两周后也会被选中：错题重练是定向复习，不用等它到期
        val cards = listOf(card("c-1", "kp-1"))
        val srsMap = mapOf("c-1" to srs("c-1", lapses = 1, dueAt = 999_999_999_999L))
        assertThat(engine.pickNemesisCards(cards, srsMap, 5)).hasSize(1)
    }

    @Test
    fun `宿敌卡同次数按到期时间升序`() {
        val cards = listOf(card("c-late", "kp-1"), card("c-early", "kp-2"))
        val srsMap = mapOf(
            "c-late" to srs("c-late", lapses = 2, dueAt = 5_000L),
            "c-early" to srs("c-early", lapses = 2, dueAt = 1_000L)
        )
        val picked = engine.pickNemesisCards(cards, srsMap, 5)
        assertThat(picked.map { it.cardId }).containsExactly("c-early", "c-late").inOrder()
    }

    // ---------- 领域过滤 ----------

    @Test
    fun `领域过滤保留指定领域`() {
        val cards = listOf(
            card("d3", "kp-1", domain = Domain.D3),
            card("d6", "kp-2", domain = Domain.D6)
        )
        assertThat(engine.filterByDomain(cards, Domain.D6).map { it.cardId }).containsExactly("d6")
        assertThat(engine.filterByDomain(cards, null)).hasSize(2)
    }

    // ---------- 边界 ----------

    @Test
    fun `limit小于等于0返回空`() {
        val cards = listOf(card("c-1", "kp-1"))
        assertThat(engine.pickWeakCards(cards, mapOf("kp-1" to 0.1f), 0)).isEmpty()
        assertThat(engine.pickByType(cards, CardType.SINGLE_CHOICE, -1)).isEmpty()
        assertThat(engine.pickNemesisCards(cards, mapOf("c-1" to srs("c-1", lapses = 1)), 0)).isEmpty()
    }

    // ---------- 轮换：练习局每次不该是同一批题 ----------

    @Test
    fun `练习选卡最久没练的先出 没练过的排最前`() {
        val cards = listOf(card("c1", "kp-1"), card("c2", "kp-1"), card("c3", "kp-1"))
        val mastery = mapOf("kp-1" to 0.3f)
        val last = mapOf("c1" to 500L, "c2" to 100L) // c3 从没练过
        assertThat(engine.pickWeakCards(cards, mastery, 2, last).map { it.cardId })
            .containsExactly("c3", "c2").inOrder()
        assertThat(engine.pickByType(cards, CardType.SINGLE_CHOICE, 2, mastery, last).map { it.cardId })
            .containsExactly("c3", "c2").inOrder()
    }

    @Test
    fun `题型专练先按知识点掌握度升序`() {
        // 注释一直写着「按 KP 掌握度升序」，旧实现其实是按 cardId 直接 take
        val cards = listOf(card("a", "kp-strong"), card("b", "kp-weak"))
        val mastery = mapOf("kp-strong" to 0.9f, "kp-weak" to 0.1f)
        assertThat(engine.pickByType(cards, CardType.SINGLE_CHOICE, 5, mastery).map { it.cardId })
            .containsExactly("b", "a").inOrder()
    }

    @Test
    fun `宿敌卡同次数时最久没练的先出`() {
        // 练习局不改 lapses：不轮换的话每次都是 cardId 最靠前的那几道
        val cards = listOf(card("c-late", "kp-1"), card("c-early", "kp-2"))
        val srsMap = mapOf(
            "c-late" to srs("c-late", lapses = 2),
            "c-early" to srs("c-early", lapses = 2)
        )
        val last = mapOf("c-early" to 9_000L, "c-late" to 1_000L)
        assertThat(engine.pickNemesisCards(cards, srsMap, 1, last).map { it.cardId })
            .containsExactly("c-late")
    }
}
