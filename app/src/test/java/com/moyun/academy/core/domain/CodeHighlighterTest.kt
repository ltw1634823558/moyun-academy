package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 语法高亮器测试。
 *
 * 输入用的是**真机讲义里的实际代码片段**（不是编造的玩具例子）——
 * 高亮器上线后要面对的正是这些内容，测它们才有意义。
 */
class CodeHighlighterTest {

    private fun kinds(tokens: List<CodeHighlighter.Token>) = tokens.map { it.kind }
    private fun texts(tokens: List<CodeHighlighter.Token>) = tokens.map { it.text }

    @Test
    fun `JS 关键字与字符串被识别`() {
        val code = """const x = "hello"; if (x) { return 1; }"""
        val tokens = CodeHighlighter.highlight(code, "javascript")
        val kws = tokens.filter { it.kind == CodeHighlighter.TokenKind.KEYWORD }.map { it.text }
        assertThat(kws).containsAtLeast("const", "if", "return")

        val strings = tokens.filter { it.kind == CodeHighlighter.TokenKind.STRING }.map { it.text }
        assertThat(strings).containsExactly("\"hello\"")

        val numbers = tokens.filter { it.kind == CodeHighlighter.TokenKind.NUMBER }.map { it.text }
        assertThat(numbers).contains("1")
    }

    @Test
    fun `字符串里的关键字不被误判`() {
        // 这是最容易出错的地方：把 "if" 里的 if 标成关键字会误导学习者
        val code = """const s = "if (x) return"; """
        val tokens = CodeHighlighter.highlight(code, "js")
        val keywords = tokens.filter { it.kind == CodeHighlighter.TokenKind.KEYWORD }.map { it.text }
        // 只有一个 const 是真关键字；字符串整体是 STRING
        assertThat(keywords).containsExactly("const")
        val str = tokens.first { it.kind == CodeHighlighter.TokenKind.STRING }
        assertThat(str.text).isEqualTo("\"if (x) return\"")
    }

    @Test
    fun `多行块注释跨行保持为单个 token`() {
        val code = """
            /* 这是
               多行注释 */
            const a = 1;
        """.trimIndent()
        val tokens = CodeHighlighter.highlight(code, "javascript")
        val comments = tokens.filter { it.kind == CodeHighlighter.TokenKind.COMMENT }
        assertThat(comments).hasSize(1)
        assertThat(comments[0].text).contains("多行注释")
        // 注释后的代码仍被正常识别
        assertThat(tokens.filter { it.kind == CodeHighlighter.TokenKind.KEYWORD }.map { it.text })
            .contains("const")
    }

    @Test
    fun `行注释到行尾结束`() {
        val code = "const a = 1; // 说明文字\nconst b = 2;"
        val tokens = CodeHighlighter.highlight(code, "javascript")
        val comments = tokens.filter { it.kind == CodeHighlighter.TokenKind.COMMENT }
        assertThat(comments).hasSize(1)
        assertThat(comments[0].text).isEqualTo("// 说明文字")
        // 第二行的 const 没被注释吞掉
        assertThat(tokens.count { it.text == "const" }).isEqualTo(2)
    }

    @Test
    fun `Python 的注释用井号且缩进保留`() {
        val code = """
            def solve(nums):
                # 计算前缀和
                total = 0
                return total
        """.trimIndent()
        val tokens = CodeHighlighter.highlight(code, "python")
        val keywords = tokens.filter { it.kind == CodeHighlighter.TokenKind.KEYWORD }.map { it.text }
        assertThat(keywords).containsAtLeast("def", "return")
        val comments = tokens.filter { it.kind == CodeHighlighter.TokenKind.COMMENT }
        assertThat(comments.map { it.text }).containsExactly("# 计算前缀和")
        // 结论：Python 里 `#` 是注释，JS 里 `#` 不是——语言族要分开
        val jsTokens = CodeHighlighter.highlight("# not a comment", "javascript")
        assertThat(jsTokens.none { it.kind == CodeHighlighter.TokenKind.COMMENT }).isTrue()
    }

    @Test
    fun `函数名与类型名被区分`() {
        val code = "function twoSum(nums) { return new Map(); }"
        val tokens = CodeHighlighter.highlight(code, "js")
        val funcs = tokens.filter { it.kind == CodeHighlighter.TokenKind.FUNCTION }.map { it.text }
        assertThat(funcs).containsAtLeast("twoSum", "Map")
        val types = tokens.filter { it.kind == CodeHighlighter.TokenKind.TYPE }.map { it.text }
        // 首字母大写又没跟括号 → 类型名
        assertThat(types).isEmpty()
    }

    @Test
    fun `SQL 关键字不区分大小写`() {
        val upper = CodeHighlighter.highlight("SELECT id FROM users", "sql")
        val lower = CodeHighlighter.highlight("select id from users", "sql")
        assertThat(upper.filter { it.kind == CodeHighlighter.TokenKind.KEYWORD }).hasSize(3)
        assertThat(lower.filter { it.kind == CodeHighlighter.TokenKind.KEYWORD }).hasSize(3)
    }

    @Test
    fun `未知语言降级为纯文本而不错高亮`() {
        val code = "这是中文说明 if 不是关键字"
        val tokens = CodeHighlighter.highlight(code, "brainfuck")
        assertThat(tokens).hasSize(1)
        assertThat(tokens[0].kind).isEqualTo(CodeHighlighter.TokenKind.PLAIN)
        assertThat(tokens[0].text).isEqualTo(code)
    }

    @Test
    fun `空语言也降级纯文本`() {
        val tokens = CodeHighlighter.highlight("const a = 1", "")
        assertThat(tokens.single().kind).isEqualTo(CodeHighlighter.TokenKind.PLAIN)
    }

    @Test
    fun `按行拆分跨行 token 到各行`() {
        val code = "/* 第一行\n第二行 */\nconst a = 1;"
        val tokens = CodeHighlighter.highlight(code, "js")
        val lines = CodeHighlighter.toLines(tokens)
        // 行数必须是 3（块注释跨两行，不能被并成一行）
        assertThat(lines).hasSize(3)
        // 第一行与第二行都是注释
        assertThat(lines[0].all { it.kind == CodeHighlighter.TokenKind.COMMENT }).isTrue()
        assertThat(lines[1].all { it.kind == CodeHighlighter.TokenKind.COMMENT }).isTrue()
    }

    @Test
    fun `猜语言能识别真实讲义代码`() {
        // 真机讲义里的代码样本（未标语言的那些）
        assertThat(CodeHighlighter.guessLanguage("function twoSum(nums, target) {\n  const seen = new Map();\n}"))
            .isEqualTo("javascript")
        assertThat(CodeHighlighter.guessLanguage("def solve(nums):\n    total = 0\n    return total"))
            .isEqualTo("python")
        assertThat(CodeHighlighter.guessLanguage("SELECT id FROM users WHERE age > 18"))
            .isEqualTo("sql")
        assertThat(CodeHighlighter.guessLanguage("func main() {\n  x := 1\n}"))
            .isEqualTo("go")
        assertThat(CodeHighlighter.guessLanguage("public static void main(String[] args) {}"))
            .isEqualTo("java")
    }

    @Test
    fun `片段代码靠结构特征识别为 C 系`() {
        // 真机讲义里的实际片段（D3.7.3.001）：没有 function/def 这类标志词
        assertThat(CodeHighlighter.guessLanguage("double[] myList;         // 首选的方法"))
            .isEqualTo("java")
        assertThat(CodeHighlighter.guessLanguage("dataType[] arrayRefVar;"))
            .isEqualTo("java")
        assertThat(CodeHighlighter.guessLanguage("double[] myList = new double[size];"))
            .isEqualTo("java")
    }

    @Test
    fun `猜不出语言时返回空串而不是瞎猜`() {
        assertThat(CodeHighlighter.guessLanguage("这是一段自然语言说明")).isEmpty()
        assertThat(CodeHighlighter.guessLanguage("")).isEmpty()
    }

    @Test
    fun `未闭合字符串不会崩溃`() {
        // 内容包里的代码可能有截断，渲染层不能因此崩
        val tokens = CodeHighlighter.highlight("const s = \"未闭合", "js")
        assertThat(tokens).isNotEmpty()
        assertThat(tokens.any { it.kind == CodeHighlighter.TokenKind.STRING }).isTrue()
    }

    @Test
    fun `拼接所有token能还原原文`() {
        // 高亮只做着色，绝不能丢字符——这是内容正确性的底线
        val code = """
            async function getPlay(video, qn) {
              await this.ensureSession();
              if (video.cid <= 0) { throw new Error('缺少视频 cid'); }
              const params = new Map();
              return params;
            }
        """.trimIndent()
        val tokens = CodeHighlighter.highlight(code, "typescript")
        assertThat(texts(tokens).joinToString("")).isEqualTo(code)
    }
}