package com.moyun.academy.core.data.importer

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/**
 * 内容包 JSON DTO（设计方案 16.6 schema_version=1）。
 * 纯 Kotlin + kotlinx.serialization，可在 JVM 解析与校验。
 */

@Serializable
data class ContentPackageDto(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    @SerialName("content_version") val contentVersion: Int = 0,
    @SerialName("package_id") val packageId: String,
    @SerialName("knowledge_points") val knowledgePoints: List<KpDto> = emptyList(),
    /** P27 补卡包：只带新卡、挂到**既有** KP 上（不重复定义 KP 字段）。 */
    @SerialName("card_supplements") val cardSupplements: List<CardSupplementDto> = emptyList()
)

/** P27：给已存在知识点追加的卡片组。目标 KP 必须已在别的包里定义。 */
@Serializable
data class CardSupplementDto(
    @SerialName("kp_id") val kpId: String,
    val cards: List<CardDto> = emptyList()
)

@Serializable
data class KpDto(
    @SerialName("kp_id") val kpId: String,
    @SerialName("domain_path") val domainPath: String,
    val title: String,
    val statement: String,
    @SerialName("target_level") val targetLevel: Int = 1,
    val difficulty: Int = 1,
    @SerialName("prerequisites") val prerequisites: List<String> = emptyList(),
    @SerialName("source_ref") val sourceRef: String = "",
    @SerialName("sort_order") val sortOrder: Int = 0,
    val cards: List<CardDto> = emptyList()
)

@Serializable
data class CardDto(
    @SerialName("card_id") val cardId: String? = null,
    val type: String,                    // C1..C9
    val question: String,
    val answer: String,
    val explanation: String = "",
    val difficulty: Int = 1,
    val extra: CardExtraDto = CardExtraDto()
)

/** 题型专有字段：C1/C2 的选项与正确项；C4 填空答案在 answer；其余可放 notes。 */
@Serializable
data class CardExtraDto(
    val options: List<OptionDto> = emptyList(),
    @SerialName("correct_ids") val correctIds: List<String> = emptyList(),
    /** C5：[["A","C"],["B","D"]] 形式的配对（用选项 id 表达，比下标可读） */
    val pairs: List<List<String>> = emptyList(),
    /** C6：正确顺序，用选项 id 数组表达，如 ["C","A","B"] */
    @SerialName("correct_order") val correctOrder: List<String> = emptyList(),
    /** C10：预填代码模板（含函数签名） */
    @SerialName("code_template") val codeTemplate: String = "",
    /** C10：判题入口函数名 */
    @SerialName("code_entry") val codeEntry: String = "",
    /** C10：判题用例，args/expect 都是 JSON 值，而不是字符串 */
    @SerialName("test_cases") val testCases: List<CodeTestCaseDto> = emptyList(),
    val notes: String = ""
)

/** C10 判题用例：args 必须是 JSON 数组（参数列表），expect 是期望返回值。 */
@Serializable
data class CodeTestCaseDto(
    val name: String = "",
    val args: JsonElement = JsonArray(emptyList()),
    val expect: JsonElement = JsonNull
)

@Serializable
data class OptionDto(
    val id: String,
    val text: String
)
