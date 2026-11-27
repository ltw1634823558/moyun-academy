package com.moyun.academy.core.data.importer

import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.data.room.entity.*
import com.moyun.academy.core.model.Card
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray

/**
 * 内容包导入器（P1-3，16.6）：校验 → 防重复 → Room 事务导入。
 * KP + 前置 + Card + SrsState + 包版本在同事务内写入，避免半导入。
 */
class ContentImporter(private val dao: LearningDao) {

    sealed class ImportResult {
        data class Success(val kpCount: Int, val cardCount: Int) : ImportResult()
        data class Rejected(val reason: String) : ImportResult()
    }

    /** 从 JSON 导入：先校验，再防重复，再事务落库。 */
    suspend fun import(rawJson: String, now: Long = System.currentTimeMillis()): ImportResult {
        val validated = ContentValidator().validate(rawJson)
        val pkg = when (validated) {
            is ContentValidator.ValidationResult.Error -> return ImportResult.Rejected(validated.reason)
            is ContentValidator.ValidationResult.Ok -> validated.pkg
        }
        return importValidated(pkg, now)
    }

    /** 导入已校验的包（便于单测与内建内容注入）。 */
    suspend fun importValidated(
        pkg: ContentValidator.ValidatedPackage,
        now: Long = System.currentTimeMillis()
    ): ImportResult {
        if (dao.contentPackage(pkg.packageId) != null) {
            return ImportResult.Rejected("内容包 ${pkg.packageId} 已导入，跳过（防重复）")
        }
        // P27 补卡：目标 KP 必须已存在（本包定义的 KP 由下面正常路径写入，校验器已禁止补卡指向它们）
        if (pkg.supplementCards.isNotEmpty()) {
            val definedHere = pkg.kps.map { it.kpId }.toSet()
            val missing = pkg.supplementCards.map { it.kpId }.toSet()
                .filter { it !in definedHere && dao.kp(it) == null }
            if (missing.isNotEmpty()) {
                return ImportResult.Rejected("补卡引用的 KP 不存在: ${missing.joinToString()}")
            }
        }
        val kpEntities = pkg.kps.map { kp ->
            KnowledgePointEntity(
                kpId = kp.kpId,
                domainPath = "${kp.domain.code} ${kp.domain.label}",
                title = kp.title,
                statement = kp.statement,
                targetLevel = kp.targetLevel,
                difficulty = kp.difficulty,
                mastery = kp.mastery,
                currentLevel = kp.currentLevel,
                sourceRef = kp.sourceRef,
                sortOrder = kp.sortOrder
            )
        }
        val prereqEntities = pkg.prereqMap.flatMap { (kpId, pres) ->
            pres.map { KpPrereqEntity(kpId, it) }
        }
        val cardEntities = pkg.cards.map { c -> toCardEntity(c, c.sourceRef, now) }
        // 新卡 SRS 起始即到期（dueDate=0），首日即可复习。
        val srsEntities = pkg.cards.map { c -> newSrs(c.cardId) }
        // 补卡：不碰 KP 行（掌握度/等级/里程碑标记都在那上面），只插卡 + SRS；
        // sourceRef 从目标 KP 行回填（补卡包不重复声明 KP 元数据）。
        val supplementEntities = pkg.supplementCards.map { c ->
            val src = if (c.sourceRef.isNotBlank()) c.sourceRef else dao.kp(c.kpId)?.sourceRef.orEmpty()
            toCardEntity(c, src, now)
        }
        val supplementStates = pkg.supplementCards.map { c -> newSrs(c.cardId) }
        val record = ContentPackageEntity(
            packageId = pkg.packageId, schemaVersion = pkg.schemaVersion,
            importedAt = now,
            kpCount = pkg.kps.size,
            cardCount = pkg.cards.size + pkg.supplementCards.size
        )
        dao.importPackage(
            kpEntities, prereqEntities, cardEntities, srsEntities,
            supplementEntities, supplementStates, record
        )
        return ImportResult.Success(pkg.kps.size, pkg.cards.size + pkg.supplementCards.size)
    }

    private fun newSrs(cardId: String) = SrsStateEntity(
        cardId = cardId, ease = 2.5f, intervalDays = 0,
        repetitions = 0, dueDate = 0L, lapses = 0
    )

    private fun toCardEntity(c: Card, sourceRef: String, now: Long) = CardEntity(
        cardId = c.cardId, kpId = c.kpId, type = c.type.ordinal,
        question = c.question,
        // 选择题存正确项下标；文本类（填空/代码/情景）与 C10 代码实现存参考答案文本
        // （否则回读时只剩 "0"，文本类题目无法判分）
        answer = if (com.moyun.academy.core.domain.AnswerEvaluator.storesAnswerAsText(c.type))
            (c.options.firstOrNull() ?: "")
        else c.correctOptionIndexes.joinToString(","),
        explanation = c.explanation, difficulty = c.difficulty,
        // 关键（P1 UI 修复）：选项必须随卡落库，否则出题引擎读回时只剩 answer 占位项。
        // StartBattleUseCase.parseOptions 约定读取 extra_json.options[].text。
        extraJson = encodeExtra(c), sourceRef = sourceRef,
        status = 1, generatedBy = "manual", version = 1, updatedAt = now
    )

    /** 把领域卡的选项/正确项序列化进 extra_json，供出题引擎无损读回。 */
    private fun encodeExtra(card: Card): String = buildJsonObject {
        putJsonArray("options") {
            card.options.forEach { text -> add(buildJsonObject { put("text", text) }) }
        }
        putJsonArray("correct_ids") {
            card.correctOptionIndexes.forEach { idx -> add(idx.toString()) }
        }
        // C5/C6 专有字段：按「选项下标」写，与 options 顺序一一对应
        if (card.matchPairs.isNotEmpty()) {
            putJsonArray("pairs") {
                card.matchPairs.forEach { pair ->
                    add(buildJsonArray { pair.forEach { add(it) } })
                }
            }
        }
        if (card.correctOrder.isNotEmpty()) {
            putJsonArray("correct_order") { card.correctOrder.forEach { add(it) } }
        }
        // C10（P4）：模板/入口/用例全部进 extra_json——表结构不必加列，旧库无需迁移
        if (card.codeTemplate.isNotBlank()) put("code_template", card.codeTemplate)
        if (card.codeEntry.isNotBlank()) put("code_entry", card.codeEntry)
        if (card.codeTests.isNotEmpty()) {
            putJsonArray("test_cases") {
                card.codeTests.forEach { tc ->
                    add(
                        buildJsonObject {
                            put("name", tc.name)
                            put("args", kotlinx.serialization.json.Json.parseToJsonElement(tc.argsJson))
                            put("expect", kotlinx.serialization.json.Json.parseToJsonElement(tc.expectJson))
                        }
                    )
                }
            }
        }
    }.toString()
}
