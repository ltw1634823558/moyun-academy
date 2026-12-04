package com.moyun.academy.core.domain

import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain

/**
 * P14：学习诊断（基于真实逐题作答，而非掌握度代理）。
 *
 * 数据来自 battle_answers 的每题正误，配合 cards(题型) / knowledge_points(领域) 归属。
 * 与 P12（累计成果）/ P13（未来负荷）构成「过去 → 现在 → 未来」的完整分析链，
 * 并给出可直接执行的专练建议（一键预填专项练习）。
 *
 * 设计约束：
 *  - 纯函数、纯 Kotlin，单测全覆盖；
 *  - 只读不写：不改 SRS / 掌握度 / 战斗记录；
 *  - 样本不足时不给结论——宁可说「数据不足」，也不拿 1~2 题编造薄弱项；
 *  - 正确率一律用「答对题数 / 实际作答数」，无分母时记 0 且不参与排名。
 */
object DiagnosisEngine {

    /** 领域/题型排名所需最小样本数，低于此值不输出结论。 */
    const val MIN_SAMPLES = 3
    /** 判定「薄弱」的正确率上限。 */
    const val WEAK_RATE = 0.6f
    /** 趋势对比窗口：最近 N 题 vs 之前 N 题。 */
    const val TREND_WINDOW = 10
    /** 趋势变化的最小可感知幅度（10 个百分点）。 */
    const val TREND_EPS = 0.1f

    /** 一条逐题作答事实；domain/type 由数据装配层按 cardId 关联得到。 */
    data class AnswerFact(
        val cardId: String,
        val correct: Boolean,
        val domain: Domain,
        val type: CardType,
        val answeredAt: Long = 0L
    )

    /** 知识点当前掌握度（用于兜底建议，不参与正确率排名）。 */
    data class KpFact(
        val kpId: String,
        val domain: Domain,
        val mastery: Float,
        val title: String = ""
    )

    data class DomainAccuracy(val domain: Domain, val correct: Int, val total: Int) {
        val rate: Float get() = if (total == 0) 0f else correct.toFloat() / total
    }

    data class TypeAccuracy(val type: CardType, val correct: Int, val total: Int) {
        val rate: Float get() = if (total == 0) 0f else correct.toFloat() / total
    }

    enum class Trend { UP, FLAT, DOWN, INSUFFICIENT }

    /** 可执行的专练方向；由 UI 层映射到 PickStrategy 并预填练习配置。 */
    enum class Action { WEAK_KP, BY_TYPE, DAILY }

    data class Recommendation(
        val action: Action,
        val domain: Domain? = null,
        val type: CardType? = null,
        val reason: String
    )

    data class DiagnosisResult(
        val domainStats: List<DomainAccuracy>,   // 仅含样本达标的领域，按正确率升序（最弱在前）
        val typeStats: List<TypeAccuracy>,       // 仅含样本达标的题型，按正确率升序
        val weakKps: List<KpFact>,               // 掌握度 < 0.4 的知识点（最多 3 个）
        val trend: Trend,
        val recentRate: Float,
        val baselineRate: Float,
        val delta: Float,
        val overallRate: Float,
        val headline: String,
        val recommendation: Recommendation?
    )

    fun evaluate(
        answers: List<AnswerFact>,
        kps: List<KpFact>,
        window: Int = TREND_WINDOW
    ): DiagnosisResult {
        val w = if (window <= 0) TREND_WINDOW else window

        val domainStats = answers.groupBy { it.domain }
            .filter { it.value.size >= MIN_SAMPLES }
            .map { (d, list) -> DomainAccuracy(d, list.count { it.correct }, list.size) }
            .sortedWith(compareBy<DomainAccuracy> { it.rate }.thenBy { it.domain.code })

        val typeStats = answers.groupBy { it.type }
            .filter { it.value.size >= MIN_SAMPLES }
            .map { (t, list) -> TypeAccuracy(t, list.count { it.correct }, list.size) }
            .sortedWith(compareBy<TypeAccuracy> { it.rate }.thenBy { it.type.name })

        val weakKps = kps
            .filter { it.mastery < 0.4f }
            .sortedWith(compareBy<KpFact> { it.mastery }.thenBy { it.kpId })
            .take(3)

        val ordered = answers.sortedByDescending { it.answeredAt }
        val recent = ordered.take(w)
        val baseline = ordered.drop(w).take(w)
        val enough = recent.size >= MIN_SAMPLES && baseline.size >= MIN_SAMPLES
        val recentRate = rateOf(recent)
        val baselineRate = rateOf(baseline)
        val delta = recentRate - baselineRate
        val trend = when {
            !enough -> Trend.INSUFFICIENT
            delta >= TREND_EPS -> Trend.UP
            delta <= -TREND_EPS -> Trend.DOWN
            else -> Trend.FLAT
        }
        val overallRate = rateOf(answers)

        val recommendation = recommend(domainStats, typeStats, weakKps)
        val headline = headlineOf(recommendation, trend, answers.size, overallRate, recentRate, delta)

        return DiagnosisResult(
            domainStats = domainStats,
            typeStats = typeStats,
            weakKps = weakKps,
            trend = trend,
            recentRate = recentRate,
            baselineRate = baselineRate,
            delta = delta,
            overallRate = overallRate,
            headline = headline,
            recommendation = recommendation
        )
    }

    private fun rateOf(list: List<AnswerFact>): Float =
        if (list.isEmpty()) 0f else list.count { it.correct }.toFloat() / list.size

    private fun recommend(
        domains: List<DomainAccuracy>,
        types: List<TypeAccuracy>,
        weakKps: List<KpFact>
    ): Recommendation? {
        // 优先级：领域短板 > 题型短板 > 掌握度兜底；阈值以下不报，避免把噪声当结论
        val weakDomain = domains.firstOrNull { it.rate < WEAK_RATE }
        if (weakDomain != null) {
            return Recommendation(
                action = Action.WEAK_KP,
                domain = weakDomain.domain,
                reason = "${weakDomain.domain.label}正确率 ${pct(weakDomain.rate)}（${weakDomain.total} 题），建议弱项特训。"
            )
        }
        val weakType = types.firstOrNull { it.rate < WEAK_RATE }
        if (weakType != null) {
            return Recommendation(
                action = Action.BY_TYPE,
                type = weakType.type,
                reason = "${typeLabel(weakType.type)}正确率 ${pct(weakType.rate)}（${weakType.total} 题），建议题型专练。"
            )
        }
        if (weakKps.isNotEmpty()) {
            return Recommendation(
                action = Action.WEAK_KP,
                reason = "${weakKps.size} 个知识点掌握度低于 40%，建议做一轮弱项特训。"
            )
        }
        return null
    }

    private fun headlineOf(
        rec: Recommendation?,
        trend: Trend,
        answerCount: Int,
        overallRate: Float,
        recentRate: Float,
        delta: Float
    ): String = when {
        answerCount == 0 -> "还没有作答记录，先完成一场复习，诊断才有依据。"
        rec != null -> rec.reason
        trend == Trend.UP -> "最近正确率 ${pct(recentRate)}，比之前提升 ${pct(delta)}，保持这个节奏。"
        // DOWN 时 delta 为负，直接格式化会显示「下降 -40%」；取绝对值后与 UP 分支口径一致
        trend == Trend.DOWN -> "最近正确率 ${pct(recentRate)}，比之前下降 ${pct(kotlin.math.abs(delta))}，留意状态。"
        else -> "累计作答 $answerCount 题，整体正确率 ${pct(overallRate)}，暂无明显短板。"
    }

    private fun pct(v: Float): String = "${(v * 100).toInt()}%"

    /** 题型中文名（领域层自带，避免依赖 UI 层）。 */
    fun typeLabel(type: CardType): String = when (type) {
        CardType.SINGLE_CHOICE -> "单选"
        CardType.MULTIPLE_CHOICE -> "多选"
        CardType.TRUE_FALSE -> "判断"
        CardType.FILL_BLANK -> "填空"
        CardType.MATCHING -> "匹配"
        CardType.ORDERING -> "排序"
        CardType.CODE_FILL -> "代码填空"
        CardType.CODE_OUTPUT -> "代码输出"
        CardType.SCENARIO -> "情景分析"
        CardType.CODE_IMPL -> "代码实现"
    }
}
