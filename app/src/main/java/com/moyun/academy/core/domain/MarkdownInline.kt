package com.moyun.academy.core.domain

/**
 * 轻量 Markdown 行内解析（纯函数，可 JVM 单测）。
 *
 * 为什么自己写：讲义内容里用了 `**粗体**`、`` `代码` ``、`- 列表` 这些最基本的标记，
 * 但项目不引 Markdown 库（一个完整解析器几百 KB，而我们只需要行内样式）。
 * 不解析的后果是真机上直接显示 `**题目**`，非常难看——这是实际发生过的问题。
 *
 * 支持的语法（刻意保持最小集）：
 * - `**粗体**`
 * - `` `行内代码` ``
 * - `*斜体*`
 * - 段首 `- ` / `• ` 列表
 * - 段首 `#`~`###` 标题（渲染层决定字号，这里只标记层级）
 *
 * 不支持：链接、图片、表格、嵌套列表——讲义里没有也不能有（内容生成器不产出）。
 * 遇到不认识的标记原样保留，不吞字符。
 */
object MarkdownInline {

    enum class Kind { TEXT, BOLD, CODE, ITALIC }

    /** 一段带样式的文本片段。 */
    data class Span(val text: String, val kind: Kind = Kind.TEXT)

    /** 一行的语义类型。 */
    enum class LineKind {
        PARAGRAPH,  // 普通段落
        BULLET,     // 列表项（已去掉 `- ` 前缀）
        HEADING,    // 标题（level 1-3）
        BLANK       // 空行
    }

    data class Line(
        val kind: LineKind,
        val spans: List<Span>,
        val level: Int = 0
    )

    /**
     * 解析整段正文：先按行切，再对每行做行内样式。
     *
     * 注意：**空行要保留**——它是段落分隔的依据，渲染层靠它加段间距。
     */
    fun parse(text: String): List<Line> {
        if (text.isBlank()) return emptyList()
        return text.split("\n").map { raw -> parseLine(raw) }
    }

    private fun parseLine(raw: String): Line {
        val trimmed = raw.trimEnd()
        if (trimmed.isBlank()) return Line(LineKind.BLANK, emptyList())

        // 标题
        val headingMatch = Regex("^(#{1,3})\\s+(.*)$").find(trimmed)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            return Line(LineKind.HEADING, inline(headingMatch.groupValues[2]), level)
        }

        // 列表项
        val bullet = Regex("^\\s*[-•*]\\s+(.*)$").find(trimmed)
        if (bullet != null) {
            return Line(LineKind.BULLET, inline(bullet.groupValues[1]))
        }

        return Line(LineKind.PARAGRAPH, inline(trimmed))
    }

    /**
     * 行内样式解析：把 `**x**`、`` `x` ``、`*x*` 拆成带类型片段。
     *
     * 实现用顺序扫描而不是正则替换：正则处理嵌套和边界（如 `**a**b**c**`）
     * 很容易出错，而扫描状态机是线性的、行为可预测。
     */
    fun inline(text: String): List<Span> {
        if (text.isEmpty()) return emptyList()
        val out = mutableListOf<Span>()
        val buf = StringBuilder()
        var i = 0

        fun flush() {
            if (buf.isNotEmpty()) {
                out += Span(buf.toString(), Kind.TEXT)
                buf.clear()
            }
        }

        while (i < text.length) {
            // **粗体**
            if (i + 1 < text.length && text[i] == '*' && text[i + 1] == '*') {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    flush()
                    out += Span(text.substring(i + 2, end), Kind.BOLD)
                    i = end + 2
                    continue
                }
            }
            // `代码`
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flush()
                    out += Span(text.substring(i + 1, end), Kind.CODE)
                    i = end + 1
                    continue
                }
            }
            // *斜体*（要求非空且不是 ** 的一部分）
            if (text[i] == '*' && (i + 1 >= text.length || text[i + 1] != '*')) {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    flush()
                    out += Span(text.substring(i + 1, end), Kind.ITALIC)
                    i = end + 1
                    continue
                }
            }
            buf.append(text[i])
            i++
        }
        flush()
        return out
    }

    /** 去掉所有标记，返回纯文本（用于分享/复制/无障碍朗读）。 */
    fun strip(text: String): String =
        parse(text).flatMap { it.spans }
            .joinToString("") { it.text }
            .replace(Regex("\\n{3,}"), "\n\n")
}