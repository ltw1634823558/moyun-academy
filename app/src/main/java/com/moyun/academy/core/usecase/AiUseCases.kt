package com.moyun.academy.core.usecase

import com.moyun.academy.core.ai.AiConfig
import com.moyun.academy.core.ai.AiPrompts
import com.moyun.academy.core.ai.AiProvider
import com.moyun.academy.core.ai.AiResult
import com.moyun.academy.core.ai.ChatMessage
import com.moyun.academy.core.ai.GeneratedCodeTest
import com.moyun.academy.core.ai.GeneratedQuestion
import com.moyun.academy.core.ai.JudgeVerdict
import com.moyun.academy.core.ai.AiOutputParser
import com.moyun.academy.core.ai.QuestionQualityGate
import com.moyun.academy.core.data.AiConfigStore
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import com.moyun.academy.core.model.CardType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * AI 网关（P2-7）：所有 AI 调用的唯一入口。
 *
 * 关键约束（TC-P2-10）：**总开关关闭时在这里直接返回 Disabled，不构造请求、不发任何网络包**。
 */
class AiGateway(
    private val configRepository: AiConfigStore,
    private val provider: AiProvider
) {
    suspend fun config(): AiConfig = configRepository.load()

    suspend fun saveConfig(config: AiConfig) = configRepository.save(config)

    suspend fun setEnabled(enabled: Boolean) = configRepository.setEnabled(enabled)

    suspend fun chat(
        messages: List<ChatMessage>,
        temperature: Double? = null,
        maxTokens: Int? = null
    ): AiResult<String> {
        val config = configRepository.load()
        if (!config.enabled) return AiResult.Disabled()
        if (!config.isRunnable) return AiResult.Failure("AI 已开启，但未填写网关地址或模型名")
        return provider.chat(config, messages, temperature, maxTokens)
    }

    /** 连接测试：允许未开启总开关时验证配置，本身不写题库。 */
    suspend fun testConnection(draft: AiConfig? = null): AiResult<String> {
        val config = draft ?: configRepository.load()
        if (!config.isRunnable) return AiResult.Failure("请先填写网关地址与模型名")
        return provider.testConnection(config)
    }
}

/**
 * AI 出题（P2-8 / P33）：生成 → 解析 → 五步质检 → 草稿入库，人工抽检后再发布。
 *
 * P33 修正一处真缺陷：旧版把「正确项文本」写进 cards.answer，而读回时按逗号分隔的
 * 下标解析，导致 AI 生成的选择题发布后正确项恒为 A。现在选择题写下标、文本题写文本，
 * 与 ContentImporter.toCardEntity 完全同口径。
 */
class GenerateQuestionsUseCase(
    private val learningDao: LearningDao,
    private val gateway: AiGateway
) {
    data class Params(
        val kpId: String? = null,
        val count: Int = 3,
        val cardType: String = "C1",
        val promptVersion: String = "v1",
        val now: Long = System.currentTimeMillis()
    )

    data class Outcome(
        val kpId: String,
        val kpTitle: String,
        val cardType: String,
        val accepted: Int,
        val rejected: List<String>,
        val preview: List<String>,
        /** 需要人工核对的条目数（来源锚点未命中 / 代码题未离线自检 / 情景题自评） */
        val needsReview: Int,
        val warnings: List<String>
    )

    suspend operator fun invoke(params: Params): Result<Outcome> = runCatching {
        val type = params.cardType.trim().uppercase().ifEmpty { "C1" }
        if (type !in QuestionQualityGate.SUPPORTED_TYPES) error("不支持的题型 $type")

        val kps = learningDao.allKps()
        val target = params.kpId?.let { id -> kps.firstOrNull { it.kpId == id } }
            ?: kps.minByOrNull { it.mastery }
            ?: error("题库为空，无法出题")

        val existing = learningDao.publishedQuestions() + learningDao.drafts().map { it.question }
        val messages = AiPrompts.generateQuestions(
            domain = target.domainPath,
            kpTitle = target.title,
            kpStatement = target.statement,
            count = params.count.coerceIn(1, 10),
            difficulty = target.difficulty.coerceIn(1, 5),
            avoidQuestions = existing,
            cardType = type
        )

        val reply = when (val r = gateway.chat(messages, temperature = 0.4)) {
            is AiResult.Ok -> r.value
            is AiResult.Disabled -> error("AI 总开关已关闭，请先在设置页开启")
            is AiResult.Failure -> error(r.message)
        }

        val parsed = AiOutputParser.parseQuestions(reply)
            .getOrElse { error("模型输出无法解析为题目 JSON：${it.message}") }

        // 设计 13.3：结构/去重硬闸门 + 来源锚定与代码题标记（待人工，不谎报通过）
        val gate = QuestionQualityGate.filter(parsed, existing, sourceStatement = target.statement)
        if (gate.accepted.isEmpty()) {
            error("生成的题目未通过质量校验：" + gate.rejected.joinToString("；") { it.reason })
        }

        val cards = gate.accepted.mapIndexed { i, q ->
            q.toCardEntity(target.kpId, target.sourceRef, params.now, i, params.promptVersion)
        }
        learningDao.upsertCards(cards)

        Outcome(
            kpId = target.kpId,
            kpTitle = target.title,
            cardType = type,
            accepted = cards.size,
            rejected = gate.rejected.map { "${it.question.question.take(18)}…：${it.reason}" },
            preview = cards.map { it.question },
            needsReview = gate.needsReviewCount,
            warnings = gate.warnings.values.flatten().distinct()
        )
    }
}

/** 发布草稿（P2-9）：草稿转正并补 SRS 行，使其进入正常复习队列。 */
class PublishDraftsUseCase(private val learningDao: LearningDao) {
    suspend operator fun invoke(now: Long = System.currentTimeMillis()): Int {
        val drafts = learningDao.drafts()
        if (drafts.isEmpty()) return 0
        val published = learningDao.publishDrafts()
        val existingSrs = learningDao.allSrs().map { it.cardId }.toSet()
        val missing = drafts.filter { it.cardId !in existingSrs }
            .map { SrsStateEntity(cardId = it.cardId, ease = 2.5f, repetitions = 0, intervalDays = 0, dueDate = 0L, lapses = 0) }
        if (missing.isNotEmpty()) learningDao.upsertSrsStates(missing)
        return published
    }

    /** P33 抽检：逐条通过（只放行这一条，并补 SRS）。 */
    suspend fun publishOne(cardId: String): Boolean {
        if (learningDao.setDraftStatus(cardId, 1) == 0) return false
        if (learningDao.srs(cardId) == null) {
            learningDao.upsertSrs(
                SrsStateEntity(cardId = cardId, ease = 2.5f, repetitions = 0, intervalDays = 0, dueDate = 0L, lapses = 0)
            )
        }
        return true
    }

    /** P33 抽检：退回待修（status=2），不进出题池，也不误删学习数据。 */
    suspend fun rejectOne(cardId: String): Boolean = learningDao.setDraftStatus(cardId, 2) > 0
}

/** AI 判定主观题（P2-10）；关闭/失败时调用方降级为自评。 */
class JudgeAnswerUseCase(private val gateway: AiGateway) {
    suspend operator fun invoke(
        cardType: String,
        question: String,
        reference: String,
        userAnswer: String
    ): AiResult<JudgeVerdict> {
        val messages = AiPrompts.judge(cardType, question, reference, userAnswer)
        return when (val r = gateway.chat(messages, temperature = 0.0)) {
            is AiResult.Ok -> AiOutputParser.parseVerdict(r.value)
                .fold({ AiResult.Ok(it) }, { AiResult.Failure("判定结果无法解析：${it.message}") })
            is AiResult.Disabled -> r
            is AiResult.Failure -> r
        }
    }
}

/** AI 错题讲解（P2-10）：失败时保留内容包预置解析，不影响复习。 */
class ExplainMistakeUseCase(private val gateway: AiGateway) {
    suspend operator fun invoke(
        question: String,
        correctAnswer: String,
        userAnswer: String?,
        presetExplanation: String
    ): AiResult<String> = gateway.chat(
        AiPrompts.explainMistake(question, correctAnswer, userAnswer, presetExplanation),
        temperature = 0.5,
        maxTokens = 400
    )
}

// ---------------------------------------------------------------------------

private fun cardTypeOrdinal(type: String): Int = when (type) {
    "C2" -> CardType.MULTIPLE_CHOICE.ordinal
    "C3" -> CardType.TRUE_FALSE.ordinal
    "C4" -> CardType.FILL_BLANK.ordinal
    "C7" -> CardType.CODE_FILL.ordinal
    "C8" -> CardType.CODE_OUTPUT.ordinal
    "C9" -> CardType.SCENARIO.ordinal
    else -> CardType.SINGLE_CHOICE.ordinal
}

private fun GeneratedQuestion.toCardEntity(
    kpId: String,
    sourceRef: String,
    now: Long,
    index: Int,
    promptVersion: String
): CardEntity {
    val textType = type in setOf("C4", "C7", "C8", "C9")
    val answer = if (textType) reference.trim() else effectiveIndexes.joinToString(",")
    // 文本类按内容包口径：extra.options 只放一个「参考答案文本」，读回时 answer 也用它
    val options = if (textType) listOf(reference.trim()) else this.options

    val extra = buildJsonObject {
        put("options", buildJsonArray {
            options.forEachIndexed { i, text ->
                add(buildJsonObject {
                    put("id", JsonPrimitive(('A'.code + i).toChar().toString()))
                    put("text", JsonPrimitive(text))
                })
            }
        })
        put("correct_ids", buildJsonArray {
            effectiveIndexes.forEach { add(JsonPrimitive(it.toString())) }
        })
        if (type in setOf("C7", "C8") && codeTests.isNotEmpty()) {
            put("test_cases", buildJsonArray {
                codeTests.forEach { tc ->
                    add(buildJsonObject {
                        put("name", JsonPrimitive("AI 用例"))
                        put("args", jsonElementOrPrimitive(tc.args))
                        put("expect", jsonElementOrPrimitive(tc.expect))
                    })
                }
            })
        }
    }

    return CardEntity(
        cardId = "ai-${now}-${index}-${UUID.randomUUID().toString().take(6)}",
        kpId = kpId,
        type = cardTypeOrdinal(type),
        question = question,
        answer = answer,
        explanation = explanation,
        difficulty = difficulty.coerceIn(1, 5),
        extraJson = extra.toString(),
        sourceRef = sourceRef.ifBlank { "ai-generated" },
        status = 0,                                // 草稿：不参与出题，等待人工抽检发布
        generatedBy = "ai:$promptVersion",
        promptVersion = promptVersion,
        generatedAt = now,
        version = 1,
        updatedAt = now
    )
}

private fun jsonElementOrPrimitive(raw: String) = runCatching { Json.parseToJsonElement(raw) }
    .getOrElse { Json.parseToJsonElement("\"${raw.replace("\"", "\\\"")}\"") }
