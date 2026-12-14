package com.moyun.academy

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moyun.academy.core.data.PracticeConfigStore
import com.moyun.academy.core.data.SessionStore
import com.moyun.academy.core.data.importer.ContentImporter
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.ManualWrongEntity
import com.moyun.academy.core.domain.QuestionEngine
import com.moyun.academy.core.domain.SessionEngine
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.model.AnswerLog
import com.moyun.academy.core.model.StudySession
import com.moyun.academy.core.usecase.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LearningDatabaseTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    @get:Rule val migrations = MigrationTestHelper(inst, MoyunDatabase::class.java)
    private val db = Room.inMemoryDatabaseBuilder(context, MoyunDatabase::class.java).build()
    private val l = db.learningDao()
    private val g = db.gameDao()
    private val decks = DeckUseCase(db.deckDao(), l, PracticeConfigStore())
    private val backup = BackupUseCase(context, l, g, decks, db)
    private val reset = ResetProgressUseCase(l, g, decks, db)
    private val settle = SettleSessionUseCase(g, l, SrsScheduler(), db)
    private val store = SessionStore(context, db)
    private val content = context.assets.open("content/d3-basic-v1.json").bufferedReader().use { it.readText() }
    private val start = StartSessionUseCase(l, g, QuestionEngine(), SessionEngine())

    @After fun close() = db.close()

    private suspend fun session(): StudySession {
        require(ContentImporter(l).import(content) is ContentImporter.ImportResult.Success)
        val state = start(StartSessionUseCase.Params(limit = 1)).getOrThrow()
        return state.copy(phase = StudySession.Phase.FINISHED, correctCount = 1,
            logs = listOf(AnswerLog(state.cards.first().cardId, true, 3000, 4, 12345L)))
    }

    @Test fun migrateEveryHistoricalSchema() {
        for (version in 1..10) {
            val name = "migration-$version"
            migrations.createDatabase(name, version).apply {
                execSQL("INSERT INTO battle_answers (battleId,cardId,correct,costMs,grade,answeredAt) VALUES ('old','card',1,100,5,1234)")
                close()
            }
            migrations.runMigrationsAndValidate(name, 11, true, *MoyunDatabase.ALL_MIGRATIONS).apply {
                query("SELECT answeredAt FROM battle_answers WHERE battleId='old'").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(1234L, it.getLong(0))
                }
                close()
            }
        }
    }

    @Test fun settlementIsIdempotentAndPreservesTime() = runBlocking {
        val state = session()
        store.save(state, "daily")
        val restored = requireNotNull(store.load()).state
        assertEquals(state.sessionId, restored.sessionId)
        val original = settle(SettleSessionUseCase.Params(restored, 100000L))
        val kp = l.kp(state.cards.first().kpId)
        val srs = l.srs(state.cards.first().cardId)
        repeat(9) { assertEquals(original, settle(SettleSessionUseCase.Params(restored))) }
        assertEquals(kp, l.kp(state.cards.first().kpId))
        assertEquals(srs, l.srs(state.cards.first().cardId))
        assertEquals(12345L, g.allAnswersOnce().single().answeredAt)
        assertNull(store.load())
    }

    @Test fun practiceUpdatesMasteryWithoutRescheduling() = runBlocking {
        val s = session().copy(practice = true)
        val card = s.cards.first()
        val old = l.srs(card.cardId)
        settle(SettleSessionUseCase.Params(s))
        assertEquals(old, l.srs(card.cardId))
        assertTrue(l.kp(card.kpId)!!.mastery > 0)
        assertEquals(1, g.allAnswersOnce().size)
    }

    @Test fun resetClearsAllProgressAndRejectsStaleDraft() = runBlocking {
        val s = session()
        val c = s.cards.first()
        settle(SettleSessionUseCase.Params(s))
        l.addManualWrong(ManualWrongEntity(c.cardId, 7))
        decks.create("我的卡组", listOf(c.kpId)).getOrThrow()
        store.save(s.copy(sessionId = "next"), "daily")
        reset()
        assertNull(store.load())
        assertTrue(runCatching { store.save(s, "daily") }.isFailure)
        assertTrue(runCatching { settle(SettleSessionUseCase.Params(s)) }.isFailure)
        assertTrue(l.manualWrongIds().isEmpty())
        assertTrue(decks.snapshot().isEmpty())
        assertTrue(g.allAnswersOnce().isEmpty())
        assertEquals(0f, l.kp(c.kpId)!!.mastery, 0f)
        assertEquals(0, l.srs(c.cardId)!!.repetitions)
    }

    @Test fun lateFailureRollsBackEntireRestoreAndReset() = runBlocking {
        val s = session()
        val c = s.cards.first()
        settle(SettleSessionUseCase.Params(s))
        l.addManualWrong(ManualWrongEntity(c.cardId, 777L))
        decks.create("甲", listOf(c.kpId)).getOrThrow()
        val payload = backup.buildPayload(1)
        val raw = BackupUseCase.json.encodeToString(payload)
        reset()
        val before = backup.buildPayload(1)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail_restore BEFORE INSERT ON manual_wrong BEGIN SELECT RAISE(ABORT,'rollback'); END")
        assertTrue(runCatching { backup.importText(raw) }.isFailure)
        assertEquals(before, backup.buildPayload(1))
        sql.execSQL("DROP TRIGGER fail_restore")
        repeat(2) { backup.importText(raw) }
        assertEquals(payload, backup.buildPayload(1))
        sql.execSQL("CREATE TRIGGER fail_reset BEFORE DELETE ON decks BEGIN SELECT RAISE(ABORT,'rollback'); END")
        assertTrue(runCatching { reset() }.isFailure)
        assertEquals(payload, backup.buildPayload(1))
    }

    @Test fun contentUpdatePreservesLearning() = runBlocking {
        val s = session()
        settle(SettleSessionUseCase.Params(s))
        val previous = backup.buildPayload(1)
        val revised = content.replace("\"content_version\": 1", "\"content_version\": 2")
            .replace("冯·诺依曼体系结构", "修订版体系结构")
        val importer = ContentImporter(l)
        assertFalse(importer.alreadyImported(revised))
        assertTrue(importer.import(revised) is ContentImporter.ImportResult.Success)
        assertTrue(importer.alreadyImported(revised))
        assertEquals("修订版体系结构", l.kp("D3.1.1.001")!!.title)
        val updated = backup.buildPayload(1)
        assertEquals(previous.kps, updated.kps)
        assertEquals(previous.srs.sortedBy { it.cardId }, updated.srs.sortedBy { it.cardId })
        assertEquals(previous.answers, updated.answers)
    }

    @Test fun reorderingLegacyIdsMovesEveryReference() = runBlocking {
        val state = session()
        val old = state.cards.first()
        val other = l.allCards().first { it.cardId != old.cardId }
        settle(SettleSessionUseCase.Params(state))
        val expected = l.srs(old.cardId)!!
        l.addManualWrong(ManualWrongEntity(old.cardId, 42))
        val deck = decks.create("迁移", emptyList(), listOf(old.cardId)).getOrThrow()
        val pkg = l.allContentPackages().single()
        l.insertContentPackage(pkg.copy(contentVersion = 0))
        val revised = content.replace("\"${old.cardId}\"", "\"temp-id\"")
            .replace("\"${other.cardId}\"", "\"${old.cardId}\"")
            .replace("\"temp-id\"", "\"${other.cardId}\"")
        assertTrue(ContentImporter(l).import(revised) is ContentImporter.ImportResult.Success)
        assertEquals(expected.copy(cardId = other.cardId), l.srs(other.cardId))
        assertEquals(other.cardId, l.manualWrongIds().single())
        assertEquals(other.cardId, g.allAnswersOnce().single().cardId)
        assertEquals(other.cardId, db.deckDao().cardIdsOf(deck).single())
    }

    @Test fun hundredThousandAnswersUseSingleHistoryProjection() = runBlocking {
        val s = session()
        val cardId = s.cards.first().cardId
        repeat(100) { page ->
            g.saveAnswers(List(1000) { i ->
                com.moyun.academy.core.data.room.entity.BattleAnswerEntity(
                    battleId = "session-$page", cardId = cardId, correct = i % 2 == 0,
                    costMs = 1000, grade = 3, answeredAt = 1700000000000L + page * 1000 + i)
            })
        }
        val ms = kotlin.system.measureTimeMillis {
            val history = g.history()
            assertEquals(100000, history.size)
            assertEquals(50000, history.count { it.correct })
            GetDiagnosisUseCase(g, l)(history)
            GetHabitUseCase(g)(history = history)
            GetLearningCurveUseCase(g)(history = history)
        }
        android.util.Log.i("MoyunBenchmark", "100000 answers, read + diagnosis + habit + curve = $ms ms")
        Unit
    }

    @Test fun largeWrongBookIncludesLastCard() = runBlocking {
        val state = session()
        for (count in listOf(999, 1000, 1500)) {
            val ids = List(count - 1) { "missing-$it" } + state.cards.first().cardId
            val result = start(StartSessionUseCase.Params(strategy = StartSessionUseCase.PickStrategy.DECK,
                deckCardIds = ids, limit = 20)).getOrThrow()
            assertEquals(state.cards.first().cardId, result.cards.single().cardId)
        }
    }
}
