package com.moyun.academy.ui.learn

import com.moyun.academy.ui.components.BackButton
import com.moyun.academy.ui.components.GlassSurface
import com.moyun.academy.ui.components.GlassTier
import com.moyun.academy.ui.components.MoyunTopBar
import com.moyun.academy.ui.components.PillButton
import com.moyun.academy.ui.theme.LocalMoyunSurfaces
import com.moyun.academy.ui.theme.MShape
import com.moyun.academy.ui.theme.MSpace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.domain.MarkdownInline
import com.moyun.academy.core.data.KpContent
import com.moyun.academy.core.data.KpContentRepository
import com.moyun.academy.core.data.KpSection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LearnUiState(
    val loading: Boolean = true,
    val content: KpContent? = null,
    /** 该知识点配的分步可视化（没有就是 null，讲义页不画那块）。 */
    val visual: com.moyun.academy.core.domain.VisualSpec? = null
)

@HiltViewModel
class LearnViewModel @Inject constructor(
    private val kpContentRepo: KpContentRepository,
    private val visualRepo: com.moyun.academy.core.data.VisualSpecRepository,
    private val prefsStore: com.moyun.academy.core.data.PrefsStore
) : ViewModel() {
    private val _ui = kotlinx.coroutines.flow.MutableStateFlow(LearnUiState())
    val ui: kotlinx.coroutines.flow.StateFlow<LearnUiState> = _ui

    /** 减少动效：开着时可视化降级为手动翻页。 */
    val reduceMotion: StateFlow<Boolean> = prefsStore.prefs
        .map { it.reduceMotion }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun load(kpId: String) {
        viewModelScope.launch {
            // 要从 35MB 的讲义库里扫出这一个知识点（IO 线程），这期间保持 loading，避免先闪「讲义编写中」
            _ui.value = LearnUiState(loading = true)
            _ui.value = LearnUiState(
                loading = false,
                content = kpContentRepo.get(kpId),
                visual = visualRepo.get(kpId)
            )
        }
    }
}

/**
 * 知识点讲义页：先读懂，再测验。
 *
 * 设计口径（对齐 hello-algo 的方式）：
 * - **是讲义不是摘要**：分节正文每节都有实质内容，配代码、要点、易错点
 * - **可导航**：节数多时顶部给目录，点一下跳到那节，不靠滚到底
 * - **诚实降级**：没写正文的知识点明确显示「讲义编写中」，不把一句能力目标当讲义
 */
@Composable
fun KnowledgeDetailScreen(
    kpId: String,
    kpTitle: String,
    onQuiz: (String, String) -> Unit,
    onBack: () -> Unit,
    vm: LearnViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsState()
    val reduceMotion by vm.reduceMotion.collectAsState()
    LaunchedEffect(kpId) { vm.load(kpId) }

    val content = ui.content
    // 有没有真讲义：sections 非空才算
    val hasLesson = (content?.sections?.isNotEmpty() == true)

    Column(Modifier.fillMaxSize()) {
        // ---- 顶栏 ----
        MoyunTopBar(title = content?.title ?: kpTitle, onBack = onBack)

        if (ui.loading) {
            // 安静的小环，不整屏转圈
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            return@Column
        }

        // 学习目标：有能力目标就用它，没有就退化成「学完能做到 X」的一句话
        val goal = content?.concept?.takeIf { it.isNotBlank() }
            ?: "完成本知识点后，你将能够：$kpTitle"

        val scrollState = rememberScrollState()
        val scope = rememberCoroutineScope()
        // 每一节在滚动内容里的顶部坐标：目录点哪节就滚到哪节（布局后由 onGloballyPositioned 写入）
        val anchors = remember(content?.sections?.size ?: 0) { FloatArray(content?.sections?.size ?: 0) }
        val topGap = with(LocalDensity.current) { 8.dp.roundToPx() }
        fun jumpToSection(index: Int) {
            val y = anchors.getOrNull(index) ?: return
            val target = (y - topGap).roundToInt().coerceIn(0, scrollState.maxValue)
            // 开着「减少动效」就直接跳到位，不做滚动动画
            scope.launch {
                if (reduceMotion) scrollState.scrollTo(target) else scrollState.animateScrollTo(target)
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
        ) {
            GlassSurface(tier = GlassTier.card) {
                Column(Modifier.padding(MSpace.lg.dp)) {
                    Text("学完能做到", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(goal, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(14.dp))

            // 分步动画：有配就画，没有就整块不出现（不留空框）
            ui.visual?.let { spec ->
                StepVisualizer(spec = spec, reduceMotion = reduceMotion)
                Spacer(Modifier.height(14.dp))
            }

            if (!hasLesson) {
                // ---- 诚实降级：没有正文就明说 ----
                GlassSurface(tier = GlassTier.card) {
                    Column(Modifier.padding(MSpace.lg.dp)) {
                        Text("讲义编写中", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "这个知识点还没有编写详尽讲义。你可以先看下面的要点，或者直接开始测验摸一摸底；" +
                                "讲义补齐后本页会自动变成完整版本。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (content?.keyPoints?.isNotEmpty() == true) {
                            Spacer(Modifier.height(12.dp))
                            Text("先用这几条顶上：", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.height(6.dp))
                            content.keyPoints.forEach { p ->
                                BulletLine(p)
                            }
                        }
                    }
                }
            } else {
                // 这里 content 一定非空（hasLesson 为 true 的前提），用局部变量避免散落的断言
                val lesson = ui.content ?: return@Column

                val sections = lesson.sections

                // 目录：节数 >= 3 才给，少了反而干扰
                if (sections.size >= 3) {
                    SectionIndex(sections) { jumpToSection(it) }
                    Spacer(Modifier.height(14.dp))
                }

                // 分节正文
                sections.forEachIndexed { i, section ->
                    SectionBlock(
                        index = i + 1,
                        section = section,
                        // 记下这一节在滚动内容里的位置，供目录跳转
                        modifier = Modifier.onGloballyPositioned { anchors[i] = it.positionInParent().y }
                    )
                    Spacer(Modifier.height(14.dp))
                }

                // 知识要点（如果内容包有）
                if (lesson.keyPoints.isNotEmpty()) {
                    GlassSurface(tier = GlassTier.card) {
                        Column(Modifier.padding(MSpace.lg.dp)) {
                            Text("一页速记", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(8.dp))
                            lesson.keyPoints.forEach { BulletLine(it) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
        }

        // ---- 底部：开始测验（固定，不随滚动跑掉）----
        Column(Modifier.padding(horizontal = MSpace.gutter.dp, vertical = MSpace.md.dp)) {
            PillButton("开始测验", onClick = { onQuiz(kpId, kpTitle) })
            Spacer(Modifier.height(4.dp))
            Text(
                "测验后会根据答题表现更新掌握度与复习排期",
                style = MaterialTheme.typography.labelSmall,
                color = LocalMoyunSurfaces.current.textTertiary,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

/**
 * 目录：点一节滚到那一节。
 *
 * 以前只列标题、点不动（注释写着「Compose 的 scrollTo 需要 LazyColumn」）；
 * 其实记下每节布局后的位置，再用 ScrollState 滚过去就够了，不必把整页改成 LazyColumn。
 */
@Composable
private fun SectionIndex(sections: List<KpSection>, onJump: (Int) -> Unit) {
    GlassSurface(tier = GlassTier.card) {
        Column(Modifier.padding(MSpace.lg.dp)) {
            Text("本节目录", style = MaterialTheme.typography.labelMedium, color = LocalMoyunSurfaces.current.textTertiary)
            Spacer(Modifier.height(6.dp))
            sections.forEachIndexed { i, s ->
                Text(
                    "${i + 1}. ${s.title.ifBlank { "第 ${i + 1} 节" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MShape.sm)
                        .clickable { onJump(i) }
                        .padding(vertical = 8.dp)
                )
            }
        }
    }
}

/** 一节讲义：标题 → 正文分段 → 代码 → 要点 → 易错。 */
@Composable
private fun SectionBlock(index: Int, section: KpSection, modifier: Modifier = Modifier) {
    GlassSurface(tier = GlassTier.card, modifier = modifier) {
        Column(Modifier.padding(MSpace.lg.dp)) {
            Text(
                "$index. ${section.title.ifBlank { "讲义" }}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))

            // 正文：走 Markdown 解析，粗体/代码/列表/标题都渲染出来。
            // 之前直接把原文塞给 Text，真机上显示成 `**题目**` 一堆星号（用户实测反馈）。
            MarkdownBody(section.body)

            // 代码块：IDE 风格（行号 + 语法着色 + 复制 + 折叠）
            section.code?.takeIf { it.isNotBlank() }?.let { code ->
                Spacer(Modifier.height(4.dp))
                com.moyun.academy.ui.components.CodeBlock(
                    code = code,
                    language = section.codeLang
                )
                Spacer(Modifier.height(10.dp))
            }

            // 要点
            if (section.tips.isNotEmpty()) {
                CalloutBlock(
                    title = "记住这一点",
                    lines = section.tips,
                    tone = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
            }

            // 易错
            if (section.pitfalls.isNotEmpty()) {
                CalloutBlock(
                    title = "常见错误",
                    lines = section.pitfalls,
                    tone = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/**
 * 提示/易错提示条。
 *
 * 旧版是整块高饱和的蓝/红容器（深色下几乎像两块色卡），正文也用容器前景色，
 * 一大段读下来很累。现在只保留一条 3dp 的侧边色条 + 同色小标题，
 * 正文用常规正文色——颜色只做「分类」，不承担大块底色。
 */
@Composable
private fun CalloutBlock(
    title: String,
    lines: List<String>,
    tone: androidx.compose.ui.graphics.Color
) {
    val s = LocalMoyunSurfaces.current
    // 行内代码底：比卡片亮一档的中性底，不再用旧的 surfaceVariant 大色块
    val chipBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val mono = FontFamily.Monospace
    val body = MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MShape.md,
        color = s.cardFill,
        border = BorderStroke(0.5.dp, s.hairline)
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(tone))
            Column(Modifier.padding(horizontal = MSpace.lg.dp, vertical = MSpace.md.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = tone
                )
                Spacer(Modifier.height(6.dp))
                lines.forEach { line ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("•", style = MaterialTheme.typography.bodySmall, color = tone)
                        Spacer(Modifier.width(8.dp))
                        // 提示与易错里的行内代码/粗体也要真渲染，否则真机上会看到一排反引号
                        Text(
                            spansToAnnotated(inlineSpans(line), mono, chipBg),
                            style = MaterialTheme.typography.bodyMedium,
                            color = body
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BulletLine(text: String) {
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val mono = FontFamily.Monospace
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("• ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Text(
            spansToAnnotated(inlineSpans(text), mono, codeBg),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

/** 单行文本（提示/易错/好处）走一遍行内 Markdown 解析，取出所有 span。 */
private fun inlineSpans(text: String): List<MarkdownInline.Span> =
    MarkdownInline.parse(text).flatMap { it.spans }
/**
 * 讲义正文渲染：把 Markdown 行内标记变成真实样式。
 *
 * 之前直接把原始字符串塞进 Text，`**题目**` 会原样显示成一堆星号——
 * 用户在真机上看到的就是这个，反馈「显示挺乱的」。
 */
@Composable
private fun MarkdownBody(body: String) {
    val blocks = remember(body) { MarkdownInline.splitBlocks(body) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownInline.Block.Markdown -> MarkdownLines(block.text)
                // 正文里 ``` 围起来的代码：以前原样显示成一行行 ```，现在和分节代码用同一个代码块
                is MarkdownInline.Block.Code -> InlineCodeBlock(block, withTopGap = index > 0)
            }
        }
    }
}

@Composable
private fun InlineCodeBlock(block: MarkdownInline.Block.Code, withTopGap: Boolean) {
    if (withTopGap) Spacer(Modifier.height(8.dp))
    com.moyun.academy.ui.components.CodeBlock(code = block.code, language = block.language)
    Spacer(Modifier.height(6.dp))
}

/** 一段不含围栏代码的正文：按行渲染。 */
@Composable
private fun MarkdownLines(text: String) {
    val lines = remember(text) { MarkdownInline.parse(text) }
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val mono = FontFamily.Monospace

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        lines.forEach { line ->
            when (line.kind) {
                MarkdownInline.LineKind.BLANK ->
                    Spacer(Modifier.height(8.dp))

                MarkdownInline.LineKind.HEADING -> {
                    Text(
                        spansToAnnotated(line.spans, mono, codeBg),
                        style = when (line.level) {
                            1 -> MaterialTheme.typography.titleLarge
                            2 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        },
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                    )
                }

                MarkdownInline.LineKind.BULLET ->
                    Row(Modifier.padding(vertical = 2.dp)) {
                        Text(
                            "• ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            spansToAnnotated(line.spans, mono, codeBg),
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 22.sp
                        )
                    }

                MarkdownInline.LineKind.PARAGRAPH ->
                    Text(
                        spansToAnnotated(line.spans, mono, codeBg),
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
            }
        }
    }
}

/** 把解析出的 span 拼成带样式的 AnnotatedString（纯函数，方便在提示块里复用）。 */
private fun spansToAnnotated(
    spans: List<MarkdownInline.Span>,
    mono: FontFamily,
    codeBg: androidx.compose.ui.graphics.Color
): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        when (span.kind) {
            MarkdownInline.Kind.BOLD ->
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(span.text) }

            MarkdownInline.Kind.ITALIC ->
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }

            MarkdownInline.Kind.CODE ->
                withStyle(SpanStyle(fontFamily = mono, background = codeBg, fontSize = 13.sp)) {
                    append(" ${span.text} ")
                }

            else -> append(span.text)
        }
    }
}
