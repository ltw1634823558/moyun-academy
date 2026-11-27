package com.moyun.academy.core.data.backup

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 备份文件加密（P20 / 设计方案第 29 节：「导出数据库 + DataStore 配置为**加密压缩包**
 * （可用密码派生密钥）」）。
 *
 * 为什么需要它：备份会被导出到 Download / 网盘 / 微信文件传输助手（P5 打通的换机路径），
 * 而明文备份里含掌握度、好感度、复习排期等全部学习档案；一旦文件外泄，等于把整个学习画像
 * 交出去。加密后同一份文件放到任何地方，只有知道口令的人能解开。
 *
 * 容器格式（**不用 JSON 包一层 Base64，直接写二进制**，避免体积膨胀 33%）：
 * ```
 * 偏移  长度  内容
 * 0     8    magic "MOYUNBK1"
 * 8     1    容器格式版本（=1）
 * 9     4    迭代次数（大端 int）—— 逐文件记录，将来调高强度不影响旧文件
 * 13    32   盐（SecureRandom）
 * 45    12   GCM IV（SecureRandom）
 * 57    n    密文 + 16 字节 GCM tag
 * ```
 *
 * 关键取舍：
 * 1. **头部也进 AAD**：迭代次数/盐/IV 全部参与完整性校验。否则攻击者可以把迭代次数改成 1
 *    再爆破口令（口令强度被静默削弱），或篡改 IV 做字节级试探。改了头 → tag 校验必失败。
 * 2. **口令不落库、不进备份**：只在导出/导入的那一次调用里以 CharArray 存在，用完立刻清零
 *    （String 无法主动擦除，故内部 API 接受 CharArray，String 重载仅做转换）。
 * 3. **不做口令强度强制**：单机自用，强制 12 位只会让人把口令写在文件旁边。界面上给提示
 *    （「建议 8 位以上」），但不拦。真正要防的是「文件被随手传到网盘被翻到」，不是定向爆破。
 * 4. **迭代次数 200_000**：桌面 JVM 约 100ms、中端机约 200~400ms，可以接受；
 *    要防定向爆破得靠更长的口令，PBKDF2 只负责把「猜一次的成本」抬到不可批量。
 *
 * 加解密全部是 `javax.crypto` 纯 JVM 实现，不依赖 Android，可直接在 JVM 单测里覆盖。
 */
object BackupCrypto {

    /** 容器魔数：同时用于「这是不是加密备份」的判定位。改动即破坏兼容，不得随意变更。 */
    private val MAGIC = byteArrayOf(0x4D, 0x4F, 0x59, 0x55, 0x4E, 0x42, 0x4B, 0x31) // "MOYUNBK1"

    /** 魔数的可读形式（给文档/测试/错误信息用，避免在别处硬编码字节数组）。 */
    const val MAGIC_TEXT = "MOYUNBK1"

    const val FORMAT_VERSION = 1

    /** 派生迭代次数（新导出的文件用这个值）。 */
    const val ITERATIONS = 200_000

    /** 迭代次数的可接受区间：低于下限几乎等于明文，高于上限则可能是被恶意构造的定时炸弹。 */
    private const val MIN_ITERATIONS = 1_000
    private const val MAX_ITERATIONS = 10_000_000

    const val SALT_BYTES = 32
    const val IV_BYTES = 12
    const val TAG_BITS = 128
    const val TAG_BYTES = TAG_BITS / 8

    private const val KEY_BITS = 256
    private const val ALGORITHM = "AES"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"

    private const val MAGIC_LEN = 8
    private const val VERSION_OFFSET = MAGIC_LEN
    private const val ITERATIONS_OFFSET = VERSION_OFFSET + 1
    private const val SALT_OFFSET = ITERATIONS_OFFSET + 4
    private const val IV_OFFSET = SALT_OFFSET + SALT_BYTES

    /** 头部总长（魔数+版本+迭代次数+盐+IV）。密文从这里开始。 */
    const val HEADER_BYTES = IV_OFFSET + IV_BYTES

    private val random = SecureRandom()

    /**
     * 是否为加密容器。
     *
     * 只看魔数、**不做解密**：恢复流程要先用它决定「要不要向用户要口令」，
     * 此时还没有口令，不能因为解不开就判定「不是备份」。
     */
    fun isEncrypted(bytes: ByteArray): Boolean =
        bytes.size >= MAGIC_LEN && MAGIC.indices.all { bytes[it] == MAGIC[it] }

    /** 加密（String 口令便利重载；内部转 CharArray 并在结束后清零）。 */
    fun encrypt(plain: ByteArray, password: String): ByteArray {
        val chars = password.toCharArray()
        try {
            return encrypt(plain, chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    /** 解密（String 口令便利重载）。 */
    fun decrypt(container: ByteArray, password: String): ByteArray {
        val chars = password.toCharArray()
        try {
            return decrypt(container, chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    /**
     * 加密。[password] 空数组会被拒绝——「空口令加密」等于把文件伪装成加密的，反而危险。
     */
    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        require(password.isNotEmpty()) { "备份口令不能为空" }

        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

        val header = ByteArray(HEADER_BYTES)
        MAGIC.copyInto(header, 0)
        header[VERSION_OFFSET] = FORMAT_VERSION.toByte()
        ByteBuffer.wrap(header, ITERATIONS_OFFSET, 4).putInt(ITERATIONS)
        salt.copyInto(header, SALT_OFFSET)
        iv.copyInto(header, IV_OFFSET)

        val key = deriveKey(password, salt, ITERATIONS)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, ALGORITHM), GCMParameterSpec(TAG_BITS, iv))
            // 头部进 AAD：迭代次数/盐/IV 被改动时，解密阶段会因 tag 不匹配而失败
            cipher.updateAAD(header)
            val body = cipher.doFinal(plain)
            return header + body
        } finally {
            key.fill(0)
        }
    }

    /**
     * 解密。失败信息分三类，且**措辞不同**：
     * - 结构问题（太短 / 魔数不对 / 版本过高 / 迭代次数越界）→ 「不是/不支持该格式」
     * - 口令错误或密文被改 → 「口令错误，或文件已损坏」
     *
     * 为什么不区分「口令错」与「密文被改」：GCM 下这二者在密码学上不可分别判断，
     * 硬要区分只会给出误导性结论。
     */
    fun decrypt(container: ByteArray, password: CharArray): ByteArray {
        require(password.isNotEmpty()) { "请输入备份口令" }
        require(container.size > HEADER_BYTES) { "不是有效的加密备份（文件过短或已被截断）" }
        require(isEncrypted(container)) { "不是加密备份文件（缺少 ${MAGIC_TEXT} 标识）" }

        val version = container[VERSION_OFFSET].toInt() and 0xFF
        require(version == FORMAT_VERSION) {
            "加密备份格式版本 $version 不受支持，请升级 App 后再恢复"
        }

        val iterations = ByteBuffer.wrap(container, ITERATIONS_OFFSET, 4).int
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) {
            "加密备份文件头已损坏（迭代次数 $iterations 超出合理范围）"
        }

        val salt = container.copyOfRange(SALT_OFFSET, SALT_OFFSET + SALT_BYTES)
        val iv = container.copyOfRange(IV_OFFSET, IV_OFFSET + IV_BYTES)
        val header = container.copyOfRange(0, HEADER_BYTES)

        val key = deriveKey(password, salt, iterations)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, ALGORITHM), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(header)
            return try {
                cipher.doFinal(container, HEADER_BYTES, container.size - HEADER_BYTES)
            } catch (e: AEADBadTagException) {
                // tag 校验失败：口令错、密文被改、头部被改，三者之一
                throw IllegalArgumentException("口令错误，或备份文件已损坏（完整性校验未通过）", e)
            }
        } finally {
            key.fill(0)
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

/**
 * 备份文件「容器」层：把「文本 ⇄ 落盘字节」的编解码收在一处，
 * 让 [com.moyun.academy.core.usecase.BackupUseCase] 不必关心口令与格式。
 *
 * 兼容策略：`password` 为空 → 明文 UTF-8；非空 → [BackupCrypto] 容器。
 * **读取方向按文件头判断**，不看后缀名——用户可能把 `.moyun` 改名成 `.json` 再传，
 * 也可能沿用 P5 时期的明文 `.json`，两种都必须能恢复。
 */
object BackupContainer {

    /** 读到了加密容器却没有（或给错）口令。UI 靠它决定「弹口令框」还是「报错」。 */
    class PasswordRequiredException : IllegalArgumentException("该备份已加密，请输入导出时设置的口令")

    fun isEncrypted(bytes: ByteArray): Boolean = BackupCrypto.isEncrypted(bytes)

    /** 编码：password 为空/纯空白 → 明文；否则加密。 */
    fun encode(text: String, password: String?): ByteArray {
        val plain = text.toByteArray(Charsets.UTF_8)
        if (password.isNullOrEmpty()) return plain
        require(password.isNotBlank()) { "备份口令不能全是空格" }
        return BackupCrypto.encrypt(plain, password)
    }

    /**
     * 解码：明文直接读 UTF-8（此时多余的 password 被忽略——用户可能记错了文件类型，
     * 不该因此拒绝一份本来就能恢复的备份）；加密容器则必须给对口令。
     */
    fun decode(bytes: ByteArray, password: String?): String {
        if (!isEncrypted(bytes)) return bytes.toString(Charsets.UTF_8)
        if (password.isNullOrEmpty()) throw PasswordRequiredException()
        return BackupCrypto.decrypt(bytes, password).toString(Charsets.UTF_8)
    }
}
