package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint
import org.junit.Test

/**
 * 领域闯关（P8）：章节聚合、逐章解锁、星级阈值、BOSS 强度上限。
 * 纯 JVM，锁死「关卡不依赖新增 Room 表」这一设计约束。
 */
class DomainQuestTest {

    private fun kp(id: String, domain: Domain = Domain.D3, difficulty: Int = 2) = KnowledgePoint(
        kpId = id, domain = domain, title = id, statement = id, difficulty = difficulty,
        targetLevel = 3, currentLevel = 1, mastery = 0f, sourceRef = "http://local"
    )

    private fun card(id: String, kpId: String, domain: Domain = Domain.D3) = Card(
        cardId = id, kpId = kpId, domain = domain, type = CardType.SINGLE_CHOICE,
        question = id, options = listOf("A", "B"), correctOptionIndexes = listOf(0),
        explanation = "", difficulty = 2, mastery = 0.5f
    )

    // ---------- 章节解析 ----------

    @Test
    fun `章节号从kp_id第二段解析`() {
        assertThat(DomainQuest.chapterOf("D3.6.1.001")).isEqualTo(6)
        assertThat(DomainQuest.chapterOf("D6.21.1.001")).isEqualTo(21)
    }

    @Test
    fun `非法kp_id解析为null`() {
        assertThat(DomainQuest.chapterOf("bad")).isNull()
        assertThat(DomainQuest.chapterOf("D3.x.1.001")).isNull()
        assertThat(DomainQuest.chapterOf("D3.0.1.001")).isNull()
    }

    @Test
    fun `关卡id生成与反解一致`() {
        val id = DomainQuest.levelId(Domain.D3, 6)
        assertThat(id).isEqualTo("D3-6")
        assertThat(DomainQuest.parseLevelId(id)).isEqualTo(Domain.D3 to 6)
        assertThat(DomainQuest.parseLevelId("bad-id")).isNull()
        assertThat(DomainQuest.parseLevelId("D9-1")).isNull() // 不存在的领域
    }

    // ---------- 关卡聚合 ----------

    @Test
    fun `关卡按领域与章节聚合且稳定排序`() {
        val kps = listOf(
            kp("D6.2.1.001", Domain.D6), kp("D3.2.1.001"),
            kp("D3.1.1.001"), kp("D6.1.1.001", Domain.D6)
        )
        val levels = DomainQuest.buildLevels(kps, emptyList())
        assertThat(levels.map { it.id }).containsExactly("D3-1", "D3-2", "D6-1", "D6-2").inOrder()
    }

    @Test
    fun `关卡统计kp数与卡数`() {
        val kps = listOf(kp("D3.1.1.001"), kp("D3.1.1.002"), kp("D3.1.2.001"))
        val cards = listOf(
            card("c1", "D3.1.1.001"), card("c2", "D3.1.1.001"), card("c3", "D3.1.2.001")
        )
        val level = DomainQuest.buildLevels(kps, cards).single()
        assertThat(level.kpCount).isEqualTo(3)
        assertThat(level.cardCount).isEqualTo(3)
    }

    // ---------- 解锁链 ----------

    @Test
    fun `各领域首关默认解锁`() {
        val levels = listOf(
            DomainQuest.buildLevels(listOf(kp("D3.1.1.001")), emptyList()).single(),
            DomainQuest.buildLevels(listOf(kp("D6.1.1.001", Domain.D6)), emptyList()).single()
        )
        val cleared = emptyMap<String, Int>()
        assertThat(levels.all { DomainQuest.isUnlocked(it, cleared, levels) }).isTrue()
    }

    @Test
    fun `后续关卡需前一关通关才解锁`() {
        val levels = listOf(
            DomainQuest.buildLevels(listOf(kp("D3.1.1.001")), emptyList()).single(),
            DomainQuest.buildLevels(listOf(kp("D3.2.1.001")), emptyList()).single(),
            DomainQuest.buildLevels(listOf(kp("D3.3.1.001")), emptyList()).single()
        )
        assertThat(DomainQuest.isUnlocked(levels[1], emptyMap(), levels)).isFalse()
        assertThat(DomainQuest.isUnlocked(levels[1], mapOf(levels[0].id to 1), levels)).isTrue()
        // 第二关通关不改变第三关的锁定（必须逐章推进）
        assertThat(DomainQuest.isUnlocked(levels[2], mapOf(levels[0].id to 3), levels)).isFalse()
        assertThat(DomainQuest.isUnlocked(levels[2], mapOf(levels[1].id to 1), levels)).isTrue()
    }

    @Test
    fun `跨领域解锁互不牵连`() {
        val levels = listOf(
            DomainQuest.buildLevels(listOf(kp("D3.1.1.001")), emptyList()).single(),
            DomainQuest.buildLevels(listOf(kp("D3.2.1.001")), emptyList()).single(),
            DomainQuest.buildLevels(listOf(kp("D6.1.1.001", Domain.D6)), emptyList()).single(),
            DomainQuest.buildLevels(listOf(kp("D6.2.1.001", Domain.D6)), emptyList()).single()
        )
        // D3 第 1 关通关，不应解锁 D6 第 2 关
        val cleared = mapOf(levels[0].id to 3)
        assertThat(DomainQuest.isUnlocked(levels[1], cleared, levels)).isTrue()
        assertThat(DomainQuest.isUnlocked(levels[2], cleared, levels)).isTrue() // D6 首关
        assertThat(DomainQuest.isUnlocked(levels[3], cleared, levels)).isFalse()
    }

    @Test
    fun `已通关关卡可重刷`() {
        val level = DomainQuest.buildLevels(listOf(kp("D3.1.1.001")), emptyList()).single()
        assertThat(DomainQuest.isUnlocked(level, mapOf(level.id to 1), listOf(level))).isTrue()
    }

    // ---------- 星级 ----------

    @Test
    fun `星级按正确率分档`() {
        assertThat(DomainQuest.starsFor(false, 5, 5)).isEqualTo(0) // 败局不给星
        assertThat(DomainQuest.starsFor(true, 0, 0)).isEqualTo(0)  // 无作答不给星
        assertThat(DomainQuest.starsFor(true, 5, 2)).isEqualTo(1)
        assertThat(DomainQuest.starsFor(true, 5, 3)).isEqualTo(2)
        assertThat(DomainQuest.starsFor(true, 5, 4)).isEqualTo(2)
        assertThat(DomainQuest.starsFor(true, 5, 5)).isEqualTo(3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `非法星级阈值被拒绝`() {
        DomainQuest.StarRules(threeStar = 0.5f, twoStar = 0.8f)
    }

    // ---------- BOSS 强度 ----------

    @Test
    fun `BOSS强度随章节递增但有上限`() {
        fun spec(chapter: Int) = DomainQuest.bossSpec(
            DomainQuest.buildLevels(listOf(kp("D6.$chapter.1.001", Domain.D6)), emptyList()).single()
        )
        assertThat(spec(1).hpMultiplier).isEqualTo(1f)
        assertThat(spec(1).atkMultiplier).isEqualTo(1f)
        assertThat(spec(5).hpMultiplier).isGreaterThan(spec(1).hpMultiplier)
        assertThat(spec(21).hpMultiplier).isWithin(0.001f).of(2.2f)  // 1 + 20*0.06 = 2.2 封顶
        assertThat(spec(21).atkMultiplier).isWithin(0.001f).of(1.6f) // 1 + 20*0.03 = 1.6 封顶
    }

    @Test
    fun `BOSS名字按领域意象轮转`() {
        assertThat(DomainQuest.bossName(Domain.D3, 1)).isNotEqualTo(DomainQuest.bossName(Domain.D6, 1))
        assertThat(DomainQuest.bossName(Domain.D3, 1)).isNotEqualTo(DomainQuest.bossName(Domain.D3, 2))
    }
}
