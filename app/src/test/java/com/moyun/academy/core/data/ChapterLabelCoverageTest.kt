package com.moyun.academy.core.data

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File

/**
 * 章名表覆盖闸门。
 *
 * 目录页的小目录标题取自 `assets/config/chapter_labels.json`。
 * 若新增内容包却忘记配章名，用户会在目录里看到 `D6.32` 这种编号，
 * 不知道这一章讲什么——这个测试就是防止这种漂移。
 *
 * 同时反向检查：名称表里不能残留内容中已不存在的章号（删除内容后忘清理）。
 */
class ChapterLabelCoverageTest {

    private val assetFile = File("src/main/assets/config/chapter_labels.json")
    private val contentDir = File("src/main/assets/content")

    private fun labels(): Map<String, String> {
        val root = Json { ignoreUnknownKeys = true }
            .parseToJsonElement(assetFile.readText()).jsonObject
        return root["chapters"]!!.jsonObject
            .mapValues { (_, v) -> v.jsonPrimitive.content }
    }

    /** 内容包里实际存在的章号集合。 */
    private fun chaptersInContent(): Set<String> {
        val result = mutableSetOf<String>()
        contentDir.listFiles { f -> f.name.endsWith(".json") }?.forEach { file ->
            val root = Json { ignoreUnknownKeys = true }
                .parseToJsonElement(file.readText()).jsonObject
            root["knowledge_points"]?.let { kps ->
                kps.toString() // 只用于触发解析，下面用正则提取更稳
            }
            // 直接按文本提取 kp_id，避免为测试引入完整 DTO
            Regex("\"kp_id\"\\s*:\\s*\"([^\"]+)\"").findAll(file.readText()).forEach { m ->
                val parts = m.groupValues[1].split('.')
                if (parts.size == 4) result.add("${parts[0]}.${parts[1]}")
            }
        }
        return result
    }

    @Test
    fun `每个章都有可读名称`() {
        val chapters = chaptersInContent()
        val labels = labels()
        val missing = chapters - labels.keys
        assertThat(missing).isEmpty()
        println("章名覆盖: ${labels.keys.count { it in chapters }}/${chapters.size}")
    }

    @Test
    fun `章名表不含内容里已不存在的章`() {
        val chapters = chaptersInContent()
        val extra = labels().keys - chapters
        assertThat(extra).isEmpty()
    }

    @Test
    fun `章名不是空串也不是纯编号`() {
        val bad = labels().filter { (code, label) ->
            label.isBlank() || label == code
        }
        assertThat(bad).isEmpty()
    }

    @Test
    fun `八领域都有可读名称`() {
        val root = Json { ignoreUnknownKeys = true }
            .parseToJsonElement(assetFile.readText()).jsonObject
        val domains = root["domains"]!!.jsonObject
            .mapValues { (_, v) -> v.jsonPrimitive.content }
        assertThat(domains.keys).containsExactly("D1", "D2", "D3", "D4", "D5", "D6", "D7", "D8")
        assertThat(domains.values.count { it.isNotBlank() }).isEqualTo(8)
    }
}
