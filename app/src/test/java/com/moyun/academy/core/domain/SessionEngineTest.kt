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

    // ---- 原始作答随状态保存 / 选项按局乱序 ----

    @Test
    fun `作答时保存原始作答 进入下一题后清掉`() {
        val cards = listOf(card("c1"), card("c2"))
        val saved = com.moyun.academy.core.model.SavedAnswer(selected = listOf(2))
        var s = engine.start(cards, practice = true, now = 1000L)
        s = engine.reduce(s, SessionEvent.Answer("c1", false, 1500, saved))
        assertThat(s.lastAnswer).isEqualTo(saved)
        s = engine.reduce(s, SessionEvent.Advance)
        assertThat(s.lastAnswer).isNull()
    }

    @Test
    fun `不传选项种子时保持原顺序`() {
        val s = engine.start(listOf(card("c1")), practice = false, now = 1L)
        assertThat(s.cards.single().options).containsExactly("A", "B", "C", "D").inOrder()
    }

    @Test
    fun `选项乱序后正确项跟着搬 同一种子顺序可复现`() {
        val cards = listOf(card("c1"), card("c2"))
        val a = engine.start(cards, practice = false, now = 7L, optionSeed = 7L).cards
        val b = engine.start(cards, practice = false, now = 7L, optionSeed = 7L).cards
        assertThat(a.map { it.options }).isEqualTo(b.map { it.options })
        a.forEach { c ->
            // 选项集合没变，正确答案仍然是原来那个文本
            assertThat(c.options).containsExactly("A", "B", "C", "D")
            assertThat(c.options[c.correctOptionIndexes.single()]).isEqualTo("A")
        }
        // 种子不同 → 排列会变（否则等于没乱序）。多试几个种子，避免恰好同排列的巧合
        val baseline = a.map { it.options }
        val changed = (1L..6L).any { seed ->
            engine.start(cards, practice = false, now = seed, optionSeed = seed).cards.map { it.options } != baseline
        }
        assertThat(changed).isTrue()
    }

    @Test
    fun `判断题也乱序 文本类题的选项不动`() {
        val tf = card("tf").copy(
            type = CardType.TRUE_FALSE, options = listOf("正确", "错误"), correctOptionIndexes = listOf(0)
        )
        val fill = card("fill").copy(
            type = CardType.FILL_BLANK, options = listOf("参考答案"), correctOptionIndexes = listOf(0)
        )
        // 文本题的 options[0] 是参考答案本身，动了判分就错
        val out = engine.start(listOf(tf, fill), practice = false, now = 1L, optionSeed = 3L).cards
        assertThat(out[1].options).containsExactly("参考答案").inOrder()

        // 判断题：选项集合不变、正确答案仍然是原来那个文本；多试几个种子，两种先后顺序都得出现过
        val orders = (1L..8L).map { seed ->
            val shuffled = tf.withShuffledOptions(seed)
            assertThat(shuffled.options).containsExactly("正确", "错误")
            assertThat(shuffled.options[shuffled.correctOptionIndexes.single()]).isEqualTo("正确")
            shuffled.options
        }
        assertThat(orders.any { it == listOf("错误", "正确") }).isTrue()
        assertThat(orders.any { it == listOf("正确", "错误") }).isTrue()
    }
}
