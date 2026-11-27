package com.moyun.academy.core.data

import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.CodeTestCase
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * CardEntity → 领域 Card 的统一映射（P6 从 StartBattleUseCase 抽出）。
 *
 * 为什么抽出来：错题本、专项练习页也要展示卡片，但它们不需要组一场战斗；
 * 映射逻辑只有一份，才不会出现「错题本上的题和战斗里的题长得不一样」。
 *
 * extra_json 中若无选项，用 answer 生成一个占位选项集以通过领域校验。
 */
fun CardEntity.toCard(allKps: List<KnowledgePointEntity>): Card {
    val kp = allKps.firstOrNull { it.kpId == kpId }
    val type = CardType.entries.getOrNull(type) ?: CardType.SINGLE_CHOICE
    val options = parseOptions(extraJson)
    val correct = answer.split(",").mapNotNull { it.trim().toIntOrNull() }
    return Card(
        cardId = cardId,
        kpId = kpId,
        domain = Domain.from(kp?.domainPath?.take(2) ?: "D3"),
        type = type,
        question = question,
        options = options.ifEmpty { listOf(answer) },
        correctOptionIndexes = correct.filter { it in options.indices }.ifEmpty { listOf(0) },
        explanation = explanation,
        difficulty = difficulty,
        mastery = kp?.mastery ?: 0f,
        sourceRef = sourceRef,
        matchPairs = parsePairs(extraJson),
        correctOrder = parseOrder(extraJson),
        codeTemplate = parseString(extraJson, "code_template"),
        codeEntry = parseString(extraJson, "code_entry"),
        codeTests = parseCodeTests(extraJson)
    )
}

/** C10：extra_json.test_cases = [{name,args,expect}]，args/expect 保留为 JSON 文本供判题器直接嵌入。 */
private fun parseCodeTests(extraJson: String): List<CodeTestCase> = try {
    val arr = Json.parseToJsonElement(extraJson)
        .jsonObject["test_cases"]?.jsonArray ?: return emptyList()
    arr.mapIndexed { i, el ->
        val obj = el.jsonObject
        CodeTestCase(
            name = obj["name"]?.jsonPrimitive?.content ?: "用例 ${i + 1}",
            argsJson = obj["args"]?.toString() ?: "[]",
            expectJson = obj["expect"]?.toString() ?: "null"
        )
    }
} catch (e: Exception) { emptyList() }

private fun parseString(extraJson: String, key: String): String = try {
    Json.parseToJsonElement(extraJson)
        .jsonObject[key]?.jsonPrimitive?.content ?: ""
} catch (e: Exception) { "" }

/** C5：extra_json.pairs = [[leftIdx,rightIdx],...] */
private fun parsePairs(extraJson: String): List<List<Int>> = try {
    val arr = Json.parseToJsonElement(extraJson)
        .jsonObject["pairs"]?.jsonArray ?: return emptyList()
    arr.map { row -> row.jsonArray.mapNotNull { it.jsonPrimitive.content.toIntOrNull() } }
        .filter { it.size == 2 }
} catch (e: Exception) { emptyList() }

/** C6：extra_json.correct_order = [idx,...] */
private fun parseOrder(extraJson: String): List<Int> = try {
    val arr = Json.parseToJsonElement(extraJson)
        .jsonObject["correct_order"]?.jsonArray ?: return emptyList()
    arr.mapNotNull { it.jsonPrimitive.content.toIntOrNull() }
} catch (e: Exception) { emptyList() }

private fun parseOptions(extraJson: String): List<String> = try {
    val el = Json.parseToJsonElement(extraJson)
    val arr = el.jsonObject["options"]?.jsonArray ?: return emptyList()
    arr.map { it.jsonObject["text"]?.toString()?.trim('"') ?: "" }.filter { it.isNotBlank() }
} catch (e: Exception) { emptyList() }
