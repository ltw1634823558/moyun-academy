package com.moyun.academy.core.data.room.entity

/**
 * 查询投影（P25）：作答记录 + 所属知识点。
 *
 * 不是 Room 表，只是 `battle_answers INNER JOIN cards` 的返回类型；
 * 放在 entity 包是因为 Room 要求投影类与 DAO 同可见性，且避免在 DAO 里塞业务结构。
 */
data class KpAnswerRow(
    val kpId: String,
    val correct: Boolean
)

/**
 * 查询投影（P25/P26）：每个知识点的已发布卡「题型 + 难度」。
 *
 * P25 只取了 `COUNT(*)`；P26 需要按能力等级统计「该级题有几道」，
 * 而等级由「题型 + 难度」推导（[com.moyun.academy.core.domain.AbilityLevelRules]），
 * 因此把两个字段一起取回，在内存里算等级——634 行投影，比在 SQL 里重复一遍映射规则安全。
 */
data class KpCardKind(
    val kpId: String,
    val type: Int,
    val difficulty: Int
)

/** 查询投影：已发布卡 → 所属知识点（解锁范围判断用）。 */
data class CardKpRow(
    val cardId: String,
    val kpId: String
)

/** 统计页共用的轻量历史记录。 */
data class HistoryRow(val cardId: String, val answeredAt: Long, val correct: Boolean)

data class CardLastAnswerRow(
    val cardId: String,
    val lastAt: Long
)
