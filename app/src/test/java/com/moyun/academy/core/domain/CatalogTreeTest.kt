package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Domain
import org.junit.Test

/**
 * 目录树（大目录 / 小目录 / 知识点）。
 *
 * 这些断言守护的是「UI 依赖的聚合口径」：章序必须按数值、范围取 id 必须准确、
 * 点亮判定必须与全项目一致。任何一条漂移都会让目录页显示错误的进度或练错范围。
 */
class CatalogTreeTest {

    private fun kp(
        id: String,
        title: String = "t-$id",
        mastery: Float = 0f,
        cards: Int = 2,
        level: Int = 1
    ) = CatalogKp(
        kpId = id, title = title, mastery = mastery, level = level,
        cardCount = cards, lit = mastery >= CatalogTree.LIT_THRESHOLD
    )

    @Test
    fun `章号按数值排序 D2_10 排在 D2_2 之后`() {
        val tree = CatalogTree.build(listOf(kp("D2.2.1.001"), kp("D2.10.1.001"), kp("D2.1.1.001")))
        val chapters = tree.single().chapters.map { it.chapter }
        assertThat(chapters).containsExactly("D2.1", "D2.2", "D2.10").inOrder()
    }

    @Test
    fun `领域按枚举序排列而不是字典序`() {
        val tree = CatalogTree.build(listOf(kp("D8.1.1.001"), kp("D1.1.1.001"), kp("D3.1.1.001")))
        assertThat(tree.map { it.domain }).containsExactly(Domain.D1, Domain.D3, Domain.D8).inOrder()
    }

    @Test
    fun `历史数据按兜底阈值点亮`() {
        // 目录的 lit 由 ViewModel 按「有作答即亮」计算；这里只验证兜底阈值的聚合口径。
        val kps = listOf(
            kp("D1.1.1.001", mastery = 0.49f),
            kp("D1.1.1.002", mastery = 0.50f),
            kp("D1.1.1.003", mastery = 0.95f)
        )
        val chapter = CatalogTree.build(kps).single().chapters.single()
        assertThat(chapter.lit).isEqualTo(2)
        assertThat(chapter.total).isEqualTo(3)
    }

    @Test
    fun `聚合口径 章与领域的总数卡数与平均掌握度`() {
        val kps = listOf(
            kp("D1.1.1.001", mastery = 0.2f, cards = 3),
            kp("D1.1.1.002", mastery = 0.4f, cards = 2),
            kp("D1.2.1.001", mastery = 0.6f, cards = 4)
        )
        val domain = CatalogTree.build(kps).single()
        assertThat(domain.total).isEqualTo(3)
        assertThat(domain.cardCount).isEqualTo(9)
        assertThat(domain.avgMastery).isWithin(1e-4f).of(0.4f)
        // 章级
        val ch1 = domain.chapters.first { it.chapter == "D1.1" }
        assertThat(ch1.total).isEqualTo(2)
        assertThat(ch1.cardCount).isEqualTo(5)
        assertThat(ch1.avgMastery).isWithin(1e-4f).of(0.3f)
    }

    @Test
    fun `领域范围取到该领域全部 KP`() {
        val kps = listOf(
            kp("D1.1.1.001"), kp("D1.2.1.001"), kp("D1.2.1.002"), kp("D3.1.1.001")
        )
        val tree = CatalogTree.build(kps)
        val ids = CatalogTree.kpIdsOf(CatalogScope.DomainScope(Domain.D1), tree)
        assertThat(ids).containsExactly("D1.1.1.001", "D1.2.1.001", "D1.2.1.002")
    }

    @Test
    fun `章范围只取该章 KP`() {
        val kps = listOf(kp("D1.1.1.001"), kp("D1.2.1.001"), kp("D1.2.1.002"))
        val tree = CatalogTree.build(kps)
        val ids = CatalogTree.kpIdsOf(CatalogScope.ChapterScope("D1.2"), tree)
        assertThat(ids).containsExactly("D1.2.1.001", "D1.2.1.002")
    }

    @Test
    fun `单知识点范围只取它自己`() {
        val tree = CatalogTree.build(listOf(kp("D1.1.1.001"), kp("D1.1.1.002")))
        assertThat(CatalogTree.kpIdsOf(CatalogScope.KpScope("D1.1.1.002"), tree))
            .containsExactly("D1.1.1.002")
    }

    @Test
    fun `不存在的范围返回空而不是抛异常`() {
        val tree = CatalogTree.build(listOf(kp("D1.1.1.001")))
        assertThat(CatalogTree.kpIdsOf(CatalogScope.ChapterScope("D9.9"), tree)).isEmpty()
        assertThat(CatalogTree.kpIdsOf(CatalogScope.DomainScope(Domain.D8), tree)).isEmpty()
    }

    @Test
    fun `空输入返回空树`() {
        assertThat(CatalogTree.build(emptyList())).isEmpty()
    }

    @Test
    fun `章名映射生效且缺失时回退为章号`() {
        val labels = mapOf("D1.1" to "Python 语言核心")
        val tree = CatalogTree.build(
            listOf(kp("D1.1.1.001"), kp("D1.2.1.001"))
        ) { c -> labels[c] ?: c }
        val chapters = tree.single().chapters
        assertThat(chapters[0].label).isEqualTo("Python 语言核心")
        // 未配置的章回退为章号，不抛异常
        assertThat(chapters[1].label).isEqualTo("D1.2")
    }

    @Test
    fun `章号与领域码提取`() {
        assertThat(CatalogTree.chapterOf("D1.4.002.001")).isEqualTo("D1.4")
        assertThat(CatalogTree.domainCodeOf("D1.4.002.001")).isEqualTo("D1")
        // 容错：段数不足时不抛异常
        assertThat(CatalogTree.chapterOf("D1")).isEqualTo("D1")
        assertThat(CatalogTree.domainCodeOf("D1")).isEqualTo("D1")
    }
}
