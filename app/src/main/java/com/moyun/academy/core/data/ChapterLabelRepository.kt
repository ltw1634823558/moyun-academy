package com.moyun.academy.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 小目录（章）名称表。
 *
 * 内容包里只有 kp_id（如 `D1.1.1.001`）没有章名，目录页若直接显示 `D1.1`，
 * 用户无从知道这一章讲什么。名称放在 `assets/config/chapter_labels.json`，
 * 与内容包解耦：新增章节只需追加一行，不必改代码、不必重建数据库。
 *
 * 缺失时回退为章号本身（如 `D6.32`），不抛异常——宁可显示编号，也不能让目录空白。
 */
@Singleton
class ChapterLabelRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val labels: Map<String, String> by lazy { load() }
    private val domains: Map<String, String> by lazy { loadDomainLabels() }

    private fun readAsset(): JsonObject? = runCatching {
        val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
        json.parseToJsonElement(text).jsonObject
    }.getOrNull()

    private fun load(): Map<String, String> {
        val root = readAsset() ?: return emptyMap()
        val chapters = root["chapters"]?.jsonObject ?: return emptyMap()
        return chapters.mapValues { (_, v) -> v.jsonPrimitive.content }
    }

    private fun loadDomainLabels(): Map<String, String> {
        val root = readAsset() ?: return emptyMap()
        val d = root["domains"]?.jsonObject ?: return emptyMap()
        return d.mapValues { (_, v) -> v.jsonPrimitive.content }
    }

    /** 章名；未收录时回退为章号。 */
    fun labelOf(chapter: String): String = labels[chapter] ?: chapter

    /** 领域名；未收录时回退为领域码。 */
    fun domainLabelOf(code: String): String = domains[code] ?: code

    /** 是否已为该章配置名称（供内容闸门检查覆盖率）。 */
    fun hasLabel(chapter: String): Boolean = labels.containsKey(chapter)

    /** 全部已配置的章号（测试用）。 */
    fun knownChapters(): Set<String> = labels.keys

    private companion object {
        const val ASSET = "config/chapter_labels.json"
    }
}
