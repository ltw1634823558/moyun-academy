package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.SessionEvent
import org.junit.Test

/**
 * SessionEngine 纯函数测试：开局、答题、推进、评分。
 */
class SessionEngineTest {

    private val engine = SessionEngine()

    private fun card(id: String) = Card(
        cardId = id,
        kpId = "D1.1.1.001",
        domain = com.moyun.academy.core.model.Domain.D1,
        type = CardType.SINGLE_CHOICE,
        question = "Q$id",
        options = listOf("A", "B", "C", "D"),
        correctOptionIndexes = listOf(0),
        explanation = "",
        difficulty = 3,
        mastery = 0f
    )

    @Test
    fun `开局生成正确题数`() {
        val cards = listOf(card("c1"), card("c2"), card("c3"), card("c4"), card("c5"))
        val s = engine.start(cards, practice = true, now = 1000L)
        assertThat(s.cards).hasSize(5)
        assertThat(s.practice).isTrue()
    }

    @Test
    fun `答题后正确数增加`() {
        val cards = listOf(card("c1"), card("c2"))
        var s = engine.start(cards, practice = true, now = 1000L)
        s = engine.reduce(s, SessionEvent.Answer("c1", correct = true, costMs = 3000))
        assertThat(s.correctCount).isEqualTo(1)
    }

    @Test
    fun `答错后正确数不变`() {
        val cards = listOf(card("c1"), card("c2"))
        var s = engine.start(cards, practice = true, now = 1000L)
        s = engine.reduce(s, SessionEvent.Answer("c1", correct = false, costMs = 5000))
        assertThat(s.correctCount).isEqualTo(0)
    }

    @Test
    fun `gradeOf 评分规则`() {
        // 答对 <3s = 5, 3-8s = 4, >8s = 3
        assertThat(SessionEngine.gradeOf(true, 2000)).isEqualTo(5)
        assertThat(SessionEngine.gradeOf(true, 5000)).isEqualTo(4)
        assertThat(SessionEngine.gradeOf(true, 10000)).isEqualTo(3)
        // 答错 = 1
        assertThat(SessionEngine.gradeOf(false, 2000)).isEqualTo(1)
    }

    @Test
    fun `连击正确计数`() {
        val cards = listOf(card("c1"), card("c2"), card("c3"))
        var s = engine.start(cards, practice = true, now = 1000L)
        s = engine.reduce(s, SessionEvent.Answer("c1", true, 2000))
        s = engine.reduce(s, SessionEvent.Advance)
        s = engine.reduce(s, SessionEvent.Answer("c2", true, 2000))
        s = engine.reduce(s, SessionEvent.Advance)
        s = engine.reduce(s, SessionEvent.Answer("c3", false, 2000))
        assertThat(s.maxCombo).isEqualTo(2)
    }

    @Test
    fun `幂等保护重复答题不重复计分`() {
        val cards = listOf(card("c1"), card("c2"))
        var s = engine.start(cards, practice = true, now = 1000L)
        s = engine.reduce(s, SessionEvent.Answer("c1", true, 2000))
        s = engine.reduce(s, SessionEvent.Answer("c1", true, 2000)) // 重复
        assertThat(s.correctCount).isEqualTo(1)
    }

    // ---- skip：判题沙箱不可用时「跳过而不判错」 ----

    @Test
    fun `skip 跳过当前题不计对错`() {
        val cards = listOf(card("c1"), card("c2"), card("c3"))
        var s = engine.start(cards, practice = false, now = 1000L)
        s = engine.skip(s)
        assertThat(s.currentIndex).isEqualTo(1)
        assertThat(s.logs).isEmpty()
        assertThat(s.correctCount).isEqualTo(0)
        // 不在 QUESTION_SHOW（例如已答待推进）时不生效，避免重复推进
        val answered = engine.reduce(s, SessionEvent.Answer("c2", true, 2000))
        val stillResolve = engine.skip(answered)
        assertThat(stillResolve.currentIndex).isEqualTo(answered.currentIndex)
    }

    @Test
    fun `skip 最后一题直接结束且不记日志`() {
        val cards = listOf(card("c1"))
        var s = engine.start(cards, practice = false, now = 1000L)
        s = engine.skip(s)
        assertThat(s.phase).isEqualTo(com.moyun.academy.core.model.StudySession.Phase.FINISHED)
        assertThat(s.logs).isEmpty()
        assertThat(s.correctCount).isEqualTo(0)
    }
}
