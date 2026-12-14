package com.moyun.academy.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moyun.academy.core.domain.CodeHighlighter
import com.moyun.academy.ui.theme.MShape
import kotlinx.coroutines.delay

/**
 * IDE 风格的代码块。
 *
 * 视觉参照常见的文档代码卡：
 * ```
 * ┌──────────────────────────────────────┐
 * │ ts                          [复制]   │  ← 头部：语言标签 + 复制
 * ├────┬─────────────────────────────────┤
 * │  1 │ // 注释                          │  ← 左侧行号栏，右侧代码（可横向滚）
 * │  2 │ async getPlay(...) {             │
 * │ 19 │ }                                │
 * ├────┴─────────────────────────────────┤
 * │              收起 ∨                   │  ← 超长时折叠
 * └──────────────────────────────────────┘
 * ```
 *
 * 为什么行号栏与代码分两个 Column 而不是一个 Text：代码要能横向滚动而行号不动，
 * 一个 Text 里塞行号会跟着一起滚走。
 *
 * 配色是固定的深色主题（不跟随应用浅色主题）——代码块在深底上对比度才够，
 * 浅色底上做语法着色很难保证每类 token 都清晰可读。
 */
@Composable
fun CodeBlock(
    code: String,
    modifier: Modifier = Modifier,
    language: String = "",
    /** 超过这个行数默认折叠 */
    collapseAfter: Int = 24
) {
    if (code.isBlank()) return

    val clipboard = LocalClipboardManager.current
    // 数据里大半代码没标语言，只能靠内容猜；猜不出就当纯文本（不错高亮）
    val lang = remember(code, language) {
        language.ifBlank { CodeHighlighter.guessLanguage(code) }
    }
    val lines = remember(code, lang) {
        CodeHighlighter.toLines(CodeHighlighter.highlight(code, lang))
    }

    var expanded by remember(code) { mutableStateOf(false) }
    var copied by remember(code) { mutableStateOf(false) }

    // 复制反馈：2 秒后复位，避免一直显示「已复制」
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val lineCount = lines.size
    val needCollapse = lineCount > collapseAfter
    val shown = if (needCollapse && !expanded) lines.take(collapseAfter) else lines
    // 行号宽度按最大行号位数算，避免 9 行和 100 行混用时对不齐
    val gutterWidth = (lineCount.toString().length * 9 + 14).dp

    // 固定深色代码卡（不跟随浅色主题）：像 dsh-Go 的终端卡，代码在深底上对比度才够。
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MShape.md,
        color = CodeTheme.Background,
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f))
    ) {
        Column {
            // ---- 头部 ----
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(CodeTheme.Header)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    lang.ifBlank { "code" },
                    color = CodeTheme.Muted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = null,
                        tint = CodeTheme.Muted,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (copied) "已复制" else "复制",
                        color = CodeTheme.Muted,
                        fontSize = 12.sp
                    )
                }
            }

            // ---- 代码区（行号栏 + 可横向滚动的代码）----
            Row(Modifier.fillMaxWidth()) {
                // 行号
                Column(
                    Modifier
                        .width(gutterWidth)
                        .background(CodeTheme.Header.copy(alpha = 0.5f))
                        .padding(vertical = 10.dp)
                ) {
                    shown.indices.forEach { i ->
                        Text(
                        "${i + 1}",
                        color = CodeTheme.LineNumber,
                        style = GutterTextStyle,
                        modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 6.dp)
                        )
                    }
                }

                // 代码
                Column(
                    Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    shown.forEach { lineTokens ->
                        if (lineTokens.isEmpty()) {
                            // 空行也要占一行高度，否则行号与内容错位
                            Text(" ", style = CodeTextStyle)
                        } else {
                            Text(
                                buildAnnotatedString {
                                    lineTokens.forEach { tok ->
                                        withStyle(kindStyle(tok.kind)) { append(tok.text) }
                                    }
                                },
                                style = CodeTextStyle,
                                color = CodeTheme.Plain,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // ---- 折叠条 ----
            if (needCollapse) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(CodeTheme.Header.copy(alpha = 0.5f))
                        .clickableNoRipple { expanded = !expanded }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (expanded) "收起" else "展开其余 ${lineCount - collapseAfter} 行",
                        color = CodeTheme.Muted,
                        fontSize = 12.sp
                    )
                    Icon(
                        if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = CodeTheme.Muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/** 无涟漪点击：深色底上默认 ripple 会泛白，视觉上像闪了一下。 */
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(
        interactionSource = MutableInteractionSource(),
        indication = null,
        onClick = onClick
    )

/**
 * 代码行的行高设置：行号 / 代码 / 空行三处必须用**同一套**，否则行号会逐行错位。
 *
 * 以前只有代码行写了 `lineHeight = 18.sp`，行号（11sp）与空行各按自己的字号和字体度量算高度，
 * 每遇到一个空行就差一点，几十行下来行号已经对不上代码。
 * - 固定 18sp 行高 + 居中：每行占的高度与字体回退（中文、符号落到别的字体）无关；
 * - Trim.None：首行和末行也保留完整行高，与上下 10dp 内边距对齐；
 * - includeFontPadding = false：不再额外塞进字体自身的上下留白。
 */
private val CodeLineHeight = 18.sp
private val CodeLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)
private val CodePlatformStyle = PlatformTextStyle(includeFontPadding = false)
private val GutterTextStyle = TextStyle(
    fontSize = 11.sp,
    fontFamily = FontFamily.Monospace,
    textAlign = TextAlign.End,
    lineHeight = CodeLineHeight,
    lineHeightStyle = CodeLineHeightStyle,
    platformStyle = CodePlatformStyle
)
private val CodeTextStyle = TextStyle(
    fontSize = 12.sp,
    fontFamily = FontFamily.Monospace,
    lineHeight = CodeLineHeight,
    lineHeightStyle = CodeLineHeightStyle,
    platformStyle = CodePlatformStyle
)

/** token 类型 → 文字样式。颜色与主题无关，固定深色配色。 */
private fun kindStyle(kind: CodeHighlighter.TokenKind): SpanStyle = when (kind) {
    CodeHighlighter.TokenKind.KEYWORD -> SpanStyle(color = CodeTheme.Keyword, fontWeight = FontWeight.Medium)
    CodeHighlighter.TokenKind.STRING -> SpanStyle(color = CodeTheme.String)
    CodeHighlighter.TokenKind.COMMENT -> SpanStyle(color = CodeTheme.Comment)
    CodeHighlighter.TokenKind.NUMBER -> SpanStyle(color = CodeTheme.Number)
    CodeHighlighter.TokenKind.FUNCTION -> SpanStyle(color = CodeTheme.Function)
    CodeHighlighter.TokenKind.TYPE -> SpanStyle(color = CodeTheme.Type)
    CodeHighlighter.TokenKind.PUNCTUATION -> SpanStyle(color = CodeTheme.Punctuation)
    CodeHighlighter.TokenKind.PLAIN -> SpanStyle(color = CodeTheme.Plain)
}

/**
 * 代码块配色（深色，参考主流 IDE 的暗色主题）。
 *
 * 不放进 MaterialTheme：代码块的对比度需求和普通界面不同，
 * 跟随应用主题会导致浅色主题下注释几乎看不见。
 */
private object CodeTheme {
    val Background = Color(0xFF1E2229)
    val Header = Color(0xFF2A2F38)
    val Plain = Color(0xFFD6DCE4)
    val Muted = Color(0xFF9AA5B4)
    val LineNumber = Color(0xFF5C6675)
    val Keyword = Color(0xFFC792EA)   // 紫：关键字
    val String = Color(0xFFA9D98A)    // 绿：字符串
    val Comment = Color(0xFF6B7A8F)   // 灰蓝：注释
    val Number = Color(0xFFE5A96B)    // 橙：数字
    val Function = Color(0xFF82AAFF)  // 蓝：函数名
    val Type = Color(0xFFFFCB6B)      // 黄：类型
    val Punctuation = Color(0xFFA8B2C1)
}
