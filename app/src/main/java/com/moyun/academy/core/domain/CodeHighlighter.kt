package com.moyun.academy.core.domain

/**
 * 轻量语法高亮器（纯函数，可 JVM 单测）。
 *
 * 为什么自己写而不是引依赖：项目要求离线、无第三方 UI 库；而讲义里的代码
 * 是教学片段（几十行），不需要编译级精度——**词法着色**就够。引一个
 * 完整的 highlighter 会带来几百 KB 资源和一堆用不到的能力。
 *
 * 设计要点：
 * 1. **按 Token 切，不按行切**：多行注释、多行字符串要能跨行保持状态，
 *    否则块注释被换行拆成两段后、闭合符号会被误判成运算符。
 * 2. **未知语言降级为纯文本**：不高亮总比错高亮好——把字符串里的 `if`
 *    标成关键字会误导学习者。
 * 3. **输出是带类型标记的片段序列**，渲染层自己决定每种类型用什么颜色，
 *    高亮器不关心主题。
 */
object CodeHighlighter {

    /** Token 类型。渲染层据此上色。 */
    enum class TokenKind {
        PLAIN,      // 普通代码
        KEYWORD,    // 关键字
        STRING,     // 字符串字面量
        COMMENT,    // 注释
        NUMBER,     // 数字
        FUNCTION,   // 函数名（identifier 后跟 `(`）
        TYPE,       // 类型名（首字母大写的标识符）
        PUNCTUATION // 括号、分号等
    }

    data class Token(val text: String, val kind: TokenKind)

    /** 支持的语言标识（规范化后的）。 */
    private val JS_LIKE = setOf("javascript", "js", "typescript", "ts", "java", "kotlin", "kt", "c", "cpp", "c++", "go", "rust", "swift", "c#", "csharp", "php", "scala", "dart")
    private val PYTHON_LIKE = setOf("python", "py", "ruby", "shell", "bash", "sh", "yaml", "yml")
    private val SQL_LIKE = setOf("sql", "mysql", "postgresql", "sqlite")

    /** 各语言关键字。合并成一张表 + 语言过滤，避免维护多套词表。 */
    private val KEYWORDS = mapOf(
        "js" to setOf(
            "async", "await", "break", "case", "catch", "class", "const", "continue",
            "default", "delete", "do", "else", "export", "extends", "finally", "for",
            "function", "if", "import", "in", "instanceof", "let", "new", "of", "return",
            "static", "super", "switch", "this", "throw", "try", "typeof", "var", "void",
            "while", "yield", "true", "false", "null", "undefined", "interface", "type",
            "enum", "implements", "public", "private", "protected", "readonly", "as"
        ),
        "python" to setOf(
            "and", "as", "assert", "async", "await", "break", "class", "continue", "def",
            "del", "elif", "else", "except", "finally", "for", "from", "global", "if",
            "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise",
            "return", "try", "while", "with", "yield", "True", "False", "None", "self"
        ),
        "java" to setOf(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char",
            "class", "const", "continue", "default", "do", "double", "else", "enum",
            "extends", "final", "finally", "float", "for", "if", "implements", "import",
            "instanceof", "int", "interface", "long", "native", "new", "package",
            "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient",
            "try", "void", "volatile", "while", "true", "false", "null", "record", "var"
        ),
        "go" to setOf(
            "break", "case", "chan", "const", "continue", "default", "defer", "else",
            "fallthrough", "for", "func", "go", "goto", "if", "import", "interface",
            "map", "package", "range", "return", "select", "struct", "switch", "type",
            "var", "nil", "true", "false"
        ),
        "sql" to setOf(
            "select", "from", "where", "insert", "into", "values", "update", "set",
            "delete", "create", "table", "alter", "drop", "index", "join", "left",
            "right", "inner", "outer", "on", "group", "by", "order", "having", "limit",
            "offset", "distinct", "as", "and", "or", "not", "null", "is", "in", "like",
            "between", "union", "all", "case", "when", "then", "else", "end", "primary",
            "key", "foreign", "references", "default", "unique", "exists", "count", "sum",
            "avg", "max", "min", "id", "int", "varchar", "text", "date", "datetime",
            "boolean", "decimal", "float", "char", "desc", "asc", "if", "replace",
            "view", "trigger", "procedure", "grant", "revoke", "commit", "rollback",
            "transaction", "begin", "add", "column", "constraint", "check", "auto_increment",
            "engine", "charset", "collate", "using", "natural", "cross", "full", "any",
            "some", "cast", "convert", "coalesce", "ifnull", "nullif", "substring", "trim",
            "upper", "lower", "length", "now", "current_date", "current_timestamp"
        )
    )

    /**
     * 高亮入口。
     *
     * @param code 源码
     * @param lang 语言标识（可空/未知 → 降级为纯文本）
     */
    fun highlight(code: String, lang: String = ""): List<Token> {
        val family = familyOf(lang)
        if (family == null) return listOf(Token(code, TokenKind.PLAIN))
        return Lexer(code, family).run()
    }

    /** 把语言标识归一化成词表族；返回 null 表示不支持（调用方降级纯文本）。 */
    fun familyOf(lang: String): String? {
        val l = lang.trim().lowercase()
        return when {
            l in JS_LIKE -> if (l.startsWith("python")) "python" else "js"
            l in PYTHON_LIKE -> "python"
            l in SQL_LIKE -> "sql"
            l == "go" -> "go"
            l in setOf("java", "kotlin", "kt") -> "java"
            else -> null
        }
    }

    /** 从代码内容猜语言：数据里 294/313 没标语言，只能靠特征推断。 */
    fun guessLanguage(code: String): String {
        val s = code.trim()
        if (s.isEmpty()) return ""
        // SQL：全大写关键字 + SELECT/FROM 开头的典型结构
        if (Regex("(?i)\\b(select|insert\\s+into|update\\s+\\w+\\s+set|create\\s+table)\\b").containsMatchIn(s)) return "sql"
        // Python：def/elif/self + 缩进块，没有分号结尾
        if (Regex("^\\s*(def|class)\\s+\\w+.*:", RegexOption.MULTILINE).containsMatchIn(s) ||
            Regex("\\b(elif|self\\.|print\\()").containsMatchIn(s)
        ) return "python"
        // Go：func/package + :=
        if (Regex("\\bfunc\\s+\\w+\\(").containsMatchIn(s) || ":=" in s) return "go"
        // Java/Kotlin：public static void / fun xxx(
        if (Regex("\\b(public|private)\\s+(static\\s+)?(void|int|String|class)\\b").containsMatchIn(s) ||
            Regex("\\bfun\\s+\\w+\\(").containsMatchIn(s)
        ) return "java"
        // 兜底 JS：const/let/function/=> 任一命中，或花括号语句
        if (Regex("\\b(const|let|var|function|=>|async|await)\\b").containsMatchIn(s)) return "javascript"
        // ---- 结构特征推断：片段代码没有 function/def 这类标志词，只能看形态 ----
        // Java/C 系：Type[] name / new Type[...] / public class
        val javaShape = Regex("""new\s+[A-Z]\w*\s*\[""").containsMatchIn(s) ||
            Regex("""\b(int|double|float|long|char|boolean|short|byte|String)\s*(\[\s*\])?\s+\w+""").containsMatchIn(s) ||
            Regex("""\w+\[\]\s+\w+""").containsMatchIn(s) ||
            Regex("""\b(public|private|protected)\s+(class|interface|enum)\b""").containsMatchIn(s)
        if (javaShape) return "java"

        // 以分号结尾且含赋值 → C 系片段（关键字表与 JS 接近，共用 js 族着色）
        if (s.lines().any { it.trimEnd().endsWith(";") } && Regex("""\w+\s*=\s*""").containsMatchIn(s)) {
            return "java"
        }

        return ""
    }

    /** 词法扫描器。状态跨行维护（字符串、块注释）。 */
    private class Lexer(private val src: String, private val family: String) {
        private val out = mutableListOf<Token>()
        private var i = 0

        private val keywords: Set<String> = when (family) {
            "python" -> KEYWORDS.getValue("python")
            "sql" -> KEYWORDS.getValue("sql")
            "go" -> KEYWORDS.getValue("go")
            "java" -> KEYWORDS.getValue("java")
            else -> KEYWORDS.getValue("js")
        }

        // SQL 关键字不区分大小写，其它语言区分
        private val caseInsensitive = family == "sql"

        fun run(): List<Token> {
            val buf = StringBuilder()

            fun flush() {
                if (buf.isNotEmpty()) {
                    out += Token(buf.toString(), TokenKind.PLAIN)
                    buf.clear()
                }
            }

            while (i < src.length) {
                val c = src[i]

                // ---- 块注释 /* ... */ ----
                if (c == '/' && i + 1 < src.length && src[i + 1] == '*') {
                    flush()
                    val start = i
                    i += 2
                    while (i + 1 < src.length && !(src[i] == '*' && src[i + 1] == '/')) i++
                    i = (i + 2).coerceAtMost(src.length)
                    out += Token(src.substring(start, i), TokenKind.COMMENT)
                    continue
                }

                // ---- 行注释 // 或 # ----
                val lineCommentStart = (c == '/' && i + 1 < src.length && src[i + 1] == '/') ||
                    (c == '#' && family == "python") ||
                    (c == '-' && i + 1 < src.length && src[i + 1] == '-' && family == "sql")
                if (lineCommentStart) {
                    flush()
                    val start = i
                    while (i < src.length && src[i] != '\n') i++
                    out += Token(src.substring(start, i), TokenKind.COMMENT)
                    continue
                }

                // ---- 字符串（单/双/反引号，支持转义与多行）----
                if (c == '"' || c == '\'' || (c == '`' && family != "sql")) {
                    flush()
                    val start = i
                    val quote = c
                    i++
                    while (i < src.length) {
                        if (src[i] == '\\' && i + 1 < src.length) {
                            i += 2
                            continue
                        }
                        if (src[i] == quote) {
                            i++
                            break
                        }
                        i++
                    }
                    out += Token(src.substring(start.coerceAtMost(src.length), i.coerceAtMost(src.length)), TokenKind.STRING)
                    continue
                }

                // ---- 数字 ----
                if (c.isDigit()) {
                    flush()
                    val start = i
                    while (i < src.length && (src[i].isDigit() || src[i] == '.' || src[i] == '_' ||
                            src[i] == 'x' || src[i] == 'X' ||
                            (src[i] in 'a'..'f') || (src[i] in 'A'..'F' && family == "sql"))
                    ) i++
                    out += Token(src.substring(start, i), TokenKind.NUMBER)
                    continue
                }

                // ---- 标识符 / 关键字 ----
                if (c.isLetter() || c == '_' || c == '$') {
                    flush()
                    val start = i
                    while (i < src.length && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '$')) i++
                    val word = src.substring(start, i)
                    val isKeyword = if (caseInsensitive) {
                        keywords.any { it.equals(word, ignoreCase = true) }
                    } else {
                        word in keywords
                    }
                    val kind = when {
                        isKeyword -> TokenKind.KEYWORD
                        // 后跟 `(` → 函数调用
                        i < src.length && src[i] == '(' -> TokenKind.FUNCTION
                        // 首字母大写 → 类型/类名（排除全大写常量）
                        word.first().isUpperCase() && word.any { it.isLowerCase() } -> TokenKind.TYPE
                        else -> TokenKind.PLAIN
                    }
                    // 合并回普通文本，减少 token 碎片（渲染时同色相邻可合并）
                    if (kind == TokenKind.PLAIN) buf.append(word) else {
                        out += Token(word, kind)
                    }
                    continue
                }

                // ---- 标点 ----
                if (c in "(){}[];,.<>+-*/%=!&|?:^~@") {
                    flush()
                    out += Token(c.toString(), TokenKind.PUNCTUATION)
                    i++
                    continue
                }

                buf.append(c)
                i++
            }
            flush()

            // 合并相邻同类型 token，减少渲染节点数
            return merge(out)
        }

        private fun merge(tokens: List<Token>): List<Token> {
            if (tokens.isEmpty()) return tokens
            val merged = mutableListOf<Token>()
            for (t in tokens) {
                val last = merged.lastOrNull()
                if (last != null && last.kind == t.kind && t.kind == TokenKind.PLAIN) {
                    merged[merged.lastIndex] = Token(last.text + t.text, last.kind)
                } else {
                    merged += t
                }
            }
            return merged
        }
    }

    /** 按行拆 token（渲染要行号，跨行 token 要拆到各行）。 */
    fun toLines(tokens: List<Token>): List<List<Token>> {
        val lines = mutableListOf<MutableList<Token>>(mutableListOf())
        for (t in tokens) {
            val parts = t.text.split("\n")
            parts.forEachIndexed { idx, part ->
                if (idx > 0) lines.add(mutableListOf())
                if (part.isNotEmpty()) lines.last().add(Token(part, t.kind))
            }
        }
        return lines
    }
}