package com.moyun.academy.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/** 职业路径定义。 */
data class CareerPath(
    val id: String,
    val label: String,
    val description: String,
    /** 参考的章号列表（D4.1/D5.2 等），指向内容里的真实章。 */
    val chapters: List<String>
)

/**
 * 职业路径数据源。
 *
 * 路径 → 章号的映射放在 `assets/config/career_paths.json`，
 * 与内容包和代码解耦：调整职业路径只需改 JSON，不改代码不改数据库。
 * 章号不在内容里的路径项会被静默跳过（保持前向兼容，不因内容变动崩溃）。
 */
@Singleton
class CareerPathRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val paths: List<CareerPath> by lazy { load() }

    fun all(): List<CareerPath> = paths

    fun byId(id: String): CareerPath? = paths.firstOrNull { it.id == id }

    companion object {
        private const val ASSET = "config/career_paths.json"

        /**
         * 取路径下实际存在的章号。
         *
         * @param validChapters 内容里确实存在的章号（由 CatalogTree 提供）
         */
        fun chaptersIn(path: CareerPath, validChapters: Set<String>): List<String> =
            path.chapters.filter { it in validChapters }
    }

    private fun load(): List<CareerPath> {
        val root = runCatching {
            json.parseToJsonElement(context.assets.open(ASSET).bufferedReader().use { it.readText() })
                .jsonObject
        }.getOrNull() ?: return emptyList()
        val paths = root["paths"]?.jsonObject ?: return emptyList()
        return paths.map { (id, node) ->
            val obj = node.jsonObject
            CareerPath(
                id = id,
                label = obj["label"]?.jsonPrimitive?.content ?: id,
                description = obj["description"]?.jsonPrimitive?.content ?: "",
                chapters = obj["chapters"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            )
        }
    }
}
