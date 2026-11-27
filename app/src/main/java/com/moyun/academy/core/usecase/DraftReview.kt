package com.moyun.academy.core.usecase

import com.moyun.academy.core.ai.GeneratedQuestion
import com.moyun.academy.core.ai.QuestionQualityGate
import com.moyun.academy.core.model.CardType

/**
 * 草稿抽检提示（P33）：从已落库卡片重建「需要人看一眼」的原因。
 *
 * 设计 13.3 第 ⑤ 步要求人工抽检，但「必须核对什么」不能靠口头约定。
 * 这里把生成时产生的标记与旧数据的已知缺陷统一转成界面可显示的文字，
 * 纯函数、可单测；不替人做事实判断，也不修改卡片。
 */
object DraftReview {

    fun typeCode(type: CardType): String = when (type) {
        CardType.SINGLE_CHOICE -> "C1"
        CardType.MULTIPLE_CHOICE -> "C2"
        CardType.TRUE_FALSE -> "C3"
        CardType.FILL_BLANK -> "C4"
        CardType.MATCHING -> "C5"
        CardType.ORDERING -> "C6"
        CardType.CODE_FILL -> "C7"
        CardType.CODE_OUTPUT -> "C8"
        CardType.SCENARIO -> "C9"
        CardType.CODE_IMPL -> "C10"
    }

    fun warnings(
        generatedBy: String?,
        cardTypeOrdinal: Int,
        question: String,
        explanation: String,
        sourceStatement: String
    ): List<String> {
        val out = mutableListOf<String>()
        val type = CardType.entries.getOrNull(cardTypeOrdinal) ?: CardType.SINGLE_CHOICE
        val code = typeCode(type)

        when {
            generatedBy == null || generatedBy.isBlank() -> out += "来源不明，请人工核对"
            generatedBy == "ai" && code in setOf("C1", "C2", "C3") ->
                out += "旧版 AI 选择题答案口径有误（answer 存文本而非下标），请退回重建"
            !generatedBy.startsWith("ai") -> out += "非 AI 生成，请人工核对"
        }

        out += QuestionQualityGate.inspectionWarnings(
            GeneratedQuestion(
                question = question,
                options = emptyList(),
                correctIndex = -1,
                explanation = explanation,
                difficulty = 3,
                type = code
            ),
            sourceStatement
        )
        return out.distinct()
    }
}
