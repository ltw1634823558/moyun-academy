package com.moyun.academy.core.data

import com.moyun.academy.core.ai.AiConfig
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.entity.AiModelConfigEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AI 配置读写（P2-7）。
 * 非敏感项存 Room 的 ai_model_config，apiKey 单独走 [SecureKeyStore]（不落库、不进备份）。
 */
/** 配置读写抽象：便于 JVM 单测用内存实现替换 Room + Keystore。 */
interface AiConfigStore {
    suspend fun load(): AiConfig
    suspend fun save(config: AiConfig)
    suspend fun setEnabled(enabled: Boolean)
}

@Singleton
class AiConfigRepository @Inject constructor(
    private val gameDao: GameDao,
    private val keys: SecureKeyStore
) : AiConfigStore {
    override suspend fun load(): AiConfig {
        val e = gameDao.aiConfig() ?: AiModelConfigEntity()
        return AiConfig(
            enabled = e.aiEnabled,
            baseUrl = e.baseUrl,
            model = e.model,
            apiKey = keys.load(),
            timeoutMs = e.timeoutMs,
            temperature = e.temperature
        )
    }

    override suspend fun save(config: AiConfig) {
        gameDao.upsertAiConfig(
            AiModelConfigEntity(
                id = 1,
                aiEnabled = config.enabled,
                baseUrl = config.baseUrl.trim(),
                model = config.model.trim(),
                timeoutMs = config.timeoutMs.coerceIn(3_000, 120_000),
                temperature = config.temperature.coerceIn(0.0, 2.0)
            )
        )
        keys.save(config.apiKey.trim())
    }

    /** 只切开关（主界面/设置页快速开关），不动地址与 Key。 */
    override suspend fun setEnabled(enabled: Boolean) {
        val e = gameDao.aiConfig() ?: AiModelConfigEntity()
        gameDao.upsertAiConfig(e.copy(aiEnabled = enabled))
    }
}
