package com.moyun.academy.core.data

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import java.io.File

/**
 * 讲义库的流式取条（[extractKpEntry]）。
 *
 * 35MB 的 kp_content.json 只取其中一个知识点；这里守住「取出来的东西与整体解析出来的完全一样」，
 * 包括字符串里的括号 / 引号 / 反斜杠、文件首尾的条目，以及各种残缺输入不能把扫描器带崩。
 */
class KpContentScannerTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun extract(text: String, key: String): String? = extractKpEntry(text.byteInputStream(), key)

    @Test
    fun `逐个取出顶层键的值 与整体解析一致`() {
        val text = """
            {"D1.1.1.001": {"title": "a", "concept": "c", "keyPoints": ["k1", "k2"],
                "sections": [{"title": "s1", "body": "b1"}]},
             "D1.1.1.002": {"title": "b", "concept": "", "keyPoints": [], "sections": []},
             "D1.1.1.003": {"title": "中文标题", "concept": "含 {} 与 \" 引号",
                "keyPoints": ["括号 { } [ ]"], "sections": []},
             "D1.1.1.004": "标量值",
             "D1.1.1.005": 42}
        """.trimIndent()
        val root = json.parseToJsonElement(text).jsonObject
        root.keys.forEach { key ->
            val raw = extract(text, key)
            assertThat(raw).isNotNull()
            assertThat(json.parseToJsonElement(raw!!)).isEqualTo(root[key])
        }
    }

    @Test
    fun `字符串里的括号 引号 反斜杠不会打断结构`() {
        val text = """{"a": {"s": "}{\" x \\ y", "t": "[不是数组] {", "z": 1},
            |"b": [1, {"k": "}, ]"}],
            |"c": "plain } value",
            |"target": {"end": "}", "list": ["}", "]"]}}
        """.trimMargin()
        val root = json.parseToJsonElement(text).jsonObject
        // 先跳过前面几条结构「脏」的值，再取目标
        listOf("target", "b", "c").forEach { key ->
            val raw = extract(text, key)!!
            assertThat(json.parseToJsonElement(raw)).isEqualTo(root[key])
        }
    }

    @Test
    fun `不存在的键 空输入 结构不对都返回 null`() {
        assertThat(extract("""{"a": {"x": 1}}""", "b")).isNull()
        assertThat(extract("", "a")).isNull()
        assertThat(extract("   ", "a")).isNull()
        assertThat(extract("[]", "a")).isNull()
        // 读到一半断了：跳过别的条目时断、读目标条目时断，都不能抛异常
        assertThat(extract("""{"a": {"x": 1""", "b")).isNull()
        assertThat(extract("""{"a": {"x": 1}, "b": {"y"""", "b")).isNull()
        assertThat(extract("""{"a" """, "a")).isNull()
        assertThat(extract("""{"a": }""", "a")).isNull()
    }

    @Test
    fun `真实讲义库 取出的条目与整体解析完全一致`() {
        val file = File("src/main/assets/config/kp_content.json")
        check(file.isFile) { "找不到讲义库 ${file.absolutePath}" }
        val root = json.parseToJsonElement(file.readText()).jsonObject
        val keys = root.keys.toList()
        // 开头 / 1/3 / 一半 / 结尾各取一个：覆盖「刚扫到就命中」到「几乎扫完才命中」
        val picks = listOf(keys.first(), keys[keys.size / 3], keys[keys.size / 2], keys[keys.size - 1])
        picks.forEach { key ->
            val raw = file.inputStream().use { extractKpEntry(it, key) }
            assertThat(raw).isNotNull()
            assertThat(json.parseToJsonElement(raw!!)).isEqualTo(root[key])
        }
        assertThat(file.inputStream().use { extractKpEntry(it, "D9.9.9.999") }).isNull()
    }
}
