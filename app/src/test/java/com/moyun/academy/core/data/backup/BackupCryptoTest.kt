package com.moyun.academy.core.data.backup

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.room.entity.CurrencyEntity
import com.moyun.academy.core.data.room.entity.ScholarProgressEntity
import com.moyun.academy.core.usecase.BackupUseCase
import com.moyun.academy.core.usecase.BackupValidator
import kotlinx.serialization.encodeToString
import org.junit.Test
import java.nio.ByteBuffer

/**
 * 备份加密（P20）单测。
 *
 * 这一层必须单测而不能只靠真机点两下，原因有三：
 * 1. **口令错/文件被改**都是「正常操作走不到」的分支，只能构造出来打；
 * 2. **头部完整性**（迭代次数/盐/IV 进 AAD）如果只测「能加能解」，把 AAD 删掉也照样绿——
 *    必须真的改一个字节再断言失败，才守得住「改头即失效」这条性质；
 * 3. 加密最容易出的不是密码学 bug，而是**把明文备份的兼容性弄丢**（P5 的明文 .json 恢复不了），
 *    这里用 [BackupContainer] 把两个方向都覆盖到。
 */
class BackupCryptoTest {

    private val text = """
        {"version":1,"exportedAt":1700000000000,
         "kps":[{"kpId":"D3.1.1.001","mastery":0.75,"level":3}],
         "progress":[{"scholarId":"sch_net"}],
         "note":"墨韵算力录·中文内容也要能往返"}
    """.trimIndent()

    private fun bytes(text: String = this.text) = text.toByteArray(Charsets.UTF_8)

    // ---------------- 往返 ----------------

    @Test
    fun `加密后能用同一口令解回原文`() {
        val container = BackupCrypto.encrypt(bytes(), "moyun-2026")
        assertThat(BackupCrypto.isEncrypted(container)).isTrue()
        val back = BackupCrypto.decrypt(container, "moyun-2026").toString(Charsets.UTF_8)
        assertThat(back).isEqualTo(text)
    }

    @Test
    fun `中文与多行文本按 UTF-8 完整往返`() {
        val tricky = "第一行\n第二行\t制表符 \"引号\" \\反斜杠 😀 emoji"
        val container = BackupCrypto.encrypt(tricky.toByteArray(Charsets.UTF_8), "口令含中文也行")
        val back = BackupCrypto.decrypt(container, "口令含中文也行").toString(Charsets.UTF_8)
        assertThat(back).isEqualTo(tricky)
    }

    @Test
    fun `同一明文两次加密得到不同密文（盐与 IV 随机）`() {
        val a = BackupCrypto.encrypt(bytes(), "same-password")
        val b = BackupCrypto.encrypt(bytes(), "same-password")
        assertThat(a.contentEquals(b)).isFalse()
        // 但两者都能用同一口令解开，说明随机盐被正确写进了各自的文件头
        assertThat(BackupCrypto.decrypt(a, "same-password").contentEquals(bytes())).isTrue()
        assertThat(BackupCrypto.decrypt(b, "same-password").contentEquals(bytes())).isTrue()
    }

    @Test
    fun `密文里搜不到明文片段`() {
        val container = BackupCrypto.encrypt(bytes(), "pw")
        val needle = "D3.1.1.001".toByteArray(Charsets.UTF_8)
        assertThat(indexOf(container, needle)).isEqualTo(-1)
    }

    // ---------------- 口令错误 ----------------

    @Test
    fun `口令错误时明确报错而不是返回垃圾`() {
        val container = BackupCrypto.encrypt(bytes(), "right")
        val r = runCatching { BackupCrypto.decrypt(container, "wrong") }
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()?.message).contains("口令")
    }

    @Test
    fun `空口令既不能加密也不能解密`() {
        assertThat(runCatching { BackupCrypto.encrypt(bytes(), "") }.isFailure).isTrue()
        val container = BackupCrypto.encrypt(bytes(), "pw")
        assertThat(runCatching { BackupCrypto.decrypt(container, "") }.isFailure).isTrue()
    }

    // ---------------- 篡改检测 ----------------

    @Test
    fun `改动密文任意一个字节会失败（GCM tag）`() {
        val container = BackupCrypto.encrypt(bytes(), "pw")
        container[container.size - 20] = (container[container.size - 20].toInt() xor 0x01).toByte()
        assertThat(runCatching { BackupCrypto.decrypt(container, "pw") }.isFailure).isTrue()
    }

    @Test
    fun `改动头部迭代次数会失败（头部进 AAD，防静默削弱口令强度）`() {
        val container = BackupCrypto.encrypt(bytes(), "pw")
        // 把 200000 改成 1000：若头部不进 AAD，攻击者就能用极低成本重算密钥做爆破
        ByteBuffer.wrap(container, 9, 4).putInt(1_000)
        val r = runCatching { BackupCrypto.decrypt(container, "pw") }
        assertThat(r.isFailure).isTrue()
    }

    @Test
    fun `改动盐会失败（密钥随之改变）`() {
        val container = BackupCrypto.encrypt(bytes(), "pw")
        container[20] = (container[20].toInt() xor 0xFF).toByte()
        assertThat(runCatching { BackupCrypto.decrypt(container, "pw") }.isFailure).isTrue()
    }

    @Test
    fun `截断文件给出可读错误而不是崩溃`() {
        val container = BackupCrypto.encrypt(bytes(), "pw")
        val truncated = container.copyOf(container.size - 20)
        val r = runCatching { BackupCrypto.decrypt(truncated, "pw") }
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()).isNotNull()
    }

    @Test
    fun `头部字段异常的容器被拒绝（不是本格式）`() {
        // 迭代次数被改成 0
        val container = BackupCrypto.encrypt(bytes(), "pw")
        ByteBuffer.wrap(container, 9, 4).putInt(0)
        val r = runCatching { BackupCrypto.decrypt(container, "pw") }
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()?.message).contains("迭代次数")
    }

    @Test
    fun `版本号高于当前支持时提示升级`() {
        val container = BackupCrypto.encrypt(bytes(), "pw")
        container[8] = 9
        val r = runCatching { BackupCrypto.decrypt(container, "pw") }
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()?.message).contains("升级")
    }

    // ---------------- 格式识别 ----------------

    @Test
    fun `明文 JSON 不被误判为加密备份`() {
        assertThat(BackupCrypto.isEncrypted(bytes())).isFalse()
        assertThat(BackupCrypto.isEncrypted(ByteArray(0))).isFalse()
        assertThat(BackupCrypto.isEncrypted(byteArrayOf(1, 2, 3))).isFalse()
    }

    @Test
    fun `对明文调用解密会提示不是加密备份`() {
        val r = runCatching { BackupCrypto.decrypt(bytes(), "pw") }
        assertThat(r.isFailure).isTrue()
        assertThat(r.exceptionOrNull()?.message).contains(BackupCrypto.MAGIC_TEXT)
    }

    @Test
    fun `容器头部布局与版本是稳定契约`() {
        // 这些常量一旦改动，历史备份就解不开了：用测试把契约钉死
        assertThat(BackupCrypto.MAGIC_TEXT).isEqualTo("MOYUNBK1")
        assertThat(BackupCrypto.FORMAT_VERSION).isEqualTo(1)
        assertThat(BackupCrypto.HEADER_BYTES).isEqualTo(8 + 1 + 4 + 32 + 12)
        val container = BackupCrypto.encrypt(ByteArray(10), "pw")
        // 头部 + 明文 + GCM tag，不额外膨胀（不做 Base64）
        assertThat(container.size).isEqualTo(BackupCrypto.HEADER_BYTES + 10 + BackupCrypto.TAG_BYTES)
    }

    // ---------------- 容器层（含明文兼容） ----------------

    @Test
    fun `容器层口令为空时写明文、仍可读回`() {
        val plain = BackupContainer.encode(text, null)
        assertThat(BackupContainer.isEncrypted(plain)).isFalse()
        assertThat(BackupContainer.decode(plain, null)).isEqualTo(text)
    }

    @Test
    fun `加密备份不给口令时抛「需要口令」而不是当成损坏`() {
        val container = BackupContainer.encode(text, "pw")
        val r = runCatching { BackupContainer.decode(container, null) }
        assertThat(r.exceptionOrNull()).isInstanceOf(BackupContainer.PasswordRequiredException::class.java)
    }

    @Test
    fun `明文备份即使多输了口令也能正常读（按文件头判断，不看后缀）`() {
        val plain = BackupContainer.encode(text, null)
        assertThat(BackupContainer.decode(plain, "user-typed-something")).isEqualTo(text)
    }

    @Test
    fun `纯空格口令被拒绝（避免把文件伪装成加密）`() {
        val r = runCatching { BackupContainer.encode(text, "   ") }
        assertThat(r.isFailure).isTrue()
    }

    // ---------------- 端到端：加密不破坏校验链 ----------------

    @Test
    fun `加密往返后的备份仍能通过 BackupValidator 校验`() {
        val payload = BackupUseCase.Payload(
            exportedAt = 1_700_000_000_000L,
            kps = listOf(
                BackupUseCase.KpProgress("D3.1.1.001", 0.75f, 3),
                BackupUseCase.KpProgress("D2.1.1.001", 0.2f, 1)
            ),
            progress = listOf(ScholarProgressEntity(scholarId = "sch_net", owned = true)),
            currency = CurrencyEntity(userId = "me", token = 888, leaf = 12),
            pity = emptyList(),
            battles = emptyList(),
            srs = listOf(
                BackupUseCase.SrsSnapshot("D3.1.1.001-C1", 2.5f, 3, 2, 1_700_000_000_000L, 0)
            )
        )
        val json = BackupUseCase.json.encodeToString(payload)

        val container = BackupContainer.encode(json, "moyun-2026")
        val restored = BackupContainer.decode(container, "moyun-2026")

        val summary = BackupValidator.validate(restored).getOrElse {
            error("加密往返后校验失败：${it.message}")
        }
        assertThat(summary.kpCount).isEqualTo(2)
        assertThat(summary.srsCount).isEqualTo(1)
        // 加密只发生在字节层，内存里的文本必须一字不差
        assertThat(restored).isEqualTo(json)
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
