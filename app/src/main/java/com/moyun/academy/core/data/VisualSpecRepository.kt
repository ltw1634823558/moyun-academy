package com.moyun.academy.core.data

import android.content.Context
import com.moyun.academy.core.domain.VisualSpec
import com.moyun.academy.core.domain.VisualSpecParser
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 分步可视化数据源（`assets/config/kp_visual.json`）。
 *
 * 文件**可以不存在**：可视化是讲义的增强项，不是必需品。
 * 没有它就相当于所有知识点都没有配动画，讲义页照常显示文字部分——
 * 这条路径被 `VisualSpecTest` 覆盖（解析空文件返回空表）。
 */
@Singleton
class VisualSpecRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val cache: Map<String, VisualSpec> by lazy { load() }

    fun get(kpId: String): VisualSpec? = cache[kpId]?.takeIf { it.usable }

    fun all(): Map<String, VisualSpec> = cache.filterValues { it.usable }

    /** 已配可视化的知识点数量——审计脚本与讲义页都用它判断覆盖率。 */
    fun count(): Int = all().size

    private fun load(): Map<String, VisualSpec> {
        val text = runCatching {
            context.assets.open(ASSET).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return emptyMap()
        return VisualSpecParser.parseAll(text)
    }

    private companion object {
        const val ASSET = "config/kp_visual.json"
    }
}