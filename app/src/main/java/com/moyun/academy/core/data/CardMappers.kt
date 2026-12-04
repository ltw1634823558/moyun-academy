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

    // 选择题的 answer 存的是正确项下标（"0" / "0,2"）；
    // 文本类（填空/代码填空/代码输出/情景）与 C10 存的是**参考答案文本**
    // （ContentImporter 用 AnswerEvaluator.storesAnswerAsText 分流）。
    //
    // 以前这里对所有题型一律 `answer.split(",").mapNotNull { toIntOrNull() }`：
    // 文本类全部解析失败 → 退化成 listOf(0) → 判题把「第 0 个选项」当成正确答案。
    // 这正是「情景题只有一个选项，点一下就得分」的根因。现在按题型分流。
    val answerIsTextual = com.moyun.academy.core.domain.AnswerEvaluator.storesAnswerAsText(type)
    val parsedIndexes = if (answerIsTextual) {
        emptyList()
    } else {
        answer.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in options.indices }
    }
    // 文本类没有「正确选项」这个概念，但 Card.init 要求下标列表非空，
    // 故给一个不会误导判题/反馈的占位（判题分支压根不读它）。
    val correctIndexes = parsedIndexes.ifEmpty { listOf(0) }
    // 文本类的参考答案：优先取落库 answer（它才是真参考答案），
    // 而不是把 options[0] 当答案——两者在文本类里其实相同，但以 answer 为准更诚实。
    val effectiveOptions = if (answerIsTextual && answer.isNotBlank()) {
        if (options.isEmpty()) listOf(answer) else options
    } else {
        options.ifEmpty { listOf(answer) }
    }

    return Card(
        cardId = cardId,
        kpId = kpId,
        domain = Domain.from(kp?.domainPath?.take(2) ?: "D3"),
        type = type,
        question = question,
        options = effectiveOptions,
        correctOptionIndexes = correctIndexes,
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
    // 必须用 jsonPrimitive.content：toString() 返回的是带转义的 JSON 字面量，trim('"')
    // 只剥外层引号，含引号的选项（D1/D4 包里真实存在）会显示成 \"…\"。
    // 也不能过滤空串：选项下标与 answer 里的正确项下标一一对应，压缩会让正确项整体错位。
    arr.map { it.jsonObject["text"]?.jsonPrimitive?.content ?: "" }
} catch (e: Exception) { emptyList() }
