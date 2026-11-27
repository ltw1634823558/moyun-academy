package com.moyun.academy.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 教程正文的一节。
 *
 * [body] 用 `\n\n` 分段（正文本身不含 Markdown 语法——渲染层不引 Markdown 库，
 * 免得为一段加粗再拉一个依赖进来）；[code] 是可选示例代码，等宽显示。
 */
data class KpSection(
    val title: String,
    val body: String,
    val code: String? = null
)

/**
 * 知识点讲解内容。
 *
 * 两层结构：`concept` + `keyPoints` 是速览摘要（内容包生成时就有），
 * `sections` 是分节教程正文（抓取/人工编写补充）。**没有 sections 时不是错误**——
 * 1246 个知识点里能自动取到可靠正文的子集有限，缺的仍按摘要页展示，
 * 界面不能因此变空白。
 */
data class KpContent(
    val kpId: String,
    val title: String,
    val concept: String,
    val keyPoints: List<String>,
    val sections: List<KpSection> = emptyList()
)

/**
 * 知识讲解数据源。
 *
 * 从 `assets/config/kp_content.json` 加载知识点讲解，
 * 供「先学习再测验」的详情页使用。
 */
@Singleton
class KpContentRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache: Map<String, KpContent> by lazy { load() }

    fun get(kpId: String): KpContent? = cache[kpId]

    fun all(): Map<String, KpContent> = cache

    private fun load(): Map<String, KpContent> {
        val root = runCatching {
            json.parseToJsonElement(context.assets.open(ASSET).bufferedReader().use { it.readText() })
                .jsonObject
        }.getOrNull() ?: return emptyMap()
        return root.mapValues { (kpId, node) ->
            val obj = node.jsonObject
            KpContent(
                kpId = kpId,
                title = obj["title"]?.jsonPrimitive?.content ?: kpId,
                concept = obj["concept"]?.jsonPrimitive?.content ?: "",
                keyPoints = obj["keyPoints"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                sections = obj["sections"]?.jsonArray?.mapNotNull { section ->
                    val s = section.jsonObject
                    val title = s["title"]?.jsonPrimitive?.content.orEmpty()
                    val body = s["body"]?.jsonPrimitive?.content.orEmpty()
                    // 标题与正文都空的分节没有展示价值，直接丢掉（脏数据不进界面）
                    if (title.isBlank() && body.isBlank()) null
                    else KpSection(
                        title = title,
                        body = body,
                        code = s["code"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                    )
                } ?: emptyList()
            )
        }
    }

    private companion object {
        const val ASSET = "config/kp_content.json"
    }
}
