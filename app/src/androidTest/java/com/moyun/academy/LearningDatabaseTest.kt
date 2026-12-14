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
import kotlinx.serialization.json.encodeToStream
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

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @Test fun oversizedLegacyJsonCanBePreviewedWithoutBufferLimit() = runBlocking {
        session()
        val card = l.allCards().first()
        val payload = backup.buildPayload(1).copy(version = 3, answers = List(55_000) { i ->
            BackupUseCase.AnswerSnapshot("legacy-${i}-" + "x".repeat(900), card.cardId,
                i % 2 == 0, 1000, 3, 1700000000000L + i)
        })
        val file = java.io.File.createTempFile("legacy-large", ".json", context.cacheDir)
        try {
            file.outputStream().use { BackupUseCase.json.encodeToStream(payload, it) }
            assertTrue(file.length() > BackupUseCase.MAX_BACKUP_BYTES)
            assertEquals(55_000, backup.previewFile(file).answerCount)
        } finally {
            file.delete()
        }
    }

    @Test fun diagnosticsContainOnlyUsefulLocalCounts() = runBlocking {
        val bootstrap = com.moyun.academy.core.data.BootstrapState().apply {
            markReady(listOf("sample.json · storage issue"))
        }
        val diagnostics = LocalDiagnostics(context, l, g, bootstrap)
        diagnostics.exported(1234L)
        val summary = diagnostics.read()
        assertEquals(11, summary.databaseVersion)
        assertEquals(1, summary.failedPackages.size)
        assertEquals(1234L, summary.lastBackupAt ?: -1L)
        val destination = java.io.File.createTempFile("summary", ".json", context.cacheDir)
        val encoded = try {
            diagnostics.write(android.net.Uri.fromFile(destination))
            destination.readText()
        } finally {
            destination.delete()
        }
        assertEquals(summary, kotlinx.serialization.json.Json.decodeFromString<DiagnosticSummary>(encoded))
        listOf("deviceId", "androidId", "question", "answerText", "path", "token").forEach {
            assertFalse(encoded.contains(it))
        }
    }

    @Test fun compactDraftSurvivesRoundTripWithoutQuestionText() = runBlocking {
        session()
        val initial = start(StartSessionUseCase.Params(limit = 5)).getOrThrow()
        val draft = initial.copy(drafts = mapOf(initial.cards.first().cardId to
            com.moyun.academy.core.model.AnswerDraft(com.moyun.academy.core.model.SavedAnswer(selected = listOf(0)), 45, 1)))
        val raw = BackupUseCase.json.encodeToString(SessionStore.Restored(draft, "daily"))
        g.putDraft(com.moyun.academy.core.data.room.entity.SessionDraftEntity(snapshot = raw))
        assertEquals(draft, store.load()!!.state)
        store.save(draft, "daily")
        val encoded = g.draft()!!.snapshot!!
        assertFalse(encoded.contains("question"))
        assertTrue(encoded.length < raw.length)
        assertEquals(draft, store.load()!!.state)
        val card = l.card(initial.cards.first().cardId)!!
        l.upsertCards(listOf(card.copy(question = "题库更新")))
        assertNull(store.load())
    }

    @Test fun legacyV2UsesCatalogAndRejectsUnknownOwnership() = runBlocking {
        session()
        val ownersText = context.assets.open("config/legacy_catalog.json").bufferedReader().use { it.readText() }
        val owners = BackupUseCase.json.parseToJsonElement(ownersText) as kotlinx.serialization.json.JsonObject
        val all = (owners.getValue("owners") as kotlinx.serialization.json.JsonObject).keys
        val schedules = all.map { BackupUseCase.SrsSnapshot(it, 2.5f, 1, 1, 100L, 0) }
        val data = backup.buildPayload(1).copy(version = 2, cardOwners = emptyMap(), srs = schedules)
        val first = l.allCards().first().cardId
        val outcome = backup.importText(BackupUseCase.json.encodeToString(data))
        assertEquals(l.cardCount(), outcome.restoredSrs)
        assertEquals(1, l.srs(first)!!.repetitions)
        val unknown = data.copy(srs = schedules.filter { it.cardId == first }.map { it.copy(repetitions = 99) })
        val result = backup.importText(BackupUseCase.json.encodeToString(unknown))
        assertEquals(0, result.restoredSrs)
        assertEquals(1, l.srs(first)!!.repetitions)
    }

    @Test fun oldJsonAndArchiveCanBeReadAfterUpgrade() = runBlocking {
        val state = session()
        val id = state.cards.first().cardId
        val original = l.card(id)!!
        val archived = original.copy(cardId = "retired/0/$id", status = 3)
        g.addArchive(listOf(archived))
        l.upsertSrs(l.srs(id)!!.copy(cardId = archived.cardId, repetitions = 3))
        val legacy = backup.buildPayload(1)
        val raw = BackupUseCase.json.encodeToString(legacy)
        val file = java.io.File.createTempFile("round", ".moyun", context.cacheDir)
        try {
            file.writeText(raw)
            assertEquals(legacy.srs.size, backup.previewFile(file).srsCount)
            backup.exportFile(file)
            db.openHelper.writableDatabase.execSQL("DELETE FROM cards WHERE status = 3")
            reset()
            backup.import(file).getOrThrow()
            assertEquals(archived, l.card(archived.cardId))
            assertEquals(3, l.srs(archived.cardId)!!.repetitions)
            assertEquals(legacy.srs.size, backup.importText(raw).restoredSrs)
        } finally {
            file.delete()
        }
    }

    @Test fun compressedBackupRoundTripAndTamperRollback() = runBlocking {
        val s = session()
        val c = s.cards.first()
        settle(SettleSessionUseCase.Params(s))
        l.addManualWrong(ManualWrongEntity(c.cardId, 123456))
        decks.create("手选", listOf(c.kpId), listOf(c.cardId)).getOrThrow()
        val large = "x".repeat(240)
        repeat(100) { batch ->
            g.saveAnswers(List(1000) { i ->
                com.moyun.academy.core.data.room.entity.BattleAnswerEntity(
                    battleId = "$large-$batch-${i / 10}", cardId = c.cardId,
                    correct = i % 2 == 0, costMs = i.toLong(), grade = 3,
                    answeredAt = 1700000000000L + batch * 1000 + i)
            })
        }
        suspend fun digest(): String {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            var after = 0L
            while (true) {
                val page = g.page(after, 500)
                if (page.isEmpty()) break
                for (a in page) md.update(a.copy(id = 0).toString().encodeToByteArray())
                after = page.last().id
            }
            return md.digest().contentToString()
        }
        val hash = digest()
        val file = java.io.File.createTempFile("round", ".moyun", context.cacheDir)
        try {
            backup.exportFile(file)
            val preview = backup.previewFile(file)
            assertEquals(100001, preview.answerCount)
            val size = java.util.zip.GZIPInputStream(file.inputStream()).use {
                it.copyTo(object : java.io.OutputStream() {
                    override fun write(b: Int) {}
                    override fun write(b: ByteArray, off: Int, len: Int) {}
                })
            }
            assertTrue(size > 32L * 1024 * 1024)
            val kp = l.allKps()
            val schedule = l.allSrs()
            val members = decks.snapshot()
            reset()
            assertEquals(0, g.answerCount())
            val ms = kotlin.system.measureTimeMillis {
                assertEquals(100001, file.inputStream().use { backup.restore(it, preview.fingerprint, null) }.restoredAnswers)
            }
            assertEquals(hash, digest())
            assertEquals(kp, l.allKps())
            assertEquals(schedule.sortedBy { it.cardId }, l.allSrs().sortedBy { it.cardId })
            assertEquals(members, decks.snapshot())
            assertEquals(123456L, l.manualWrongRows().single().addedAt)
            assertEquals(0, backup.import(file).getOrThrow().restoredAnswers)
            assertEquals(100001, g.answerCount())
            android.util.Log.i("MoyunBenchmark", "archive raw=$size compressed=${file.length()} restore=${ms}ms")
            reset()
            java.io.RandomAccessFile(file, "rw").use { it.setLength(it.length() - 12) }
            assertTrue(backup.import(file).isFailure)
            assertEquals(0, g.answerCount())
            assertTrue(decks.snapshot().isEmpty())
            assertEquals(0f, l.kp(c.kpId)!!.mastery, 0f)
        } finally {
            file.delete()
        }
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
