package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Domain

/**
 * 目录树（用户要求的「大目录 / 小目录 / 知识点」三级浏览）。
 *
 * 层级从 kp_id 直接派生，不新增数据库表：
 *   D1.4.002.001
 *   └ 大目录 = D1（领域）
 *     └ 小目录 = D1.4（章）
 *       └ 知识点 = D1.4.002.001
 *
 * 为什么不把第 3 段（节号）单独做一层：全库统计显示 93 章里绝大多数节号是一节一个
 * 知识点（节号取值 49 种、平均每节 1.x 个 KP），多一层只增加点击深度、不增加信息。
 * 若将来某章确实需要分层，可按需在此扩展，UI 无需改结构。
 *
 * 纯 Kotlin，无 Android 依赖，可 JVM 单测。
 */

/** 单个知识点在目录中的条目。 */
data class CatalogKp(
    val kpId: String,
    val title: String,
    val mastery: Float,
    val level: Int,
    val cardCount: Int,
    /** 是否已点亮（有真实作答；历史数据按掌握度阈值兜底）。 */
    val lit: Boolean
)

/** 小目录（章）。 */
data class CatalogChapter(
    val chapter: String,
    val domain: Domain,
    /** 人类可读的章名（如「Python 语言核心」）；缺失时等于章号。 */
    val label: String,
    val kps: List<CatalogKp>
) {
    val total: Int get() = kps.size
    val lit: Int get() = kps.count { it.lit }
    val cardCount: Int get() = kps.sumOf { it.cardCount }
    val avgMastery: Float get() = if (kps.isEmpty()) 0f else kps.map { it.mastery }.average().toFloat()
    val ratio: Float get() = if (total == 0) 0f else lit.toFloat() / total
}

/** 大目录（领域）。 */
data class CatalogDomain(
    val domain: Domain,
    val chapters: List<CatalogChapter>
) {
    val total: Int get() = chapters.sumOf { it.total }
    val lit: Int get() = chapters.sumOf { it.lit }
    val cardCount: Int get() = chapters.sumOf { it.cardCount }
    val avgMastery: Float get() = if (total == 0) 0f else chapters.flatMap { it.kps }.map { it.mastery }.average().toFloat()
    val ratio: Float get() = if (total == 0) 0f else lit.toFloat() / total
}

/** 按范围出题的三种粒度。 */
sealed interface CatalogScope {
    /** 整个领域的全部知识点。 */
    data class DomainScope(val domain: Domain) : CatalogScope

    /** 某一章的知识点。 */
    data class ChapterScope(val chapter: String) : CatalogScope

    /** 单个知识点。 */
    data class KpScope(val kpId: String) : CatalogScope

    /** 显式指定的知识点集合（卡组同款口径）。 */
    data class KpListScope(val kpIds: List<String>) : CatalogScope
}

object CatalogTree {

    /** 历史数据兜底阈值（与 KnowledgeGraphEngine 同口径）：有作答即亮，掌握度另算。 */
    const val LIT_THRESHOLD = 0.5f

    /** 章号：kp_id 前两段（D1.4.002.001 → D1.4）。 */
    fun chapterOf(kpId: String): String =
        kpId.split('.').take(2).joinToString(".")

    /** 领域码：kp_id 第一段（D1.4.002.001 → D1）。 */
    fun domainCodeOf(kpId: String): String =
        kpId.substringBefore('.')

    /**
     * 构建完整目录树。
     *
     * 排序口径：领域按 [Domain.ordinal]，章号按**数值**（D2.10 排在 D2.2 之后），
     * KP 按 kp_id 升序。复用 [ChapterOrdering] 避免与图谱的章序口径漂移。
     */
    fun build(
        kps: List<CatalogKp>,
        /** 章号 → 章名；缺省时章名等于章号，不抛异常。 */
        labelOf: (String) -> String = { it }
    ): List<CatalogDomain> =
        kps.groupBy { domainCodeOf(it.kpId) }
            .toList()
            .sortedBy { (code, _) -> Domain.from(code).ordinal }
            .map { (code, items) ->
                val domain = Domain.from(code)
                val chapters = items.groupBy { chapterOf(it.kpId) }
                    .toList()
                    .sortedWith(compareBy({ ChapterOrdering.key(it.first).first }, { ChapterOrdering.key(it.first).second }))
                    .map { (chapter, chapterKps) ->
                        CatalogChapter(
                            chapter = chapter,
                            domain = domain,
                            label = labelOf(chapter),
                            kps = chapterKps.sortedBy { it.kpId }
                        )
                    }
                CatalogDomain(domain = domain, chapters = chapters)
            }

    /** 从目录树里取出某个范围的知识点 id 列表（供「练这一类」用）。 */
    fun kpIdsOf(scope: CatalogScope, tree: List<CatalogDomain>): List<String> = when (scope) {
        is CatalogScope.DomainScope ->
            tree.firstOrNull { it.domain == scope.domain }?.chapters?.flatMap { it.kps }?.map { it.kpId }.orEmpty()

        is CatalogScope.ChapterScope ->
            tree.flatMap { it.chapters }.firstOrNull { it.chapter == scope.chapter }?.kps?.map { it.kpId }.orEmpty()

        is CatalogScope.KpScope -> listOf(scope.kpId)

        is CatalogScope.KpListScope -> scope.kpIds.distinct()
    }
}
