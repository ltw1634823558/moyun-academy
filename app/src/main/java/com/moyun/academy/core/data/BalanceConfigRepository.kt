package com.moyun.academy.core.data

import android.content.Context
import com.moyun.academy.core.domain.BalanceConfig
import com.moyun.academy.core.domain.BalanceConfigJson
import java.io.File

/**
 * 数值配置读取与覆盖（P2-6）。
 *
 * 优先级：外部覆盖文件 > assets 内置配置 > 代码默认值。
 * - assets/config/balance.json：随版本内置的「设计值基线」，改它即可调平衡（无需改代码）。
 * - filesDir/balance-override.json：用户/调试导入的覆盖配置（设置页写入，可一键清除回退）。
 *
 * 任何一层解析失败都不会让 App 起不来：降级到下一层并把原因带回 UI。
 */
class BalanceConfigRepository(private val context: Context) {

    data class Loaded(
        val config: BalanceConfig,
        val source: String,
        val error: String? = null
    )

    private val overrideFile: File get() = File(context.filesDir, OVERRIDE_NAME)

    fun hasOverride(): Boolean = overrideFile.isFile

    fun load(): Loaded {
        var error: String? = null

        if (overrideFile.isFile) {
            val text = runCatching { overrideFile.readText() }.getOrNull()
            if (text != null) {
                runCatching { BalanceConfigJson.parse(text) }
                    .onSuccess { return Loaded(it, "外部配置 · $OVERRIDE_NAME") }
                    .onFailure { error = "外部配置无效，已回退：${it.message}" }
            }
        }

        val asset = runCatching {
            context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        }.getOrNull()
        if (asset != null) {
            runCatching { BalanceConfigJson.parse(asset) }
                .onSuccess { return Loaded(it, "内置配置 · assets/$ASSET_NAME", error) }
                .onFailure {
                    error = listOfNotNull(error, "内置配置无效：${it.message}").joinToString("；")
                }
        }

        return Loaded(BalanceConfig.Default, "代码内置默认值", error)
    }

    /** 先校验再落盘：非法 JSON 不写入，避免把可用配置弄坏。 */
    fun saveOverride(json: String): Result<BalanceConfig> = runCatching {
        val cfg = BalanceConfigJson.parse(json)
        overrideFile.writeText(json)
        cfg
    }

    fun clearOverride(): Boolean = !overrideFile.exists() || overrideFile.delete()

    fun exportCurrentAsJson(config: BalanceConfig): String = BalanceConfigJson.encode(config)

    companion object {
        const val ASSET_NAME = "config/balance.json"
        const val OVERRIDE_NAME = "balance-override.json"
    }
}
