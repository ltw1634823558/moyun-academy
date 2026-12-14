package com.moyun.academy.core.usecase

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.moyun.academy.BuildConfig
import com.moyun.academy.core.data.BootstrapState
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.DATABASE_VERSION
import com.moyun.academy.core.data.room.dao.LearningDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** 摘要不包含文件位置、设备标识、题目、答案或卡组名称。 */
@Serializable
data class DiagnosticSummary(
    val appVersion: String, val databaseVersion: Int, val license: String,
    val signingCertSha256: String, val packages: Int, val expected: Int,
    val failedPackages: List<String>, val points: Int, val cards: Int, val schedules: Int,
    val answers: Int, val pendingDraft: Boolean, val lastBackupAt: Long?
)

class LocalDiagnostics @Inject constructor(
    @ApplicationContext private val context: Context,
    private val learning: LearningDao, private val game: GameDao, private val bootstrap: BootstrapState
) {
    private val prefs = context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE)
    fun exported(now: Long) = prefs.edit { putLong("exportTime", now) }

    suspend fun read() = withContext(Dispatchers.IO) {
        DiagnosticSummary(
            BuildConfig.VERSION_NAME, DATABASE_VERSION, BuildConfig.PROJECT_LICENSE,
            BuildConfig.RELEASE_CERT_SHA256, learning.allContentPackages().size,
            BootstrapUseCase.SHIPPED_PACKAGES.size, bootstrap.failures.value.map { it.substringBefore(" · ") },
            game.pointCount(), learning.cardCount(), game.scheduleCount(), game.answerCount(),
            game.hasPendingDraft(), prefs.getLong("exportTime", 0L).takeIf { it > 0L }
        )
    }

    suspend fun write(uri: Uri) = withContext(Dispatchers.IO) {
        val text = Json.encodeToString(read())
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("无法写入诊断摘要")
        stream.bufferedWriter().use { it.write(text) }
    }
}
