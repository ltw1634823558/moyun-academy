package com.moyun.academy.core.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * 从讲义库里流式取出**一个知识点**的 JSON 原文。
 *
 * `kp_content.json` 有 35MB、两千多个顶层键（键 = 知识点编号）。旧实现把整个文件读成字符串、
 * 再建一棵完整的 JSON 树，只为取其中一条：上百 MB 内存、好几秒，低端机直接卡死。
 * 这里按字节扫一遍文件，遇到目标键才把它的值抄下来，其余内容读过即丢。
 *
 * 只认顶层结构 `{ "<kpId>": {...}, ... }`：
 *  - 键与值之间允许任意空白；值可以是对象、数组或标量；
 *  - 在字节层面跟踪「是否在字符串里 / 括号深度」是安全的——JSON 是合法 UTF-8，
 *    多字节字符的每个字节都 ≥ 0x80，不会与 `"` `{` `}` `[` `]` `\` 这些 ASCII 结构字符撞车。
 *
 * 扫到文件末尾还没遇到目标键返回 null（这个知识点没有讲义条目，不是错误）；
 * 文件结构不对也返回 null，由调用方按「没有讲义」降级。
 *
 * 纯函数、不依赖 Android，便于单测。
 */
internal fun extractKpEntry(input: InputStream, kpId: String): String? {
    val target = kpId.toByteArray(Charsets.UTF_8)
    val buf = ByteArray(BUFFER_BYTES)
    var pos = 0
    var limit = 0
    var pushed = -1

    fun read(): Int {
        if (pushed >= 0) {
            val c = pushed
            pushed = -1
            return c
        }
        if (pos >= limit) {
            limit = input.read(buf)
            if (limit <= 0) return -1
            pos = 0
        }
        return buf[pos++].toInt() and 0xFF
    }

    fun skipWs() {
        while (true) {
            val c = read()
            if (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code) continue
            if (c >= 0) pushed = c
            return
        }
    }

    fun readKey(): ByteArray? {
        val out = ByteArrayOutputStream(32)
        while (true) {
            val c = read()
            if (c == -1) return null
            if (c == '\\'.code) {
                val n = read()
                if (n == -1) return null
                out.write(c)
                out.write(n)
                continue
            }
            if (c == '"'.code) break
            out.write(c)
        }
        return out.toByteArray()
    }

    // 读一个值：[capture] 为 true 时把原文抄下来。返回值的 JSON 原文（不捕获时为空串），结构不对返回 null。
    fun readValue(capture: Boolean): String? {
        val out = if (capture) ByteArrayOutputStream(64 * 1024) else null
        var depth = 0
        var inString = false
        var escaped = false
        var any = false
        while (true) {
            val c = read()
            if (c == -1) return null
            if (!inString && depth == 0 && (c == ','.code || c == '}'.code)) {
                // 标量值的结束：分隔符不属于这个值，退回去让主循环接着读
                if (!any) return null
                pushed = c
                return out?.toString("UTF-8")?.trim().orEmpty()
            }
            any = true
            out?.write(c)
            if (inString) {
                if (escaped) escaped = false
                else if (c == '\\'.code) escaped = true
                else if (c == '"'.code) inString = false
            } else when (c) {
                '"'.code -> inString = true
                '{'.code, '['.code -> depth++
                '}'.code, ']'.code -> {
                    depth--
                    // 对象 / 数组读到自己的收尾括号即结束
                    if (depth <= 0) return out?.toString("UTF-8")?.trim().orEmpty()
                }
            }
        }
    }

    skipWs()
    if (read() != '{'.code) return null
    while (true) {
        skipWs()
        var c = read()
        if (c == -1) return null
        if (c == '}'.code) return null          // 整个文件扫完都没有这个知识点
        if (c == ','.code) {                    // 上一条目后面的逗号
            skipWs()
            c = read()
            if (c == -1) return null
        }
        if (c != '"'.code) return null
        val key = readKey() ?: return null
        skipWs()
        if (read() != ':'.code) return null
        skipWs()
        val want = key.contentEquals(target)
        val value = readValue(capture = want) ?: return null
        if (want) return value
    }
}

private const val BUFFER_BYTES = 256 * 1024
