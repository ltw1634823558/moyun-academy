package com.moyun.academy.core.usecase

import com.moyun.academy.core.domain.DeckRules

internal data class RestorePlan(
    val payload: BackupUseCase.Payload,
    val localIds: Set<String>,
    val skippedKps: Int,
    val warnings: List<String>
)

internal object BackupValidation {
    fun plan(
        data: BackupUseCase.Payload,
        owners: Map<String, String>,
        localIds: Set<String>,
        legacy: Map<String, String> = emptyMap()
    ): RestorePlan {
        require(data.version in 1..3) { "不支持的备份版本" }
        require(localIds.isNotEmpty() && owners.isNotEmpty()) { "请等待题库初始化完成" }
        require(data.kps.isNotEmpty()) { "备份没有知识点记录" }
        require(data.kps.all { it.mastery in 0f..1f && it.level in 1..5 }) { "掌握度或等级无效" }
        require(data.kps.distinctBy { it.kpId }.size == data.kps.size) { "知识点重复" }
        require(data.srs.all {
            it.ease.isFinite() && it.ease in 1f..5f && it.repetitions >= 0 &&
                it.intervalDays >= 0 && it.dueDate >= 0 && it.lapses >= 0
        }) { "复习排期异常" }
        require(data.answers.all {
            it.grade in 0..5 && it.costMs >= -1 && it.answeredAt >= 0 && it.battleId.isNotBlank()
        }) { "作答记录异常" }
        val missing = mutableSetOf<String>()
        fun resolve(id: String): String? {
            val mapped = if (data.version == 1) legacy[id] ?: id else id
            val owner = owners[mapped]
            if (owner == null || (data.version >= 3 && data.cardOwners[id] != owner)) {
                missing.add(id)
                return null
            }
            return mapped
        }
        val schedule = data.srs.mapNotNull { row -> resolve(row.cardId)?.let { row.copy(cardId = it) } }
        require(schedule.distinctBy { it.cardId }.size == schedule.size) { "复习排期重复" }
        val answers = data.answers.mapNotNull { row -> resolve(row.cardId)?.let { row.copy(cardId = it) } }
            .distinctBy { Triple(it.battleId, it.cardId, it.answeredAt) }
        val manual = data.manualWrong?.mapNotNull { row ->
            resolve(row.cardId)?.let { row.copy(cardId = it) }
        }?.distinctBy { it.cardId }
        val decks = data.decks?.map { d ->
            val cards = d.cardIds.mapNotNull(::resolve).distinct()
            val kps = d.kpIds.filter { it in localIds }.distinct()
            require(cards.isNotEmpty() || kps.isNotEmpty()) { "卡组“${d.name}”没有可恢复的成员，已停止覆盖" }
            require(cards.size <= DeckRules.MAX_CARDS && kps.size <= DeckRules.MAX_KPS) { "卡组成员超出上限" }
            d.copy(cardIds = cards, kpIds = kps)
        }.orEmpty()
        require(decks.size <= DeckRules.MAX_DECKS && decks.distinctBy { it.id }.size == decks.size) {
            "卡组重复或数量超出上限"
        }
        val skipped = data.kps.count { it.kpId !in localIds }
        val warnings = buildList {
            if (skipped > 0) add("跳过 $skipped 个本机不存在的知识点")
            if (missing.isNotEmpty()) add("跳过 ${missing.size} 道无法确认身份的题目及相关记录")
            if (schedule.isEmpty()) add("不覆盖本机排期")
        }
        return RestorePlan(
            data.copy(srs = schedule, answers = answers, manualWrong = manual, decks = decks.ifEmpty { null }),
            localIds, skipped, warnings
        )
    }
}
