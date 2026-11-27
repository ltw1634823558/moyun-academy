package com.moyun.academy.core.domain

/**
 * 知识点传记引擎（P19，兑现 TC-P2-08「好感度达标 → 解锁该名士绑定的知识点传记」）。
 *
 * 纯 Kotlin，无 Android 依赖，可 JVM 单测。
 *
 * 设计意图：名士的好感度是「与这位学科拟人的关系深度」，关系够深才肯把该学科
 * 知识点背后的来龙去脉讲给你听 —— 这就是「知识点传记」。因此：
 *  - 传记内容取自**真实内容包**（KP 的 statement + 首卡 explanation），不编造。
 *  - 好感未达阈值时**一律不返回正文**，只给进度，避免「没解锁却能看到内容」。
 *  - 解锁是纯派生：不写库、不改 SRS/战绩，好感归零则重新锁上（不伪造学习历史）。
 */

/** 一条知识点传记：由真实内容包的 KP 资料聚合而成。 */
data class KpBiography(
    val kpId: String,
    val title: String,
    /** 该知识点的能力描述（KP.statement，如「能说明存储程序思想与五大部件」）。 */
    val statement: String,
    /** 要点解读（取自该 KP 首张卡的解析；内容包无卡时为空串）。 */
    val insight: String
)

/**
 * 传记解锁判定结果。
 *
 * @param unlocked 已解锁传记（仅好感达阈值时非空）
 * @param lockedCount 尚未解锁的条数（用于展示「还差几条」）
 * @param affinity 当前好感
 * @param threshold 解锁阈值
 */
data class BiographyResult(
    val unlocked: List<KpBiography>,
    val lockedCount: Int,
    val affinity: Int,
    val threshold: Int
) {
    /** 是否已达解锁门槛。 */
    val thresholdMet: Boolean get() = affinity >= threshold

    /** 好感进度 0..1（封顶 1，用于进度条）。 */
    val progress: Float
        get() = if (threshold <= 0) 1f else (affinity.toFloat() / threshold).coerceIn(0f, 1f)

    /** 距离解锁还需多少好感（已达标为 0）。 */
    val remaining: Int get() = (threshold - affinity).coerceAtLeast(0)
}

class BiographyEngine {

    /**
     * 判定某名士的知识点传记解锁情况。
     *
     * 规则：
     *  1. 好感 ≥ threshold 才解锁，否则 `unlocked` 为空、内容一律不外泄；
     *  2. 传记顺序与传入的 [entries] 一致（由调用方按内容包顺序给出，保证可复现）；
     *  3. [entries] 为空（名士未绑定 KP）时，只要够好感也算达标但列表为空 —— 用 [lockedCount]==0
     *     且 [thresholdMet] 表达「已解锁但无绑定知识点」，不谎报有内容。
     */
    fun evaluate(
        affinity: Int,
        threshold: Int,
        entries: List<KpBiography>
    ): BiographyResult {
        val met = affinity >= threshold
        return BiographyResult(
            unlocked = if (met) entries.toList() else emptyList(),
            lockedCount = if (met) 0 else entries.size,
            affinity = affinity,
            threshold = threshold
        )
    }
}