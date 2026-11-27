package com.moyun.academy.core.usecase

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 备份文件校验（P3）：坏文件必须在写库前被拦住。 */
class BackupValidatorTest {

    private fun payload(
        version: Int = 1,
        exportedAt: Long = 1_800_000_000_000L,
        kps: String = """{"kpId":"D3.1.1.001","mastery":0.5,"level":2}"""
    ) = """
        {
          "version": $version,
          "exportedAt": $exportedAt,
          "kps": [$kps],
          "progress": [{"scholarId":"sch_net"}]
        }
    """.trimIndent()

    @Test
    fun `正常备份通过并给出摘要`() {
        val s = BackupValidator.validate(payload()).getOrThrow()
        assertThat(s.version).isEqualTo(1)
        assertThat(s.kpCount).isEqualTo(1)
        assertThat(s.scholarCount).isEqualTo(1)
    }

    @Test
    fun `空内容被拒绝`() {
        assertThat(BackupValidator.validate("   ").isFailure).isTrue()
    }

    @Test
    fun `非 JSON 被拒绝`() {
        val r = BackupValidator.validate("<html>404</html>")
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()?.message).contains("JSON")
    }

    @Test
    fun `缺少版本号被拒绝`() {
        val text = payload().replace("\"version\": 1,", "")
        assertThat(BackupValidator.validate(text).isFailure).isTrue()
    }

    @Test
    fun `版本过高被拒绝并提示升级`() {
        val r = BackupValidator.validate(payload(version = 9))
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()?.message).contains("升级")
    }

    @Test
    fun `没有知识点进度视为损坏`() {
        val text = payload().replace("\"kps\": [{\"kpId\":\"D3.1.1.001\",\"mastery\":0.5,\"level\":2}]", "\"kps\": []")
        val r = BackupValidator.validate(text)
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()?.message).contains("损坏")
    }

    @Test
    fun `掌握度越界被拒绝`() {
        val text = payload(kps = """{"kpId":"K1","mastery":1.7,"level":1}""")
        val r = BackupValidator.validate(text)
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()?.message).contains("掌握度")
    }

    @Test
    fun `空 kpId 被拒绝`() {
        val text = payload(kps = """{"kpId":"","mastery":0.2,"level":1}""")
        assertThat(BackupValidator.validate(text).isFailure).isTrue()
    }

    @Test
    fun `本地缺失知识点给出警告但不阻断`() {
        val summary = BackupValidator.validate(payload()).getOrThrow()
        val warnings = BackupValidator.compatibilityWarnings(
            summary, localKpIds = setOf("K2"), backupKpIds = setOf("K1")
        )
        assertThat(warnings).isNotEmpty()
        assertThat(warnings.first()).contains("跳过")
    }

    @Test
    fun `本地齐全且时间正常则无警告`() {
        val summary = BackupValidator.validate(payload(exportedAt = 1_000L)).getOrThrow()
        val warnings = BackupValidator.compatibilityWarnings(
            summary, localKpIds = setOf("D3.1.1.001"), backupKpIds = setOf("D3.1.1.001")
        )
        assertThat(warnings).isEmpty()
    }
}
