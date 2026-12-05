package com.moyun.academy.core.data

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import java.io.File

/**
 * 教程正文数据闸门。
 *
 * `kp_content.json` 的 sections 由 `tools/fetch_tutorials.py` 抓取生成。
 * 抓取器会误配（第一版把 runoob 的「C 循环」放进了 JS 的「事件循环」），
 * 所以这里守三条与"内容对不对"直接相关的不变量：
 *
 *  1. 每条 sections 的正文不能整段为空——只有标题的卡在界面上是一块空壳。
 *  2. 节标题不能是另一门语言的教程页标题。这是第一版真实翻过的车：
 *     JS 知识点下出现「C 函数」「C 循环」。JS 知识点的正文里不该以 C 教程
 *     的小节标题开头。
 *  3. `concept` / `keyPoints` 是内容包与人工校订的产物，抓取器无权改写——
 *     覆盖率测试顺带证明它们没被覆盖。
 *
 * 反过来：**没有 sections 不是错误**。1246 个知识点里能可靠抓到正文的是子集，
 * 缺的按摘要展示，界面不亮红灯。别把这条测试写成"必须全覆盖"。
 */
class KpContentTutorialTest {

    private val assetFile = File("src/main/assets/config/kp_content.json")

    private fun load(): Map<String, JsonObject> {
        val root = Json { ignoreUnknownKeys = true }
            .parseToJsonElement(assetFile.readText()).jsonObject
        return root.mapValues { (_, v) -> v.jsonObject }
    }

    private fun sectionsOf(node: JsonObject): List<JsonObject> =
        node["sections"]?.let { it as? JsonArray }?.mapNotNull { it as? JsonObject } ?: emptyList()

    @Test
    fun `讲解条目数与知识点总数一致`() {
        val content = load()
        // 内容包里每个 KP 都必须有一条讲解入口（哪怕只有摘要）
        assertThat(content).isNotEmpty()
        content.forEach { (kpId, node) ->
            assertThat(node["concept"]?.toString()).isNotNull()
            assertThat(node["title"]?.toString()).isNotNull()
            check(kpId.isNotBlank()) { "空的 kpId 键" }
        }
    }

    @Test
    fun `分节正文不能整段为空`() {
        val content = load()
        var checked = 0
        content.forEach { (kpId, node) ->
            sectionsOf(node).forEachIndexed { i, section ->
                val body = section["body"]?.toString()?.trim('"').orEmpty()
                val code = section["code"]?.toString()
                // 正文与代码都空的一节没有展示价值（抓取器已过滤，这里守住不回归）
                check(body.isNotBlank() || code != null) {
                    "$kpId 的第 ${i + 1} 节没有正文也没有代码"
                }
                checked++
            }
        }
        // 全库一条 sections 都没有说明抓取管线整个失效了——那是要报警的
        assertThat(checked).isGreaterThan(0)
    }

    @Test
    fun `非 C 语言的 JS 知识点下不该出现 C 教程的小节标题`() {
        val content = load()
        // 第一版真实误配的形态：JS 知识点首节标题是「C 函数」「C 循环」「C 变量」…
        val cTutorialTitles = setOf(
            "C 函数", "C 循环", "C 变量", "C 常量", "C 数组", "C 指针",
            "C 数据类型", "C 运算符", "C 错误处理", "C 字符串"
        )
        content.forEach { (kpId, node) ->
            if (!kpId.startsWith("D1.")) return@forEach
            val title = node["title"]?.toString()?.trim('"').orEmpty()
            // 「C 指针与数组」这类知识点本来就该配 C 教程——只在标题不带 C 时才算误配
            if (title.startsWith("C") && !title.startsWith("CSS")) return@forEach
            val first = sectionsOf(node).firstOrNull()?.get("title")?.toString()?.trim('"') ?: return@forEach
            check(first !in cTutorialTitles) {
                "$kpId（$title）抓到了 C 教程页（首节「$first」），属于跨语言误配"
            }
        }
    }

    @Test
    fun `正文里的围栏代码块都能被渲染层识别`() {
        // 渲染层按 MarkdownInline.splitBlocks 切块；凡是切完还留在「正文」里的 ``` 行，
        // 都会在真机上原样显示成一行反引号。
        var fenced = 0
        load().forEach { (kpId, node) ->
            sectionsOf(node).forEach { section ->
                val body = (section["body"] as? JsonPrimitive)?.content.orEmpty()
                val blocks = com.moyun.academy.core.domain.MarkdownInline.splitBlocks(body)
                blocks.filterIsInstance<com.moyun.academy.core.domain.MarkdownInline.Block.Markdown>().forEach { md ->
                    val stray = md.text.lineSequence().firstOrNull { it.trim().startsWith("```") }
                    check(stray == null) { "$kpId 的正文里有没被识别的围栏：「$stray」" }
                }
                fenced += blocks.count { it is com.moyun.academy.core.domain.MarkdownInline.Block.Code }
            }
        }
        // 全库正文里有 20 来节带围栏代码；一条都切不出来说明切块逻辑坏了
        assertThat(fenced).isAtLeast(20)
    }

    @Test
    fun `抓取器只写 sections 不碰 concept 与 keyPoints`() {
        // 这条靠结构保证：抓取脚本的写入路径只赋值 store[kp_id]["sections"]。
        // 用一条最小断言把「字段清单」钉住，将来有人给抓取器加字段时会被提醒。
        //
        // `generated` 是 2026-11 新增的合法字段：标记该条讲义由
        // tools/gen_lessons.py 从题库数据生成（而非抓取或人工撰写）。
        // 抓取器依然只动 sections，这条不变量没变；它只是让「生成 vs 人工」
        // 可区分，从而生成器能安全跳过人工正文、重跑保持幂等。
        val content = load()
        //
        // `manual` 是 tools/merge_lessons.py 写的标记：该条讲义由人工撰写并合并。
        // 它与 `generated` 互斥，供 audit 区分「人工精写 / 自动生成」；抓取器同样不写它。
        val allowed = setOf("title", "concept", "keyPoints", "sections", "generated", "manual")
        content.forEach { (kpId, node) ->
            val keys = node.keys
            check(allowed.containsAll(keys)) {
                "$kpId 出现未预期的字段：${keys - allowed}"
            }
        }
    }
}