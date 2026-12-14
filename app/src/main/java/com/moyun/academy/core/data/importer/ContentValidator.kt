package com.moyun.academy.core.data.importer

import com.moyun.academy.core.domain.QuestionEngine
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.CodeTestCase
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * 内容包校验器（P1-3）：JSON 解析 → schema 校验 → DAG 环检测 → 领域对象转换。
 * 纯逻辑、无 Android 依赖，可 JVM 单测。Room 事务导入由 ContentImporter 负责。
 */
class ContentValidator(
    private val json: Json = Json { ignoreUnknownKeys = true; coerceInputValues = true },
    private val questionEngine: QuestionEngine = QuestionEngine()
) {

    /** 校验结果：成功返回领域对象；失败返回原因（含环路径）。 */
    data class ValidatedPackage(
        val packageId: String,
        val schemaVersion: Int,
        val kps: List<KnowledgePoint>,
        val prereqMap: Map<String, List<String>>,
        val cards: List<Card>,
        val warnings: List<String> = emptyList(),
        /** P27 补卡包：挂在既有 KP 上的新卡（domain 由 kp_id 前缀推断，sourceRef 由导入器回填）。 */
        val supplementCards: List<Card> = emptyList(),
        val contentVersion: Int = 0
    )

    sealed class ValidationResult {
        data class Ok(val pkg: ValidatedPackage) : ValidationResult()
        data class Error(val reason: String) : ValidationResult()
    }

    fun validate(rawJson: String): ValidationResult = try {
        val dto = try {
            json.decodeFromString<ContentPackageDto>(rawJson)
        } catch (e: SerializationException) {
            return ValidationResult.Error("JSON 解析失败: ${e.message}")
        }
        validateDto(dto)
    } catch (e: Exception) {
        ValidationResult.Error("校验异常: ${e.message}")
    }

    fun validateDto(dto: ContentPackageDto): ValidationResult {
        if (dto.schemaVersion != 1) return ValidationResult.Error("不支持的 schema_version=${dto.schemaVersion}（仅支持 1）")
        if (dto.packageId.isBlank()) return ValidationResult.Error("package_id 不可为空")

        if (dto.contentVersion < 0) return ValidationResult.Error("内容版本无效")
        val rawCards = dto.knowledgePoints.flatMap { it.cards } + dto.cardSupplements.flatMap { it.cards }
        if (dto.contentVersion > 0 && rawCards.any { it.cardId.isNullOrBlank() }) {
            return ValidationResult.Error("版本化题库必须指定 card_id")
        }
        val ids = dto.knowledgePoints.map { it.kpId }
        if (ids.any { it.isBlank() }) return ValidationResult.Error("存在空 kp_id")
        if (ids.toSet().size != ids.size) return ValidationResult.Error("kp_id 重复")

        val prereqMap = dto.knowledgePoints.associate { it.kpId to it.prerequisites }
        val dag = questionEngine.validateDAG(
            dto.knowledgePoints.map { it.toKp() }, prereqMap
        )
        if (!dag.valid) {
            return ValidationResult.Error("前置依赖 DAG 存在环或非法引用: ${dag.cyclePath.joinToString(" → ")}")
        }

        val warnings = mutableListOf<String>()
        val cards = mutableListOf<Card>()
        var cardSeq = 0
        dto.knowledgePoints.forEach { kpDto ->
            if (kpDto.sourceRef.isBlank()) warnings += "KP ${kpDto.kpId} 缺 source_ref"
            kpDto.cards.forEach { cDto ->
                cardSeq++
                cards += try {
                    buildCard(cDto, cDto.cardId ?: "${dto.packageId}-C$cardSeq", kpDto.kpId, domainOf(kpDto.domainPath), kpDto.sourceRef)
                } catch (e: InvalidCard) {
                    return ValidationResult.Error(e.reason)
                }
            }
        }

        // P27 补卡包：挂在既有 KP 上，不重复定义 KP（KP 行由别的包维护，导入器只插卡）
        val supplementCards = mutableListOf<Card>()
        val definedKpIds = dto.knowledgePoints.map { it.kpId }.toSet()
        val suppKpIds = dto.cardSupplements.map { it.kpId }
        if (suppKpIds.any { it.isBlank() }) return ValidationResult.Error("补卡存在空 kp_id")
        if (suppKpIds.toSet().size != suppKpIds.size) return ValidationResult.Error("补卡 kp_id 重复")
        val selfDefined = suppKpIds.filter { it in definedKpIds }
        if (selfDefined.isNotEmpty()) {
            return ValidationResult.Error("补卡引用的 KP 在本包已定义，应直接写入其 cards: ${selfDefined.joinToString()}")
        }
        var suppSeq = 0
        dto.cardSupplements.forEach { supp ->
            if (supp.cards.isEmpty()) return ValidationResult.Error("补卡条目 ${supp.kpId} 没有任何卡")
            supp.cards.forEach { cDto ->
                suppSeq++
                supplementCards += try {
                    // domain 由 kp_id 前缀（D2./D3./D6.）推断；sourceRef 留空由导入器从 KP 行回填
                    buildCard(cDto, cDto.cardId ?: "${dto.packageId}-S$suppSeq", supp.kpId, domainOf(supp.kpId), "")
                } catch (e: InvalidCard) {
                    return ValidationResult.Error(e.reason)
                }
            }
        }
        if (dto.knowledgePoints.isEmpty() && supplementCards.isEmpty()) {
            return ValidationResult.Error("包为空：既没有知识点也没有补卡")
        }

        val cardIds = (cards + supplementCards).map { it.cardId }
        val prefix = "${dto.packageId}-"
        if (cardIds.distinct().size != cardIds.size || cardIds.any {
                !it.startsWith(prefix) || it.removePrefix(prefix).let { suffix -> suffix.isBlank() || '-' in suffix }
            }) {
            return ValidationResult.Error("卡片 ID 重复或不属于本包")
        }
        return ValidationResult.Ok(
            ValidatedPackage(
                dto.packageId, dto.schemaVersion,
                dto.knowledgePoints.map { it.toKp() }, prereqMap, cards, warnings, supplementCards, dto.contentVersion
            )
        )
    }

    /** 单卡校验失败（构造函数路径统一收口，调用方转成 ValidationResult.Error）。 */
    private class InvalidCard(val reason: String) : Exception(reason)

    /** 卡片校验 + 领域对象构建（P27 抽出：KP 卡与补卡共用同一套规则）。 */
    private fun buildCard(
        cDto: CardDto,
        cardId: String,
        kpId: String,
        domain: Domain,
        sourceRef: String
    ): Card {
        val fail: (String) -> Nothing = { msg -> throw InvalidCard(msg) }
        val type = cardTypeOf(cDto.type) ?: fail("卡 $cardId 题型非法: ${cDto.type}")
        if (cDto.question.isBlank()) fail("卡 $cardId 题干为空")
        val options = cDto.extra.options.map { it.text }
        val correctIdx = cDto.extra.correctIds.mapNotNull { cid ->
            cDto.extra.options.indexOfFirst { it.id == cid }.takeIf { it >= 0 }
        }
        when (type) {
            CardType.SINGLE_CHOICE ->
                if (correctIdx.size != 1) fail("卡 $cardId 单选题必须恰好 1 个正确项")
            CardType.MULTIPLE_CHOICE ->
                if (correctIdx.isEmpty()) fail("卡 $cardId 多选题至少 1 个正确项")
            else -> if (options.isEmpty() && cDto.answer.isBlank()) {
                fail("卡 $cardId 无选项且无答案")
            }
        }
        if (correctIdx.any { it !in options.indices }) {
            fail("卡 $cardId 正确项下标越界")
        }

        // C5 匹配（P3）：pairs 用选项 id 表达，转下标并校验一一对应
        val idToIndex = cDto.extra.options.mapIndexed { i, o -> o.id to i }.toMap()
        val pairs = cDto.extra.pairs.map { pair ->
            if (pair.size != 2) fail("卡 $cardId 配对必须是 2 元组")
            val l = idToIndex[pair[0]] ?: fail("卡 $cardId 配对引用未知选项 ${pair[0]}")
            val r = idToIndex[pair[1]] ?: fail("卡 $cardId 配对引用未知选项 ${pair[1]}")
            listOf(l, r)
        }
        if (type == CardType.MATCHING) {
            if (pairs.isEmpty()) fail("卡 $cardId 匹配题缺少 pairs")
            val lefts = pairs.map { it[0] }
            val rights = pairs.map { it[1] }
            if (lefts.toSet().size != lefts.size) fail("卡 $cardId 左项被重复配对")
            if (rights.toSet().size != rights.size) fail("卡 $cardId 右项被重复配对")
        }

        // C6 排序：correct_order 必须是 options 下标的一个完整排列
        val orderIds = cDto.extra.correctOrder
        val order = orderIds.map { id ->
            idToIndex[id] ?: fail("卡 $cardId 排序引用未知选项 $id")
        }
        if (type == CardType.ORDERING) {
            if (order.size != options.size || order.toSet().size != options.size) {
                fail("卡 $cardId 排序顺序必须是全部选项的一个排列")
            }
        }

        // C10 代码实现（P4）：模板 + 入口函数 + 至少 1 条用例；用例参数/期望必须是合法 JSON
        val codeTests = mutableListOf<CodeTestCase>()
        if (type == CardType.CODE_IMPL) {
            if (cDto.extra.codeTemplate.isBlank()) {
                fail("卡 $cardId 代码实现题缺少 code_template")
            }
            if (cDto.extra.codeEntry.isBlank()) {
                fail("卡 $cardId 代码实现题缺少 code_entry")
            }
            if (cDto.extra.testCases.isEmpty()) {
                fail("卡 $cardId 代码实现题至少需要 1 条 test_cases")
            }
            if (cDto.answer.isBlank()) {
                fail("卡 $cardId 代码实现题缺少参考解（answer）")
            }
            cDto.extra.testCases.forEachIndexed { i, tc ->
                if (tc.args !is kotlinx.serialization.json.JsonArray) {
                    fail("卡 $cardId 第 ${i + 1} 条用例 args 必须是 JSON 数组")
                }
                if (tc.expect is kotlinx.serialization.json.JsonNull) {
                    fail("卡 $cardId 第 ${i + 1} 条用例缺少 expect")
                }
                codeTests += CodeTestCase(
                    name = tc.name.ifBlank { "用例 ${i + 1}" },
                    argsJson = tc.args.toString(),
                    expectJson = tc.expect.toString()
                )
            }
        }

        return Card(
            cardId = cardId,
            kpId = kpId,
            domain = domain,
            type = type,
            question = cDto.question,
            options = options.ifEmpty { listOf(cDto.answer) },
            correctOptionIndexes = correctIdx.ifEmpty { listOf(0) },
            explanation = cDto.explanation,
            difficulty = cDto.difficulty.coerceIn(1, 5),
            mastery = 0f, // 新导入卡掌握度从 0 起，由答题逐步提升（8.1 底线）
            sourceRef = sourceRef,
            matchPairs = pairs,
            correctOrder = order,
            codeTemplate = cDto.extra.codeTemplate,
            codeEntry = cDto.extra.codeEntry,
            codeTests = codeTests
        )
    }

    private fun KpDto.toKp() = KnowledgePoint(
        kpId = kpId,
        domain = domainOf(domainPath),
        title = title,
        statement = statement,
        difficulty = difficulty.coerceIn(1, 5),
        targetLevel = targetLevel.coerceIn(1, 5),
        currentLevel = 1,
        mastery = 0f,
        sourceRef = sourceRef,
        sortOrder = sortOrder
    )

    companion object {
        fun cardTypeOf(s: String): CardType? = when (s.trim().uppercase()) {
            "C1" -> CardType.SINGLE_CHOICE
            "C2" -> CardType.MULTIPLE_CHOICE
            "C3" -> CardType.TRUE_FALSE
            "C4" -> CardType.FILL_BLANK
            "C5" -> CardType.MATCHING
            "C6" -> CardType.ORDERING
            "C7" -> CardType.CODE_FILL
            "C8" -> CardType.CODE_OUTPUT
            "C9" -> CardType.SCENARIO
            "C10" -> CardType.CODE_IMPL
            else -> null
        }

        fun domainOf(path: String): Domain {
            val code = path.trim().take(2).uppercase()
            return Domain.from(code)
        }
    }
}
