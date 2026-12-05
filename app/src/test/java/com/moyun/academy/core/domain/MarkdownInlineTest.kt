package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Markdown 行内解析测试。
 *
 * 背景：讲义正文里用了 `**粗体**` 标记，但渲染层当初直接把原文塞给 Text，
 * 真机上显示的是一堆星号（用户截图反馈「显示挺乱的」）。这个解析器就是为修它而写。
 */
class MarkdownInlineTest {

    @Test
    fun `粗体被识别`() {
        val lines = MarkdownInline.parse("**题目**：REST 资源设计")
        assertThat(lines).hasSize(1)
        val spans = lines[0].spans
        assertThat(spans[0].kind).isEqualTo(MarkdownInline.Kind.BOLD)
        assertThat(spans[0].text).isEqualTo("题目")
        assertThat(spans[1].text).isEqualTo("：REST 资源设计")
        assertThat(spans[1].kind).isEqualTo(MarkdownInline.Kind.TEXT)
    }

    @Test
    fun `行内代码被识别`() {
        val spans = MarkdownInline.inline("调用 `SETNX` 加锁")
        assertThat(spans.map { it.kind })
            .containsExactly(MarkdownInline.Kind.TEXT, MarkdownInline.Kind.CODE, MarkdownInline.Kind.TEXT)
            .inOrder()
        assertThat(spans[1].text).isEqualTo("SETNX")
    }

    @Test
    fun `斜体被识别且不误吃粗体`() {
        val spans = MarkdownInline.inline("这是 *重点* 和 **加粗**")
        val kinds = spans.map { it.kind }
        assertThat(kinds).contains(MarkdownInline.Kind.ITALIC)
        assertThat(kinds).contains(MarkdownInline.Kind.BOLD)
        assertThat(spans.first { it.kind == MarkdownInline.Kind.ITALIC }.text).isEqualTo("重点")
        assertThat(spans.first { it.kind == MarkdownInline.Kind.BOLD }.text).isEqualTo("加粗")
    }

    @Test
    fun `未闭合标记原样保留不吞字符`() {
        // 内容里有半截标记时，不能把后面的字吃掉
        val spans = MarkdownInline.inline("这里有 **未闭合的粗体")
        assertThat(spans.joinToString("") { it.text }).isEqualTo("这里有 **未闭合的粗体")
    }

    @Test
    fun `列表项被识别并去掉前缀`() {
        val lines = MarkdownInline.parse("- 第一点\n- 第二点")
        assertThat(lines).hasSize(2)
        assertThat(lines.all { it.kind == MarkdownInline.LineKind.BULLET }).isTrue()
        assertThat(lines[0].spans.joinToString("") { it.text }).isEqualTo("第一点")
    }

    @Test
    fun `标题层级被识别`() {
        val lines = MarkdownInline.parse("## 核心概念")
        assertThat(lines[0].kind).isEqualTo(MarkdownInline.LineKind.HEADING)
        assertThat(lines[0].level).isEqualTo(2)
        assertThat(lines[0].spans.joinToString("") { it.text }).isEqualTo("核心概念")
    }

    @Test
    fun `空行被保留作为段落分隔`() {
        val lines = MarkdownInline.parse("第一段\n\n第二段")
        assertThat(lines).hasSize(3)
        assertThat(lines[0].kind).isEqualTo(MarkdownInline.LineKind.PARAGRAPH)
        assertThat(lines[1].kind).isEqualTo(MarkdownInline.LineKind.BLANK)
        assertThat(lines[2].kind).isEqualTo(MarkdownInline.LineKind.PARAGRAPH)
    }

    @Test
    fun `strip 去掉所有标记`() {
        val md = "**题目**：调用 `SETNX` 实现 *原子* 加锁"
        val plain = MarkdownInline.strip(md)
        assertThat(plain).doesNotContain("**")
        assertThat(plain).doesNotContain("`")
        assertThat(plain).contains("题目")
        assertThat(plain).contains("SETNX")
    }

    @Test
    fun `真实讲义片段能正确解析`() {
        // 取自真机讲义（用户截图里显示成星号的那段）
        val body = """
            **题目**（判断）：REST 资源设计的能力目标是「能用名词资源与动词方法设计 API」。

            **正确答案**：正确

            **为什么**：GET /users/123 而不是 GET /getUser?id=123。
        """.trimIndent()
        val lines = MarkdownInline.parse(body)
        // 有 5 行：题目、空行、答案、空行、为什么
        assertThat(lines.size).isEqualTo(5)
        assertThat(lines[0].spans[0].kind).isEqualTo(MarkdownInline.Kind.BOLD)
        assertThat(lines[0].spans[0].text).isEqualTo("题目")
        // 关键：整行拼接后不能残留星号
        val joined = lines.flatMap { it.spans }.joinToString("") { it.text }
        assertThat(joined).doesNotContain("**")
    }

    @Test
    fun `多组粗体在同一行`() {
        val spans = MarkdownInline.inline("**正确答案**：正确，**解析**：理由")
        val bolds = spans.filter { it.kind == MarkdownInline.Kind.BOLD }.map { it.text }
        assertThat(bolds).containsExactly("正确答案", "解析").inOrder()
    }

    @Test
    fun `空输入不崩`() {
        assertThat(MarkdownInline.parse("")).isEmpty()
        assertThat(MarkdownInline.inline("")).isEmpty()
        assertThat(MarkdownInline.strip("")).isEmpty()
        assertThat(MarkdownInline.splitBlocks("")).isEmpty()
    }

    // ---- 围栏代码块（真机上曾显示成裸露的 ``` + 一堆段落） ----

    @Test
    fun `围栏代码块被单独切出 不再当正文显示`() {
        val body = """
            先看一段代码：

            ```java
            try {
                lock.lockInterruptibly();   // 可能抛异常
            }

            ```

            看起来有 finally 很安全。
        """.trimIndent()
        val blocks = MarkdownInline.splitBlocks(body)
        assertThat(blocks).hasSize(3)
        assertThat((blocks[0] as MarkdownInline.Block.Markdown).text).isEqualTo("先看一段代码：")
        val code = blocks[1] as MarkdownInline.Block.Code
        assertThat(code.language).isEqualTo("java")
        // 代码原样保留缩进；围栏前的空行属于段落间距，末尾多余的空行不算代码
        assertThat(code.code).isEqualTo("try {\n    lock.lockInterruptibly();   // 可能抛异常\n}")
        assertThat((blocks[2] as MarkdownInline.Block.Markdown).text).isEqualTo("看起来有 finally 很安全。")
    }

    @Test
    fun `没有语言标记的围栏与没闭合的围栏`() {
        val blocks = MarkdownInline.splitBlocks("说明\n\n```\na = 1\n```\n\n```python\nb = 2")
        assertThat(blocks).hasSize(3)
        assertThat((blocks[1] as MarkdownInline.Block.Code).language).isEmpty()
        val unclosed = blocks[2] as MarkdownInline.Block.Code
        assertThat(unclosed.language).isEqualTo("python")
        assertThat(unclosed.code).isEqualTo("b = 2")
    }

    @Test
    fun `行尾或后面带一句话的反引号不是围栏`() {
        // 取自 D7.1.1.005：正文顺口提到「并成一个 ```」，后面还跟着别的段落
        val body = "两块挨得太近就并成一个 ```\n\n下一段"
        val blocks = MarkdownInline.splitBlocks(body)
        assertThat(blocks).hasSize(1)
        assertThat((blocks[0] as MarkdownInline.Block.Markdown).text).contains("```")
        // 独占一行开头、但后面跟着一句话的，也不当围栏
        val prose = MarkdownInline.splitBlocks("``` 这样写才对\n继续")
        assertThat(prose).hasSize(1)
        assertThat((prose[0] as MarkdownInline.Block.Markdown).text).startsWith("``` 这样写才对")
    }

    @Test
    fun `没有围栏的正文整段返回 段落间的空行保留`() {
        val blocks = MarkdownInline.splitBlocks("**题目**：REST\n\n**为什么**：GET")
        assertThat(blocks).hasSize(1)
        assertThat((blocks[0] as MarkdownInline.Block.Markdown).text).isEqualTo("**题目**：REST\n\n**为什么**：GET")
    }
}