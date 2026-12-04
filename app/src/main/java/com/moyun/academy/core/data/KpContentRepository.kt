package com.moyun.academy.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 教程正文的一节。
 *
 * [body] 用 `\n\n` 分段（正文本身不含 Markdown 语法——渲染层不引 Markdown 库，
 * 免得为一段加粗再拉一个依赖进来）；[code] 是可选示例代码，等宽显示。
 *
 * 讲义化的四个扩展字段（都带默认值，旧数据零迁移）：
 * - [codeLang]  代码块的语言标签，用于语法提示与复制时加注释头
 * - [tips]      「记住这一点」——本节最该带走的一两句
 * - [pitfalls]  「常见错误」——学习者真会踩的坑，比正确答案更有教学价值
 * - [visual]    本节配的分步可视化 id（指向 kp_visual.json）
 */
data class KpSection(
    val title: String,
    val body: String,
    val code: String? = null,
    val codeLang: String = "",
    val tips: List<String> = emptyList(),
    val pitfalls: List<String> = emptyList(),
    val visual: String = ""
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

    private val loadLock = Mutex()

    @Volatile
    private var cache: Map<String, KpContent>? = null

    /**
     * 懒加载 + 只解析一次。
     *
     * kp_content.json 实测 33MB：旧实现是 `by lazy { load() }`，首次进讲义页时会在
     * 主线程同步 readText + parseToJsonElement（卡死数秒，低端机可能 OOM）。
     * 这里改为首次访问时切到 IO 线程，并用 Mutex 保证并发首访只解析一次。
     */
    private suspend fun ensureLoaded(): Map<String, KpContent> {
        cache?.let { return it }
        return loadLock.withLock {
            cache ?: withContext(Dispatchers.IO) { load() }.also { cache = it }
        }
    }

    suspend fun get(kpId: String): KpContent? = ensureLoaded()[kpId]

    suspend fun all(): Map<String, KpContent> = ensureLoaded()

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
                    val tips = s["tips"]?.let { el ->
                        runCatching { el.jsonArray.map { it.jsonPrimitive.content } }.getOrNull()
                    }.orEmpty()
                    val pitfalls = s["pitfalls"]?.let { el ->
                        runCatching { el.jsonArray.map { it.jsonPrimitive.content } }.getOrNull()
                    }.orEmpty()
                    // 标题与正文都空的分节没有展示价值，直接丢掉（脏数据不进界面）
                    if (title.isBlank() && body.isBlank()) null
                    else KpSection(
                        title = title,
                        body = body,
                        code = s["code"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                        codeLang = s["codeLang"]?.jsonPrimitive?.content.orEmpty(),
                        tips = tips,
                        pitfalls = pitfalls,
                        visual = s["visual"]?.jsonPrimitive?.content.orEmpty()
                    )
                } ?: emptyList()
            )
        }
    }

    private companion object {
        const val ASSET = "config/kp_content.json"
    }
}
