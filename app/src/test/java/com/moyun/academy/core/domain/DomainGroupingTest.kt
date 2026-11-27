package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint
import org.junit.Test

/**
 * 领域聚类工具单测（P19-L）。
 *
 * 这个工具是为了收口「UI 把领域名单写死」这一类缺陷——全项目曾出现五处，每处都表现为
 * 「内容进了库但页面看不到」。把它抽成纯函数后，至少能保证：只要调用方用了它，
 * 领域集合就一定是数据驱动的、顺序一定的、不含空组的。
 */
class DomainGroupingTest {

    private fun kp(id: String, domain: Domain, mastery: Float = 0f) = KnowledgePoint(
        kpId = id, domain = domain, title = "KP $id", statement = "能说明",
        difficulty = 2, targetLevel = 3, currentLevel = 1,
        mastery = mastery, sourceRef = "https://example.com"
    )

    @Test
    fun `空输入返回空列表而不是回退到默认领域`() {
        assertThat(DomainGrouping.presentDomains(emptyList())).isEmpty()
        assertThat(DomainGrouping.groupByDomain(emptyList())).isEmpty()
    }

    @Test
    fun `只列出实际出现过的领域且按 ordinal 升序`() {
        val kps = listOf(
            kp("a", Domain.D6), kp("b", Domain.D2), kp("c", Domain.D6), kp("d", Domain.D3)
        )
        // D2 < D3 < D6（枚举声明顺序）
        assertThat(DomainGrouping.presentDomains(kps))
            .containsExactly(Domain.D2, Domain.D3, Domain.D6).inOrder()
    }

    @Test
    fun `未出现的领域不会凭空出现`() {
        val kps = listOf(kp("a", Domain.D3))
        val domains = DomainGrouping.presentDomains(kps)
        assertThat(domains).containsExactly(Domain.D3)
        assertThat(domains).doesNotContain(Domain.D2)
        assertThat(domains).doesNotContain(Domain.D6)
    }

    @Test
    fun `分组结果不含空组`() {
        val kps = listOf(kp("a", Domain.D2), kp("b", Domain.D3))
        val groups = DomainGrouping.groupByDomain(kps)
        assertThat(groups).hasSize(2)
        assertThat(groups.all { it.second.isNotEmpty() }).isTrue()
    }

    @Test
    fun `分组内元素保持原顺序`() {
        val kps = listOf(kp("a", Domain.D3), kp("b", Domain.D3), kp("c", Domain.D3))
        val group = DomainGrouping.groupByDomain(kps).single().second
        assertThat(group.map { it.kpId }).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `mapByDomain 让调用方只关心聚合逻辑`() {
        val kps = listOf(
            kp("a", Domain.D2, mastery = 0.8f),
            kp("b", Domain.D2, mastery = 0.2f),
            kp("c", Domain.D6, mastery = 1.0f)
        )
        val result = DomainGrouping.mapByDomain(kps) { d, group ->
            d.code to group.count { it.mastery >= 0.8f }
        }
        assertThat(result).containsExactly("D2" to 1, "D6" to 1).inOrder()
    }

    @Test
    fun `乱序输入产出稳定结果`() {
        val a = listOf(kp("a", Domain.D6), kp("b", Domain.D2), kp("c", Domain.D3))
        val b = listOf(kp("c", Domain.D3), kp("a", Domain.D6), kp("b", Domain.D2))
        assertThat(DomainGrouping.presentDomains(a))
            .isEqualTo(DomainGrouping.presentDomains(b))
        assertThat(DomainGrouping.groupByDomain(a).map { it.first })
            .isEqualTo(DomainGrouping.groupByDomain(b).map { it.first })
    }

    @Test
    fun `presentDomains 与 groupByDomain 的领域集合一致`() {
        // 两个 API 若给出不同的领域集合，调用方就会看到不一致的 UI
        val kps = listOf(
            kp("a", Domain.D2), kp("b", Domain.D6), kp("c", Domain.D2), kp("d", Domain.D3)
        )
        assertThat(DomainGrouping.presentDomains(kps))
            .isEqualTo(DomainGrouping.groupByDomain(kps).map { it.first })
    }
}