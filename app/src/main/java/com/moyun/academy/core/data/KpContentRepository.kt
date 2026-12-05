package com.moyun.academy.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
 * [body] 是 Markdown 正文：行内样式、列表、标题，以及 ``` 围栏代码块（见 [MarkdownInline.splitBlocks]）；
 * [code] 是可选的示例代码，等宽显示。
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
 * 从 `assets/config/kp_content.json` 按需取出**一个**知识点，供「先学习再测验」的详情页使用。
 *
 * 这个文件有 35MB。最早的实现是 `by lazy { load() }`（主线程整份解析，卡死数秒）；
 * 后来改成 IO 线程整份解析后常驻内存——不卡主线程了，但一次要吃上百 MB、首次进讲义页仍要等好几秒，
 * 而且解析一旦失败就把「空」永久缓存起来，之后所有讲义页都显示「讲义编写中」。
 * 现在改为流式扫描：只把要看的那个知识点抄出来解析（见 [extractKpEntry]），
 * 最近看过的几条留在小缓存里，返回再进来不用重扫；读失败不缓存，下次进来会重试。
 */
@Singleton
class KpContentRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** 同一时刻只跑一个扫描：多个讲义页同时首开时排队，而不是并发解压 35MB。 */
    private val scanLock = Mutex()

    /**
     * 最近看过的讲义（值为 null = 这个知识点确实没有条目，也记住，免得每次都白扫一遍）。
     * 按访问时间淘汰；读写都在它自身的监视器上同步。
     */
    private val recent = object : LinkedHashMap<String, KpContent?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, KpContent?>): Boolean =
            size > CACHE_MAX
    }

    suspend fun get(kpId: String): KpContent? = withContext(Dispatchers.IO) {
        synchronized(recent) { if (recent.containsKey(kpId)) return@withContext recent[kpId] }
        scanLock.withLock {
            synchronized(recent) { if (recent.containsKey(kpId)) return@withLock recent[kpId] }
            val content = try {
                readFromAsset(kpId)
            } catch (e: Exception) {
                // 读不到（IO 异常）不缓存：旧实现会把一次失败永久记成「没有讲义」
                android.util.Log.w("KpContent", "讲义库读取失败：$kpId", e)
                return@withLock null
            }
            synchronized(recent) { recent[kpId] = content }
            content
        }
    }

    private fun readFromAsset(kpId: String): KpContent? {
        context.assets.open(ASSET).use { stream ->
            val raw = extractKpEntry(stream, kpId) ?: return null
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
            return toContent(kpId, obj)
        }
    }

    private fun toContent(kpId: String, obj: JsonObject): KpContent = KpContent(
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

    private companion object {
        const val ASSET = "config/kp_content.json"

        /** 缓存条数：够「返回上一页再点进来」「连续看相邻几个知识点」命中即可。 */
        const val CACHE_MAX = 24
    }
}
