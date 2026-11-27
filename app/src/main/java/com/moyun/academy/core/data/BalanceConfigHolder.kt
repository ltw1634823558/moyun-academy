package com.moyun.academy.core.data

import com.moyun.academy.core.domain.BalanceConfig
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 数值配置的运行时持有者（P2-6）。
 *
 * 引擎通过 `{ holder.current }` 在每次调用时取值，所以设置页「重载/恢复默认」后
 * **无需重启 App**，下一场战斗/下一次抽卡即按新数值计算。
 * 注意：进行中的战斗不会回溯重算已经发生的事件，这是刻意取舍（避免中途数值跳变）。
 */
@Singleton
class BalanceConfigHolder @Inject constructor(
    private val repository: BalanceConfigRepository
) {
    @Volatile
    var current: BalanceConfig = BalanceConfig.Default
        private set

    @Volatile
    var source: String = "代码内置默认值"
        private set

    @Volatile
    var lastError: String? = null
        private set

    init {
        runCatching { reload() }
    }

    fun reload(): Result<Unit> = runCatching {
        val loaded = repository.load()
        current = loaded.config
        source = loaded.source
        lastError = loaded.error
    }

    /** 恢复内置：删除外部覆盖文件后重新加载（assets 配置仍会生效）。 */
    fun reset(): Result<Unit> = runCatching {
        repository.clearOverride()
        reload().getOrThrow()
    }

    /** 导入外部配置文本：校验通过才落盘并立即生效。 */
    fun importOverride(json: String): Result<Unit> = runCatching {
        repository.saveOverride(json).getOrThrow()
        reload().getOrThrow()
    }

    fun hasOverride(): Boolean = repository.hasOverride()

    /** 当前配置的 JSON 快照，供设置页展示/复制。 */
    fun asJson(): String = repository.exportCurrentAsJson(current)
}
