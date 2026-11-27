package com.moyun.academy.core.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 模型产出的题目（解析后的中间结构）。
 *
 * P33：从「只会 C1 单选」扩展为按题型生成。保留 [correctIndex] 是兼容 P2 起的
 * 调用与测试；[correctIndexes] 承载 C2 多选，[reference] 承载 C4/C7/C8/C9 的参考答案文本。
 * 真正用于入库的下标以 [effectiveIndexes] 为准，避免两个字段各说各话。
 */
data class GeneratedQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
    val difficulty: Int,
    val type: String = "C1",
    val reference: String = "",
    val correctIndexes: List<Int> = emptyList(),
    val codeTests: List<GeneratedCodeTest> = emptyList()
) {
    val effectiveIndexes: List<Int>
        get() = correctIndexes.ifEmpty { if (correctIndex >= 0) listOf(correctIndex) else emptyList() }
}

/** C7/C8 的机器可校验用例：args/expect 保留 JSON 文本，离线闸门可直接解析。 */
@Serializable
data class GeneratedCodeTest(
    val args: String = "[]",
    val expect: String = "null"
)

/** 主观题判定结果。 */
data class JudgeVerdict(val correct: Boolean, val score: Double, val reason: String)

@Serializable
internal data class GeneratedQuestionsDto(val questions: List<GeneratedQuestionDto> = emptyList())

@Serializable
internal data class GeneratedQuestionDto(
    val question: String = "",
    val options: List<String> = emptyList(),
    @SerialName("correct_index") val correctIndex: Int = -1,
    @SerialName("correct_indexes") val correctIndexes: List<Int> = emptyList(),
    val type: String = "C1",
    val reference: String = "",
    val explanation: String = "",
    val difficulty: Int = 3,
    @SerialName("test_cases") val codeTests: List<GeneratedCodeTest> = emptyList()
)

@Serializable
internal data class JudgeVerdictDto(
    val correct: Boolean = false,
    val score: Double = 0.0,
    val reason: String = ""
)

/**
 * 解析模型输出（P2-8 / P33）。
 * 现实里模型常把 JSON 包在 ```json ... ``` 或前后加一句话，因此先抽取最外层 {...} 再解析。
 */
object AiOutputParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }

    fun parseQuestions(text: String): Result<List<GeneratedQuestion>> = runCatching {
        val raw = extractJsonObject(text) ?: error("输出中找不到 JSON 对象")
        val dto = json.decodeFromString(GeneratedQuestionsDto.serializer(), raw)
        dto.questions.map {
            GeneratedQuestion(
                question = it.question.trim(),
                options = it.options.map { o -> o.trim() },
                correctIndex = it.correctIndex,
                correctIndexes = it.correctIndexes,
                type = it.type.trim().ifEmpty { "C1" }.uppercase(),
                reference = it.reference.trim(),
                explanation = it.explanation.trim(),
                difficulty = it.difficulty,
                codeTests = it.codeTests
            )
        }
    }

    fun parseVerdict(text: String): Result<JudgeVerdict> = runCatching {
        val raw = extractJsonObject(text) ?: error("输出中找不到 JSON 对象")
        val dto = json.decodeFromString(JudgeVerdictDto.serializer(), raw)
        JudgeVerdict(dto.correct, dto.score.coerceIn(0.0, 1.0), dto.reason.trim())
    }
}

/**
 * 内容质量闸门（P2-9 / P33）：按设计 13.3 的五步依次收口。
 *
 *  ① 结构校验：按题型检查字段（C1 4 选项 1 正确 / C2 多选 2–3 正确 / C3 2 选项 / 文本类参考答案）；
 *  ② 去重：字符二元组相似度，批次内也去重；
 *  ③ 来源锚定：题干或解析至少命中 KP.statement 的一个词元，否则**标记待人工**而非谎报通过；
 *  ④ 代码题自检：C7/C8 必须有 JSON 用例；真实运行由离线闸门 `tools/verify-code-cards.mjs` 承担，
 *     App 内不做运行时判题，未验证的一律标记待人工；
 *  ⑤ 人工抽检：草稿逐条发布，闸门只给标记，不替人做事实判断。
 *
 * 全部为纯函数；规则保守——宁可少收录，也不让坏题进复习队列。
 */
object QuestionQualityGate {

    data class Rejected(val question: GeneratedQuestion, val reason: String)
    data class Outcome(
        val accepted: List<GeneratedQuestion>,
        val rejected: List<Rejected>,
        /** key=题干，value=需要人工核对的原因（不阻断入库，但发布页必须展示） */
        val warnings: Map<String, List<String>> = emptyMap()
    ) {
        val needsReviewCount: Int get() = warnings.values.count { it.isNotEmpty() }
    }

    private const val MIN_QUESTION_LEN = 8
    private const val MIN_EXPLANATION_LEN = 12
    private const val MAX_SIMILARITY = 0.85f
    private const val MIN_REFERENCE_LEN = 4

    /** 支持生成的题型：C1/C2/C3/C4/C7/C8/C9。C5/C6/C10 结构复杂，走人工内容管线。 */
    val SUPPORTED_TYPES = listOf("C1", "C2", "C3", "C4", "C7", "C8", "C9")
    private val TEXT_TYPES = setOf("C4", "C7", "C8", "C9")

    fun normalize(text: String): String =
        text.lowercase().replace(Regex("[\\s\\p{Punct}，。、；：？！“”‘’（）《》【】]"), "")

    /** 字符二元组 Jaccard / 包含度，见 P2 原注释。 */
    fun similarity(a: String, b: String): Float {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0f
        if (na == nb) return 1f

        fun bigrams(s: String): Set<String> =
            if (s.length < 2) setOf(s) else (0..s.length - 2).map { s.substring(it, it + 2) }.toSet()

        val sa = bigrams(na)
        val sb = bigrams(nb)
        val inter = sa.intersect(sb).size
        if (inter == 0) return 0f
        val jaccard = inter.toFloat() / sa.union(sb).size
        val minSize = minOf(sa.size, sb.size)
        val containment = if (minSize >= 8) inter.toFloat() / minSize else 0f
        return maxOf(jaccard, containment)
    }

    /** ①+②：硬失败条件，命中即拒绝入库。 */
    fun rejectReason(
        candidate: GeneratedQuestion,
        existingQuestions: List<String>,
        sourceStatement: String = ""
    ): String? {
        if (candidate.type !in SUPPORTED_TYPES) return "不支持的题型（${candidate.type}）"
        if (candidate.question.length < MIN_QUESTION_LEN) return "题干过短"
        if (candidate.explanation.length < MIN_EXPLANATION_LEN) return "解析过短"
        if (candidate.difficulty !in 1..5) return "难度越界（${candidate.difficulty}）"

        val indexes = candidate.effectiveIndexes
        when (candidate.type) {
            "C1", "C2" -> {
                if (candidate.options.size != 4) return "选项数不是 4（实际 ${candidate.options.size}）"
                if (candidate.options.any { it.isBlank() }) return "存在空选项"
                if (candidate.options.map { normalize(it) }.toSet().size != 4) return "选项重复"
                if (indexes.isEmpty() || indexes.any { it !in 0..3 }) return "正确项下标越界（$indexes）"
                if (indexes.toSet().size != indexes.size) return "正确项重复"
                if (candidate.type == "C1" && indexes.size != 1) return "单选题正确项必须恰好 1 个（实际 ${indexes.size}）"
                if (candidate.type == "C2" && indexes.size !in 2..3) return "多选题正确项须为 2–3 个（实际 ${indexes.size}）"
            }
            "C3" -> {
                if (candidate.options.size != 2) return "判断题选项数不是 2（实际 ${candidate.options.size}）"
                if (indexes.size != 1 || indexes.first() !in 0..1) return "判断题正确项下标须为 0 或 1（$indexes）"
            }
            else -> {
                if (candidate.reference.length < MIN_REFERENCE_LEN) return "参考答案过短（${candidate.type}）"
            }
        }

        // ④ 代码题用例结构：不做「运行过」的假陈述，只校验有可解析的 JSON 用例
        if (candidate.type in setOf("C7", "C8")) {
            if (candidate.codeTests.isEmpty()) return "代码题缺少 test_cases"
            if (candidate.codeTests.any { runCatching { Json.parseToJsonElement(it.args) }.isFailure }) return "测试用例 args 不是合法 JSON"
            if (candidate.codeTests.any { runCatching { Json.parseToJsonElement(it.expect) }.isFailure }) return "测试用例 expect 不是合法 JSON"
        }

        val mostSimilar = existingQuestions.maxOfOrNull { similarity(it, candidate.question) } ?: 0f
        if (mostSimilar >= MAX_SIMILARITY) return "与已有题目高度相似（${(mostSimilar * 100).toInt()}%）"
        return null
    }

    /** ③+④：不阻断入库，但要原样带到抽检界面，由人确认。 */
    fun inspectionWarnings(candidate: GeneratedQuestion, sourceStatement: String): List<String> {
        val warnings = mutableListOf<String>()
        val haystack = normalize(candidate.question + candidate.explanation)
        val anchors = sourceAnchors(sourceStatement)
        if (anchors.isNotEmpty() && anchors.none { haystack.contains(it) }) {
            warnings += "题干与解析均未命中来源锚点，需人工核对事实"
        }
        if (candidate.type in setOf("C7", "C8")) {
            warnings += "代码题用例仅通过结构校验，发布前须跑离线闸门 verify-code-cards.mjs"
        }
        if (candidate.type == "C9") {
            warnings += "情景分析题无机器判分，答题时按自评口径处理"
        }
        return warnings
    }

    /** 从 KP.statement 提取短锚点：英文词 + 中文二字组，避免中文分词依赖。 */
    fun sourceAnchors(statement: String): List<String> {
        val en = Regex("[A-Za-z][A-Za-z0-9_+#.-]{1,}").findAll(statement).map { it.value.lowercase() }
        val zh = Regex("[\\u4e00-\\u9fa5]{2,}").findAll(statement).flatMap { m ->
            (0..m.value.length - 2).map { m.value.substring(it, it + 2) }
        }
        return (en + zh).distinct().take(24).toList()
    }

    /** 同一批内也要去重；返回的 warnings 与 accepted 一一对应（按题干索引）。 */
    fun filter(
        candidates: List<GeneratedQuestion>,
        existingQuestions: List<String>,
        sourceStatement: String = ""
    ): Outcome {
        val accepted = mutableListOf<GeneratedQuestion>()
        val rejected = mutableListOf<Rejected>()
        val warnings = mutableMapOf<String, List<String>>()
        val known = existingQuestions.toMutableList()
        candidates.forEach { c ->
            val reason = rejectReason(c, known, sourceStatement)
            if (reason != null) rejected += Rejected(c, reason)
            else {
                accepted += c
                known += c.question
                val w = inspectionWarnings(c, sourceStatement)
                if (w.isNotEmpty()) warnings[c.question] = w
            }
        }
        return Outcome(accepted, rejected, warnings)
    }
}
