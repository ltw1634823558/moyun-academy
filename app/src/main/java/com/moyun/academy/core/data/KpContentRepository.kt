package com.moyun.academy.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonArray
import javax.inject.Inject
import javax.inject.Singleton

/** 知识点讲解内容。 */
data class KpContent(
    val kpId: String,
    val title: String,
    val concept: String,
    val keyPoints: List<String>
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
                keyPoints = obj["keyPoints"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            )
        }
    }

    private companion object {
        const val ASSET = "config/kp_content.json"
    }
}
