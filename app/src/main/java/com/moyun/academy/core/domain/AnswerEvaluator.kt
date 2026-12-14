package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType

/**
 * 作答判定（P3 多题型）。
 *
 * 为什么单独抽出来：BattleEngine 只接受 `correct: Boolean`（保持纯状态机、与题型无关），
 * 而「多选要全选对」「填空要容错」属于题型规则，放在这里既好测又不污染引擎。
 */
object AnswerEvaluator {

    /** @param correctText 用于反馈展示的标准答案（多选为多个选项拼合） */
    data class Verdict(
        val correct: Boolean,
        val correctText: String,
        val normalizedInput: String = ""
    )

    /**
     * 作答载荷（P3）：选择题用 selected，填空题用 text，匹配题用 pairs，排序题用 order。
     * 用一个结构承载，避免 evaluate 出现四个重载。
     */
    data class Response(
        val selected: Set<Int> = emptySet(),
        val text: String = "",
        val pairs: Map<Int, Int> = emptyMap(),   // leftIndex -> rightIndex
        val order: List<Int> = emptyList()
    )

    fun evaluate(card: Card, response: Response): Verdict = when (card.type) {
        CardType.MULTIPLE_CHOICE ->
            // 多选必须完全一致：漏选、多选都算错（学习场景不做部分给分，避免「蒙对一半」）
            Verdict(response.selected == card.correctOptionIndexes.toSet(), correctTextOf(card))

        CardType.MATCHING -> {
            val perfect = card.matchPairs.isNotEmpty() &&
                response.pairs.size == card.matchPairs.size &&
                card.matchPairs.all { it.size == 2 && response.pairs[it[0]] == it[1] }
            Verdict(perfect, matchingTextOf(card))
        }

        CardType.ORDERING ->
            // 顺序必须完全一致；空答案（未调整过）不算对
            Verdict(
                response.order.isNotEmpty() && response.order == card.correctOrder,
                orderingTextOf(card)
            )

        CardType.CODE_OUTPUT -> {
            val reference = card.options.firstOrNull().orEmpty()
            fun output(s: String) = s.trim().replace("\r\n", "\n").replace(Regex(",[ \\t]+"), ",")
            val actual = output(response.text)
            Verdict(actual.isNotEmpty() && actual == output(reference), reference, actual)
        }
        CardType.FILL_BLANK, CardType.CODE_FILL, CardType.SCENARIO -> {
            // 文本类（填空/代码填空/代码输出/情景简答）：参考答案支持用 / 与 、 分隔多个可接受写法
            val reference = card.options.firstOrNull().orEmpty()
            val normalized = normalizeText(response.text)
            // 参考答案整体也算一种写法：答案本身带「/」（如 TCP/IP）时，只认切开后的片段会把正确输入判错
            val accepted = acceptedAnswersOf(reference).map { normalizeText(it) }
            Verdict(normalized.isNotEmpty() && accepted.any { it == normalized }, reference, normalized)
        }

        // C10 代码实现：结论只能由真实运行判题给出，这里显式判错，
        // 避免有人误用文本比对把「抄参考答案原文」当正确答案。
        CardType.CODE_IMPL -> Verdict(
            correct = false,
            correctText = card.options.firstOrNull().orEmpty()
        )

        else -> Verdict(
            correct = response.selected.size == 1 && response.selected.first() in card.correctOptionIndexes,
            correctText = correctTextOf(card)
        )
    }

    /** 兼容旧调用（选择题/填空题）。 */
    fun evaluate(card: Card, selected: Set<Int> = emptySet(), text: String = ""): Verdict =
        evaluate(card, Response(selected = selected, text = text))

    /** 匹配题标准答案：「左项 → 右项」逐对展示。 */
    fun matchingTextOf(card: Card): String =
        card.matchPairs.joinToString("；") { pair ->
            val left = pair.getOrNull(0)?.let { card.options.getOrNull(it) }.orEmpty()
            val right = pair.getOrNull(1)?.let { card.options.getOrNull(it) }.orEmpty()
            "$left → $right"
        }

    /** 排序题标准答案：按正确顺序拼接。 */
    fun orderingTextOf(card: Card): String =
        card.correctOrder.mapNotNull { card.options.getOrNull(it) }.joinToString(" → ")

    fun correctTextOf(card: Card): String =
        card.correctOptionIndexes.mapNotNull { card.options.getOrNull(it) }.joinToString(" / ")
            .ifBlank { card.options.firstOrNull().orEmpty() }

    /**
     * 标准化：全角数字/字母转半角、统一小写、去掉空白。
     *
     * 只做这三件事，**不再删标点**。旧实现会把 `+ - = < > ! ? * /` 一并删掉，于是：
     *  - 错判对：「2i + 1」与「2i - 1」归一化后都是「2i1」；
     *  - 永远判错：参考答案本身是 `<=`、`===` 这类纯符号时归一化成空串，
     *    而判分要求非空（内容包曾为此被迫写「请用文字填写」绕开）。
     * 全角标点保留原样，不参与删除。
     */
    fun normalizeText(input: String): String {
        val halfWidth = buildString(input.length) {
            input.forEach { ch ->
                when {
                    ch == '\u3000' -> append(' ')
                    ch.code in 0xFF10..0xFF19 || ch.code in 0xFF21..0xFF3A || ch.code in 0xFF41..0xFF5A ->
                        append((ch.code - 0xFEE0).toChar())
                    else -> append(ch)
                }
            }
        }
        return halfWidth.lowercase().replace(Regex("\\s"), "")
    }

    /**
     * 某道文本题全部可接受的写法：参考答案**整体** + 按 `/`、`、` 切出的片段（见 [splitAccepted]）。
     * 内容闸门也用它检查「切开后的片段是否还是完整答案」。
     */
    fun acceptedAnswersOf(reference: String): List<String> =
        (listOf(reference) + splitAccepted(reference)).filter { it.isNotBlank() }

    /**
     * 参考答案分隔只认**最外层**的 "/" 与 "、"，括号内的不算。
     *
     * 不能按逗号/分号切：SQL、JSON、联合索引这类答案本身含逗号（如 "(user_id,created_at)"），
     * 误切会把这些答案拆成碎片，导致永远判错。
     * 也不能见 "/" 就切：内容库里真实出现过
     * 「先看监控定位是哪个环节变慢（应用/数据库/下游）/先确认最近是否有发布或配置变更」，
     * 见斜杠就切会得到「…（应用」「数据库」「下游）」——完整首句判错、片段「数据库」反而判对。
     */
    internal fun splitAccepted(reference: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        for (ch in reference) {
            when {
                ch in OPEN_BRACKETS -> {
                    depth++
                    current.append(ch)
                }
                ch in CLOSE_BRACKETS -> {
                    depth = (depth - 1).coerceAtLeast(0)
                    current.append(ch)
                }
                depth == 0 && (ch == '/' || ch == '、') -> {
                    parts += current.toString()
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
        }
        parts += current.toString()
        return parts.map { it.trim() }.filter { it.isNotEmpty() }
    }

    private const val OPEN_BRACKETS = "（(【[「"
    private const val CLOSE_BRACKETS = "）)】]」"

    /** 供 UI 显示题型标签与作答方式。 */
    fun typeLabel(type: CardType): String = when (type) {
        CardType.SINGLE_CHOICE -> "单选"
        CardType.MULTIPLE_CHOICE -> "多选"
        CardType.TRUE_FALSE -> "判断"
        CardType.FILL_BLANK -> "填空"
        CardType.MATCHING -> "匹配"
        CardType.ORDERING -> "排序"
        CardType.CODE_FILL -> "代码填空"
        CardType.CODE_OUTPUT -> "代码输出"
        CardType.SCENARIO -> "情景分析"
        CardType.CODE_IMPL -> "代码实现"
    }

    fun needsTextInput(type: CardType): Boolean = when (type) {
        CardType.FILL_BLANK, CardType.CODE_FILL, CardType.CODE_OUTPUT, CardType.SCENARIO -> true
        else -> false
    }

    /** C10：需要代码编辑器作答（与普通单行文本框区分，UI 走等宽多行编辑）。 */
    fun isCodeImpl(type: CardType): Boolean = type == CardType.CODE_IMPL

    /**
     * 落库时 `answer` 字段是否应存「参考答案文本」。
     * 文本类与 C10 都是「答案即一段文本」，选择题才存正确项下标。
     */
    fun storesAnswerAsText(type: CardType): Boolean = needsTextInput(type) || isCodeImpl(type)

    /**
     * 是否允许「自评降级」：文本类题（含主观题）在 AI 不可用时，由答题者自行判定。
     * 选择/判断题有客观答案，不走自评——否则等于让用户直接改分数。
     */
    fun supportsSelfAssessment(type: CardType): Boolean = needsTextInput(type)
}

/**
 * 作答决策（P3）：把「本地判定 → AI 判定 → 自评降级」的优先级收敛成纯函数，
 * 便于单测，也避免这段逻辑散落在 ViewModel 里难以验证。
 */
object AnswerFlow {

    sealed interface Decision {
        /** 直接落库：correct 为最终结论 */
        data class Commit(val correct: Boolean, val viaAi: Boolean = false) : Decision
        /** 交答题者自评：AI 不可用且题目本身没有客观唯一答案 */
        data class AskSelfAssess(val reason: String) : Decision
    }

    fun decide(
        type: com.moyun.academy.core.model.CardType,
        localCorrect: Boolean,
        aiEnabled: Boolean,
        aiVerdict: Boolean? = null
    ): Decision = when {
        localCorrect -> Decision.Commit(true)
        aiVerdict != null -> Decision.Commit(aiVerdict, viaAi = true)
        AnswerEvaluator.supportsSelfAssessment(type) ->
            Decision.AskSelfAssess(if (aiEnabled) "AI 判定不可用" else "AI 未开启")
        else -> Decision.Commit(false)
    }
}
