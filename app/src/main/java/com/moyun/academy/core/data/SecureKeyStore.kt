package com.moyun.academy.core.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API Key 的加密存储（设计 13.5.3 / TC-P2-13）。
 *
 * 用 Android Keystore 生成不可导出的 AES 密钥加密 Key，密文存 SharedPreferences；
 * Key **不写数据库、不进备份**，恢复备份后需要用户重新填写。
 */
@Singleton
class SecureKeyStore @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences("moyun_secure", Context.MODE_PRIVATE)

    fun save(key: String) {
        if (key.isBlank()) {
            prefs.edit().remove(KEY_CIPHER).apply()
            return
        }
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(key.toByteArray(Charsets.UTF_8))
            val packed = ByteArray(iv.size + encrypted.size).also {
                System.arraycopy(iv, 0, it, 0, iv.size)
                System.arraycopy(encrypted, 0, it, iv.size, encrypted.size)
            }
            prefs.edit().putString(KEY_CIPHER, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
        }.onFailure {
            // Keystore 异常（极少数老机型）时退化为不保存，避免崩溃；下次需重新填写
            prefs.edit().remove(KEY_CIPHER).apply()
        }
    }

    fun load(): String {
        val packed = prefs.getString(KEY_CIPHER, null) ?: return ""
        return runCatching {
            val bytes = Base64.decode(packed, Base64.NO_WRAP)
            if (bytes.size <= IV_SIZE) return@runCatching ""
            val iv = bytes.copyOfRange(0, IV_SIZE)
            val body = bytes.copyOfRange(IV_SIZE, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun clear() = prefs.edit().remove(KEY_CIPHER).apply()

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "moyun_ai_api_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_CIPHER = "ai_key_cipher"
        const val IV_SIZE = 12
    }
}
