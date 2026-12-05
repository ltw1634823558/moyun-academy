package com.moyun.academy.ui.study

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.AnswerLog
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.SavedAnswer
import com.moyun.academy.core.model.StudySession
import org.junit.Test

/**
 * 会话恢复时的反馈态推导（真机缺陷回归）。
 *
 * 缺陷原貌：退出答题页再进来，会话从 SharedPreferences 恢复成 phase=RESOLVE
 * （本题已答、等下一题），但 feedback 没有一起还原。界面靠
 * `feedback == null` 决定底部按钮文案——于是显示"提交"，用户点它时
 * StudyViewModel.answer() 首行 `if (phase != QUESTION_SHOW) return` 直接退出，
 * 按钮永远点不动。真机上表现为"提交按钮失效，只能退出"。
 *
 * 这里锁住的正反两面：
 *  - RESOLVE + 有本题作答 → 必须给出 feedback（界面才会显示"下一题"）
 *  - QUESTION_SHOW → 必须为 null（界面显示"提交"，答题入口要能点）
 *  - 恢复态与当前卡对不上 → 不给 feedback（宁可显示提交让人重答，不伪造反馈）
 */
class RestoredFeedbackTest {

    private fun card(id: String = "c1") = Card(
        cardId = id,
        kpId = "kp1",
        domain = Domain.D1,
        type = CardType.SINGLE_CHOICE,
        question = "q-$id",
        options = listOf("A", "B"),
        correctOptionIndexes = listOf(0),
        explanation = "因为 A",
        difficulty = 2,
        mastery = 0f
    )

    private fun session(
        phase: StudySession.Phase,
        logs: List<AnswerLog> = emptyList(),
        cards: List<Card> = listOf(card())
    ) = StudySession(
        phase = phase,
        cards = cards,
        currentIndex = 0,
        combo = 0,
        maxCombo = 0,
        correctCount = logs.count { it.correct },
        logs = logs
    )

    @Test
    fun `恢复 RESOLVE 态必须还原反馈 否则提交按钮永远点不动`() {
        val log = AnswerLog(cardId = "c1", correct = true, costMs = 1200, grade = 4)
        val f = feedbackForRestored(session(StudySession.Phase.RESOLVE, listOf(log)))

        assertThat(f).isNotNull()
        assertThat(f!!.cardId).isEqualTo("c1")
        assertThat(f.correct).isTrue()
        assertThat(f.correctIndexes).containsExactly(0)
        assertThat(f.explanation).isEqualTo("因为 A")
    }

    @Test
    fun `未作答的新题不能凭空给出反馈`() {
        val f = feedbackForRestored(session(StudySession.Phase.QUESTION_SHOW))
        assertThat(f).isNull()
    }

    @Test
    fun `RESOLVE 但 lastLog 属于别的卡时不给反馈`() {
        val stale = AnswerLog(cardId = "c-other", correct = false, costMs = 900, grade = 1)
        val f = feedbackForRestored(session(StudySession.Phase.RESOLVE, listOf(stale)))
        assertThat(f).isNull()
    }

    @Test
    fun `RESOLVE 但没有任何作答记录时不给反馈`() {
        val f = feedbackForRestored(session(StudySession.Phase.RESOLVE, emptyList()))
        assertThat(f).isNull()
    }

    // ---- 原始作答随快照还原（重建后界面上不再一片空白） ----

    @Test
    fun `恢复时带回原始作答 选项与参考答案一并还原`() {
        val saved = SavedAnswer(selected = listOf(1), text = "", pairs = mapOf(0 to 3), order = listOf(1, 0))
        val log = AnswerLog(cardId = "c1", correct = false, costMs = 900, grade = 1)
        val f = feedbackForRestored(session(StudySession.Phase.RESOLVE, listOf(log)).copy(lastAnswer = saved))!!

        assertThat(f.answer).isEqualTo(saved)
        assertThat(f.selected).containsExactly(1) // 界面据此把选错的选项标红
        assertThat(f.referenceAnswer).isEmpty()    // 选择题的正确项直接在选项上高亮
    }

    @Test
    fun `文本类题的反馈必须带参考答案`() {
        val fill = card().copy(
            type = CardType.FILL_BLANK, options = listOf("看监控/查监控"), correctOptionIndexes = listOf(0)
        )
        assertThat(referenceAnswerOf(fill)).isEqualTo("看监控/查监控")

        val match = card().copy(
            type = CardType.MATCHING,
            options = listOf("HTTP", "HTTPS", "443", "80"),
            matchPairs = listOf(listOf(0, 3), listOf(1, 2))
        )
        assertThat(referenceAnswerOf(match)).isEqualTo("HTTP → 80；HTTPS → 443")

        val order = card().copy(
            type = CardType.ORDERING, options = listOf("SYN", "ACK", "SYN-ACK"), correctOrder = listOf(0, 2, 1)
        )
        assertThat(referenceAnswerOf(order)).isEqualTo("SYN → SYN-ACK → ACK")
    }

    @Test
    fun `旧快照没有原始作答时按无痕迹处理 不伪造`() {
        val log = AnswerLog(cardId = "c1", correct = true, costMs = 100, grade = 5)
        val f = feedbackForRestored(session(StudySession.Phase.RESOLVE, listOf(log)))!!
        assertThat(f.answer).isNull()
        assertThat(f.selected).isEmpty()
        assertThat(f.correct).isTrue()
    }
}