package com.moyun.academy.core.domain

import com.moyun.academy.core.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SessionNavigatorTest {
    private val card = Card(cardId = "a", kpId = "k", domain = Domain.D1,
        type = CardType.SINGLE_CHOICE, question = "Q", options = listOf("A", "B"),
        correctOptionIndexes = listOf(0), explanation = "", difficulty = 1, mastery = 0f)
    private val judge = object : CodeJudge {
        override suspend fun judge(code: String, entry: String, tests: List<CodeTestCase>, timeoutMs: Long) =
            CodeJudgeResult.unavailable("无法运行")
    }
    private val correct = SavedAnswer(selected = listOf(0))
    private val s = SessionEngine().start(listOf(card, card.copy(cardId = "b")), false, 1L)

    @Test fun backAndEditOnlyCountsLastAnswer() = runBlocking {
        val first = SessionNavigator.edit(s, SavedAnswer(selected = listOf(1)), 40, 100)
        val second = SessionNavigator.edit(SessionNavigator.move(first, 1), correct, 60, 200)
        val back = SessionNavigator.move(second, -1)
        assertEquals(listOf(1), back.drafts["a"]?.answer?.selected)
        val edited = SessionNavigator.edit(back, correct, 60, 300)
        val last = SessionNavigator.move(edited, 1)
        assertTrue(last.logs.isEmpty())
        val result = SessionNavigator.finish(last, judge)
        assertEquals(2, result.correctCount)
        assertEquals(2, result.maxCombo)
        assertEquals(listOf(300L, 200L), result.logs.map { it.answeredAt })
        assertEquals(100L, result.logs.first().costMs)
        assertEquals(s.sessionId, result.sessionId)
    }

    @Test fun acrossMidnightEditsUseActualLocalDays() = runBlocking {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val midnight = java.time.LocalDate.of(2026, 12, 15).atStartOfDay(zone).toInstant().toEpochMilli()
        val first = SessionNavigator.edit(s, correct, 50, midnight - 1)
        val last = SessionNavigator.edit(SessionNavigator.move(first, 1), correct, 60, midnight + 1)
        val result = SessionNavigator.finish(last, judge)
        val map = StudyHeatmap.compute(result.logs.map { it.answeredAt }, midnight + 2, zone = zone)
        assertEquals(1, map.todayCount)
        assertEquals(2, map.streak)
    }

    @Test fun incompleteSessionsCannotSubmit() = runBlocking {
        assertEquals(s, SessionNavigator.move(s, -1))
        assertTrue(runCatching { SessionNavigator.finish(s, judge) }.isFailure)
        val last = SessionNavigator.edit(SessionNavigator.move(s, 1), correct, 10, 30)
        assertEquals(0, SessionNavigator.unanswered(last))
        assertTrue(runCatching { SessionNavigator.finish(last, judge) }.isFailure)
    }

    @Test fun unavailableCodeIsExcludedFromScore() = runBlocking {
        val withCode = s.copy(cards = listOf(card, card.copy(cardId = "b", type = CardType.CODE_IMPL,
            codeTests = listOf(CodeTestCase("test", "[]", "null")))))
        val first = SessionNavigator.edit(withCode, correct, 50, 2)
        val last = SessionNavigator.edit(SessionNavigator.move(first, 1), SavedAnswer(text = "x"), 60, 3)
        val result = SessionNavigator.finish(last, judge).toResult()
        assertEquals(1, result.total)
        assertEquals(1f, result.accuracy, 0f)
        assertTrue("b" in result.skipped)
    }

    @Test fun codeOutputPreservesTokenBoundariesAndCase() {
        fun valid(expected: String, actual: String) = AnswerEvaluator.evaluate(
            card.copy(type = CardType.CODE_OUTPUT, options = listOf(expected)), text = actual).correct
        assertFalse(valid("3 1", "31"))
        assertFalse(valid("False False", "falsefalse"))
        assertFalse(valid("True", "true"))
        assertTrue(valid("[2,4,6]", "[2, 4, 6]"))
    }

    @Test fun pinnedCardContributesToMasteryExactlyOnce() {
        val summary = DeckRules.summarize(emptyList(), s.cards, emptyMap(), mapOf("k" to .7f),
            now = 0L, cardIds = listOf("a", "b"))
        assertEquals(.7f, summary.avgMastery, 0f)
    }
}
