package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint

/**
 * 按领域聚类的公共工具（P19-L）。
 *
 * 为什么需要它：项目的内容领域是**数据驱动**的（D2/D3/D6…随内容包导入自动出现），
 * 但 UI 侧曾多处把领域名单写死成 `listOf(Domain.D3, Domain.D6)`。这类缺陷在本项目
 * 已连续出现五次（HomeViewModel / CodexViewModel / StatsViewModel / DomainQuestScreen /
 * PracticeScreen），每次都表现为「内容进了库，页面却看不到」。
 *
 * 五次修复后各页面的修法几乎一致，都是「从 KP 列表反推领域集合」。与其在第五处
 * 再写第六遍，不如把这段逻辑收成一个纯函数，让所有页面共用同一实现——这样将来
 * 若要改规则（例如隐藏空领域、调整排序），只改一处。
 *
 * 纯 Kotlin，无 Android 依赖，可 JVM 单测。
 */
object DomainGrouping {

    /**
     * 从知识点集合反推「实际有内容的领域」，按 [Domain.ordinal] 升序（D1→D8）。
     *
     * 空输入返回空列表——调用方据此渲染「暂无内容」，而不是回退到某个写死的默认值。
     */
    fun presentDomains(kps: List<KnowledgePoint>): List<Domain> =
        kps.map { it.domain }.distinct().sortedBy { it.ordinal }

    /**
     * 按领域分组，只保留非空组，按 [Domain.ordinal] 升序。
     *
     * 与 [presentDomains] 的区别：需要同时拿到每组的数据时用这个，避免调用方
     * 先 distinct 再自己 filter 一遍（那样容易漏掉排序或空组过滤）。
     */
    fun groupByDomain(kps: List<KnowledgePoint>): List<Pair<Domain, List<KnowledgePoint>>> =
        kps.groupBy { it.domain }
            .toList()
            .sortedBy { (d, _) -> d.ordinal }
            .filter { it.second.isNotEmpty() }

    /**
     * 按领域分组并对每组求一个值。
     *
     * 供统计类页面使用：既保证分组规则统一（只留非空、按 ordinal 排序），
     * 又让调用方只关心自己的聚合逻辑。
     */
    fun <T> mapByDomain(
        kps: List<KnowledgePoint>,
        transform: (Domain, List<KnowledgePoint>) -> T
    ): List<T> = groupByDomain(kps).map { (d, group) -> transform(d, group) }
}