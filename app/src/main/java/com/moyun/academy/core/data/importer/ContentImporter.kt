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

        /** 该内容包已经导入过：不是错误，也不算失败，不写库。 */
        data class Skipped(val packageId: String) : ImportResult()

        data class Rejected(val reason: String) : ImportResult()
    }

    /** 从 JSON 导入：先廉价查重，再校验，再事务落库。 */
    suspend fun import(rawJson: String, now: Long = System.currentTimeMillis()): ImportResult {
        // 查重必须放在「完整校验」之前：校验要解析整个题库包并跑 DAG，102 个包每次冷启动
        // 都重跑一遍是白烧 CPU（旧实现正是这样）。这里先用正则取 package_id 做预判，
        // 权威校验仍在下面，取不到 id 时照常走完整校验。
        val cheapId = PACKAGE_ID_PATTERN.find(rawJson)?.groupValues?.getOrNull(1)
        if (cheapId != null && alreadyImported(rawJson)) {
            return ImportResult.Skipped(cheapId)
        }
        val validated = ContentValidator().validate(rawJson)
        val pkg = when (validated) {
            is ContentValidator.ValidationResult.Error -> return ImportResult.Rejected(validated.reason)
            is ContentValidator.ValidationResult.Ok -> validated.pkg
        }
        return importValidated(pkg, now)
    }

    /**
     * 只凭文件头判断「是否已经导入」（冷启动的快路径）。
     *
     * [head] 是资产文件开头的一小段文本。冷启动时 102 个包绝大多数早就导入过，
     * 没必要把每个文件整份读出来再丢掉。取不到 package_id 时返回 false，调用方照常走完整读取。
     */
    suspend fun alreadyImported(head: String): Boolean {
        val id = packageIdOf(head) ?: return false
        val version = CONTENT_VERSION.find(head)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return (dao.contentPackage(id)?.contentVersion ?: -1) >= version
    }

    /** 导入已校验的包（便于单测与内建内容注入）。 */
    suspend fun importValidated(
        pkg: ContentValidator.ValidatedPackage,
        now: Long = System.currentTimeMillis()
    ): ImportResult {
        if ((dao.contentPackage(pkg.packageId)?.contentVersion ?: -1) >= pkg.contentVersion) {
            return ImportResult.Skipped(pkg.packageId)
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
        val srsEntities = pkg.cards.map { c -> newSrs(c.cardId, spreadIndexOf(c.cardId), now) }
        // 补卡：不碰 KP 行（掌握度/等级/里程碑标记都在那上面），只插卡 + SRS；
        // sourceRef 从目标 KP 行回填（补卡包不重复声明 KP 元数据）。
        val supplementEntities = pkg.supplementCards.map { c ->
            val src = if (c.sourceRef.isNotBlank()) c.sourceRef else dao.kp(c.kpId)?.sourceRef.orEmpty()
            toCardEntity(c, src, now)
        }
        val supplementStates = pkg.supplementCards.map { c -> newSrs(c.cardId, spreadIndexOf(c.cardId), now) }
        val record = ContentPackageEntity(
            packageId = pkg.packageId, schemaVersion = pkg.schemaVersion, contentVersion = pkg.contentVersion,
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

    /**
     * 新卡的初始 SRS 状态。
     *
     * `dueDate` 不能恒为 0：那会让首装时全库（5517 张）**同一瞬间到期**，
     * 首页直接显示「有 5517 张卡到期」，用户的「开始复习」失去意义（真机坐实）。
     *
     * 改为按导入顺序把首次到期摊到未来 [FIRST_SEEN_SPREAD_DAYS] 天：每天都能学到新卡，
     * 又不会一次性压上全部题库。`dueDate` 只影响「什么时候该出现」，
     * 不伪造 repetitions/interval/ease/lapses——掌握度仍是 0，语义诚实。
     */
    private fun newSrs(cardId: String, spreadIndex: Int = 0, now: Long = System.currentTimeMillis()) =
        SrsStateEntity(
            cardId = cardId, ease = 2.5f, intervalDays = 0,
            repetitions = 0,
            dueDate = firstSeenDueDate(now, spreadIndex),
            lapses = 0
        )

    /**
     * 按序号把首次复习摊到未来若干天。
     *
     * 用 cardId 的稳定哈希做偏移，而不是依赖导入调用顺序——同一个包重装、
     * 或者补卡包增量导入时，分布才是稳定可复现的。
     */
    private fun firstSeenDueDate(now: Long, spreadIndex: Int): Long {
        val dayMs = 24L * 60 * 60 * 1000
        val todayStart = now - (now % dayMs)
        val offsetDays = (kotlin.math.abs(spreadIndex) % FIRST_SEEN_SPREAD_DAYS).toLong()
        return todayStart + offsetDays * dayMs
    }

    private fun spreadIndexOf(cardId: String): Int =
        cardId.hashCode()

    companion object {
        /** 从文本片段里取 `package_id`；与 [import] 的查重预判用同一个正则。 */
        fun packageIdOf(head: String): String? = PACKAGE_ID_PATTERN.find(head)?.groupValues?.getOrNull(1)

        /** 只用于「已导入则跳过」的廉价预判；宽松匹配，取不到就走完整校验。 */
        private val CONTENT_VERSION = Regex(""""content_version"\s*:\s*(\d+)""")
        private val PACKAGE_ID_PATTERN = Regex("\"package_id\"\\s*:\\s*\"([^\"]+)\"")

        /**
         * 首次到期的摊开天数。
         *
         * 7 天与「一键分摊」的窗口一致：用户首装后每天有一批新卡可学，
         * 7 天后全部进入正常 SRS 节奏。取更大值会让新卡长期不出现。
         */
        const val FIRST_SEEN_SPREAD_DAYS = 7
    }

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
