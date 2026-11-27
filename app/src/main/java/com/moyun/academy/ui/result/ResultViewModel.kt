package com.moyun.academy.ui.result

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.ai.AiResult
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.model.BattleResult
import com.moyun.academy.core.usecase.AiGateway
import com.moyun.academy.core.usecase.ExplainMistakeUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject

/** 错题解析 UI 模型（P1-15：预置解析；P2-10：可追加 AI 讲解）。 */
data class WrongAnswerUi(
    val cardId: String,
    val question: String,
    val explanation: String,
    val correctText: String
)

/** 单题的 AI 讲解状态。 */
data class AiExplainUi(
    val loading: Boolean = false,
    val text: String = "",
    val error: String = ""
)

@HiltViewModel
class ResultViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val aiGateway: AiGateway,
    private val explainMistake: ExplainMistakeUseCase
) : ViewModel() {

    private val _wrong = MutableStateFlow<List<WrongAnswerUi>>(emptyList())
    val wrong: StateFlow<List<WrongAnswerUi>> = _wrong.asStateFlow()

    private val _aiEnabled = MutableStateFlow(false)
    val aiEnabled: StateFlow<Boolean> = _aiEnabled.asStateFlow()

    private val _explain = MutableStateFlow<Map<String, AiExplainUi>>(emptyMap())
    val explain: StateFlow<Map<String, AiExplainUi>> = _explain.asStateFlow()

    init {
        viewModelScope.launch {
            _aiEnabled.value = runCatching { aiGateway.config().enabled }.getOrDefault(false)
        }
    }

    /** 依据本场逐题日志，查出答错题的题干、正确项文本与预置解析。 */
    fun load(result: BattleResult?) {
        if (result == null) return
        viewModelScope.launch {
            val wrongIds = result.logs.filter { !it.correct }.map { it.cardId }.distinct()
            val items = wrongIds.mapNotNull { id ->
                learningDao.card(id)?.let { c ->
                    WrongAnswerUi(
                        cardId = c.cardId,
                        question = c.question,
                        explanation = c.explanation.ifBlank { "该知识点解析尚未录入，请复习对应 KP。" },
                        correctText = correctTextOf(c)
                    )
                }
            }
            _wrong.value = items
        }
    }

    /** 请求 AI 讲解（P2-10）。关闭/失败时保留预置解析，不影响复习。 */
    fun requestExplain(cardId: String) {
        viewModelScope.launch {
            val current = _explain.value[cardId]
            if (current?.loading == true || current?.text?.isNotEmpty() == true) return@launch
            _explain.value = _explain.value + (cardId to AiExplainUi(loading = true))
            val card = learningDao.card(cardId)
            if (card == null) {
                _explain.value = _explain.value + (cardId to AiExplainUi(error = "找不到该题"))
                return@launch
            }
            val result = explainMistake(
                question = card.question,
                correctAnswer = correctTextOf(card),
                userAnswer = null,
                presetExplanation = card.explanation
            )
            _explain.value = _explain.value + (cardId to when (result) {
                is AiResult.Ok -> AiExplainUi(text = result.value.trim())
                is AiResult.Disabled -> AiExplainUi(error = "AI 已关闭，先看上面的预置解析")
                is AiResult.Failure -> AiExplainUi(error = "讲解失败：${result.message}")
            })
        }
    }

    /** answer 存的是「选项下标（逗号分隔）」或「正确项文本」，两种口径都要能还原。 */
    private fun correctTextOf(card: CardEntity): String {
        val options = parseOptions(card.extraJson)
        val tokens = card.answer.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val indexes = tokens.mapNotNull { it.toIntOrNull() }
        if (options.isNotEmpty() && indexes.isNotEmpty()) {
            return indexes.mapNotNull { options.getOrNull(it) }.joinToString(" / ").ifBlank { card.answer }
        }
        return card.answer
    }

    private fun parseOptions(extraJson: String): List<String> = runCatching {
        val arr = Json.parseToJsonElement(extraJson).jsonObject["options"]?.jsonArray ?: return emptyList()
        arr.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }
    }.getOrDefault(emptyList())
}
