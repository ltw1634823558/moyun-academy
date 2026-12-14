package com.moyun.academy.core.usecase

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LocalDiagnosticsTest {
    @Test fun diagnosticSchemaDoesNotExposeUserContent() {
        val data = DiagnosticSummary(
            "0.3.0", 11, "Apache-2.0", "476b364714617b44cd01b78a663e7e0f3b130d34d9e96d702082c2dad1f9db97", 102, 102, listOf("d3-package.json"), 1246, 3738, 800,
            25000, true, 1700000000000L
        )
        val json = Json.encodeToString(data)
        assertEquals(data, Json.decodeFromString<DiagnosticSummary>(json))
        val fields = Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
        assertEquals(setOf("appVersion", "databaseVersion", "license", "signingCertSha256",
            "packages", "expected", "failedPackages", "points", "cards", "schedules", "answers",
            "pendingDraft", "lastBackupAt"), fields.keys)
    }
}
