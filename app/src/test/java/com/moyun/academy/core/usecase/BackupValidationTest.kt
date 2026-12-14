package com.moyun.academy.core.usecase

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class BackupValidationTest {
    private val owners = mapOf("a" to "kp", "b" to "other")
    private val base = BackupUseCase.Payload(
        exportedAt = 123L,
        cardOwners = owners,
        kps = listOf(BackupUseCase.KpProgress("kp", .5f, 2)),
        srs = listOf(BackupUseCase.SrsSnapshot("a", 2.5f, 6, 2, 500L, 0))
    )

    @Test fun largeHistoryRoundTrips() {
        for (count in listOf(10_000, 50_000, 100_000)) {
            val payload = base.copy(answers = List(count) {
                BackupUseCase.AnswerSnapshot("sess-1234567890123-abcdef01", "D3-practice-v1-C10",
                    true, 3000, 4, 1797232100000L + it)
            })
            val bytes = BackupUseCase.encode(payload, null)
            val input = BackupUseCase.boundedRead(ByteArrayInputStream(bytes))
            assertEquals(payload, BackupUseCase.json.decodeFromString<BackupUseCase.Payload>(input.decodeToString()))
        }
    }

    @Test fun unknownLegacyCatalogNeverGuessesCardOwners() {
        val data = base.copy(version = 2)
        val plan = BackupValidation.plan(data, owners, owners.values.toSet(), knownLegacy = false)
        assertTrue(plan.warnings.isNotEmpty())
        assertTrue(plan.payload.srs.isEmpty())
        assertEquals(data.kps, plan.payload.kps)
    }

    @Test fun boundedReadStopsImmediatelyAfterLimit() {
        val input = ByteArrayInputStream(ByteArray(100))
        assertTrue(runCatching { BackupUseCase.boundedRead(input, 10) }.isFailure)
        assertEquals(89, input.available())
        assertEquals(89, BackupUseCase.boundedRead(input, 89).size)
    }

    @Test fun refusesUnknownVersionOrInvalidProgress() {
        for (invalid in listOf(base.copy(version = 5), base.copy(kps = listOf(base.kps.first().copy(level = -1))),
            base.copy(srs = listOf(base.srs.first().copy(ease = Float.NaN))))) {
            assertTrue(runCatching { BackupValidation.plan(invalid, owners, owners.values.toSet()) }.isFailure)
        }
    }

    @Test fun identityMetadataUsesCardOwnerRatherThanContentRevision() {
        val data = base.copy(contentVersions = mapOf("pack" to 2), cardOwners = owners)
        assertEquals(base.srs, BackupValidation.plan(data, owners, owners.values.toSet()).payload.srs)
        val unknown = data.copy(cardOwners = emptyMap())
        assertTrue(runCatching { BackupValidation.plan(unknown, owners, owners.values.toSet()) }.isFailure)
    }

    @Test fun legacyAndOwnerMismatchCannotAssignProgressToOtherQuestions() {
        val local = owners.values.toSet()
        val mapped = BackupValidation.plan(base.copy(version = 1), owners, local, mapOf("a" to "b"))
        assertEquals("b", mapped.payload.srs.single().cardId)
        val unknown = BackupValidation.plan(base.copy(version = 1), owners, local, mapOf("a" to ""))
        assertTrue(unknown.payload.srs.isEmpty())
        assertTrue(unknown.warnings.isNotEmpty())
        val other = BackupValidation.plan(base, mapOf("a" to "other"), local)
        assertTrue(other.payload.srs.isEmpty())
        assertEquals(base.srs, BackupValidation.plan(base.copy(version = 2), owners, local).payload.srs)
    }
}
