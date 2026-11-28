package com.moyun.academy.core.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 分步可视化的数据模型（对齐 hello-algo 的「动画图解」）。
 *
 * 设计取舍：hello-algo 的动画本质是「一组帧 = 一组数据结构快照 + 一句说明」。
 * 用帧序列而不是视频/Lottie，换来三件事：
 * 1. **可暂停、可单步、可回退**——学习时最需要「停在这一步看仔细」；
 * 2. **纯数据**——内容作者写 JSON 就行，不用做动效工程；
 * 3. **可测试**——帧序列是纯值，能在 JVM 上断言，不比像素。
 *
 * 一个 `kind` 决定用哪套图元渲染，`frames` 是快照序列。
 */
data class VisualSpec(
    val id: String,
    val title: String,
    /** 图元类型：array / tree / graph / pointer。未知类型按 unsupported 处理，不崩。 */
    val kind: String,
    val frames: List<VisualFrame> = emptyList(),
    val caption: String = ""
) {
    val supported: Boolean get() = kind in SUPPORTED_KINDS
    val usable: Boolean get() = supported && frames.isNotEmpty()

    companion object {
        val SUPPORTED_KINDS = setOf("array", "tree", "graph", "pointer")
    }
}

/**
 * 一帧。
 *
 * [state] 保持成扁平键值（数组用 `array`、下标标记用 `highlight` 等），
 * 而不是给每种图元定义一套强类型——内容作者换图元时不用改解析器，
 * 渲染层只读自己认识的键。这比强类型更耐脏数据。
 */
data class VisualFrame(
    val caption: String,
    val state: FrameState
)

/**
 * 帧状态。只保留渲染真正需要的几类值：
 * - [numbers]  数组图元的数据
 * - [labels]   树上节点的文本（按层序）/ 图的节点名
 * - [marks]    需要高亮的元素（数组下标 / 节点名）
 * - [pointers] 指针位置（名字 → 下标或节点名），画箭头用
 * - [flags]    布尔标记（如已排序区 / 已访问），供着色
 */
data class FrameState(
    val numbers: List<Int> = emptyList(),
    val labels: List<String> = emptyList(),
    val marks: List<String> = emptyList(),
    val pointers: Map<String, String> = emptyMap(),
    val flags: Map<String, Boolean> = emptyMap()
)

/**
 * `kp_visual.json` 解析器。
 *
 * 数据形状：
 * ```json
 * {
 *   "D2.1.1.001": {
 *     "title": "冒泡排序一轮",
 *     "kind": "array",
 *     "caption": "相邻两两比较，大的往后挪",
 *     "frames": [
 *       {"caption": "比较 5 与 2", "state": {"array": [5,2,4,1], "highlight": [0,1]}},
 *       {"caption": "交换后", "state": {"array": [2,5,4,1], "highlight": [1,2]}}
 *     ]
 *   }
 * }
 * ```
 *
 * 容错原则：**单条坏数据只丢那一条，不整份解析失败**。内容包是手写的，
 * 一个知识点写错不该让整个图鉴/讲义页变空白。
 */
object VisualSpecParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parseAll(text: String): Map<String, VisualSpec> {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return emptyMap()
        return root.mapNotNull { (kpId, node) ->
            val spec = runCatching { parseOne(kpId, node.jsonObject) }.getOrNull()
            spec?.let { kpId to it }
        }.toMap()
    }

    private fun parseOne(id: String, obj: JsonObject): VisualSpec? {
        val kind = obj.str("kind") ?: return null
        val frames = obj["frames"]?.let { el ->
            runCatching { el.jsonArray.mapNotNull { parseFrame(it.jsonObject) } }.getOrNull()
        }.orEmpty()
        // 没有帧的可视化没有意义，直接判为不可用（渲染层也不会画空框）
        if (frames.isEmpty()) return null
        return VisualSpec(
            id = id,
            title = obj.str("title") ?: id,
            kind = kind,
            frames = frames,
            caption = obj.str("caption").orEmpty()
        )
    }

    private fun parseFrame(obj: JsonObject): VisualFrame? {
        val caption = obj.str("caption").orEmpty()
        val stateObj = obj["state"]?.let { runCatching { it.jsonObject }.getOrNull() }
            ?: return null
        return VisualFrame(caption = caption, state = parseState(stateObj))
    }

    private fun parseState(obj: JsonObject): FrameState = FrameState(
        numbers = obj["array"]?.let { el ->
            runCatching { el.jsonArray.mapNotNull { it.jsonPrimitive.intOrNull } }.getOrNull()
        }.orEmpty(),
        labels = obj["nodes"]?.let { el ->
            runCatching { el.jsonArray.mapNotNull { it.stringOrNull() } }.getOrNull()
        }.orEmpty(),
        // highlight 与 visited 都收进 marks：渲染层只关心「要突出的元素」
        marks = buildList {
            obj["highlight"]?.let { el ->
                runCatching { el.jsonArray.forEach { add(it.stringOrNull().orEmpty()) } }
            }
            obj["visited"]?.let { el ->
                runCatching { el.jsonArray.forEach { add(it.stringOrNull().orEmpty()) } }
            }
        }.filter { it.isNotBlank() },
        pointers = obj["pointers"]?.let { el ->
            runCatching {
                el.jsonObject.mapNotNull { (k, v) -> v.stringOrNull()?.let { k to it } }.toMap()
            }.getOrNull()
        }.orEmpty(),
        flags = obj["flags"]?.let { el ->
            runCatching {
                el.jsonObject.mapNotNull { (k, v) ->
                    v.jsonPrimitive.booleanOrNull?.let { k to it }
                }.toMap()
            }.getOrNull()
        }.orEmpty()
    )

    private fun JsonObject.str(key: String): String? =
        this[key]?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
            ?.takeIf { it.isNotBlank() }

    /** JSON 里数字与字符串混排很常见（节点名可能是 1 也可能是 "1"），统一取文本。 */
    private fun kotlinx.serialization.json.JsonElement.stringOrNull(): String? =
        runCatching { jsonPrimitive.content }.getOrNull()
}