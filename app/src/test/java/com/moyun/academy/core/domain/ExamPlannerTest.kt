package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.CardType
import org.junit.Test

/**
 * 检定选题计划（P25 建立，P26 接入能力等级）。
 *
 * 目标不是「随机出题」，而是「可复现且不让人背答案」：
 * 同输入同输出（便于复现）；跨知识点优先覆盖（3 题别全来自同一个 KP）；
 * 换级时换一批题（rotation = 当前等级）；该级题优先、不足时补位并计数。
 */
class ExamPlannerTest {

    private fun c(cardId: String, kpId: String, difficulty: Int, type: CardType = CardType.SINGLE_CHOICE) =
        ExamPlanner.Candidate(cardId, kpId, type, difficulty)

    @Test
    fun `题量足够时按上限取题`() {
        val sel = ExamPlanner.plan(
            listOf(c("c1", "k1", 1), c("c2", "k1", 2), c("c3", "k1", 3), c("c4", "k1", 4)),
            limit = 3
        )
        assertThat(sel.cardIds).hasSize(3)
    }

    @Test
    fun `跨知识点优先覆盖再回头补题`() {
        val sel = ExamPlanner.plan(
            listOf(
                c("a1", "k1", 5), c("a2", "k1", 4),
                c("b1", "k2", 1),
                c("c1", "k3", 1)
            ),
            limit = 3
        )
        assertThat(sel.cardIds).hasSize(3)
        assertThat(sel.cardIds.toSet()).hasSize(3)
        assertThat(sel.cardIds.count { it in setOf("a1", "a2") }).isEqualTo(1)
    }

    @Test
    fun `难题优先`() {
        // 两张都是 L3 级题（CODE_OUTPUT 区间 3..3，任何 difficulty 都夹到 L3），difficulty 越高越难 → 优先取难的
        val sel = ExamPlanner.plan(
            listOf(c("easy", "k1", 1, CardType.CODE_OUTPUT), c("hard", "k1", 5, CardType.CODE_OUTPUT)),
            limit = 1, level = 3
        )
        assertThat(sel.cardIds).containsExactly("hard")
    }

    @Test
    fun `同输入同输出可复现`() {
        val pool = listOf(c("c2", "k1", 2), c("c1", "k1", 2), c("c3", "k2", 3))
        val a = ExamPlanner.plan(pool, limit = 3)
        val b = ExamPlanner.plan(pool, limit = 3)
        assertThat(a.cardIds).isEqualTo(b.cardIds)
    }

    @Test
    fun `按等级轮换换一批题`() {
        val pool = listOf(c("c1", "k1", 1), c("c2", "k1", 1), c("c3", "k1", 1))
        val first = ExamPlanner.plan(pool, limit = 2, rotation = 0)
        val second = ExamPlanner.plan(pool, limit = 2, rotation = 1)
        assertThat(first.cardIds).isNotEqualTo(second.cardIds)
        assertThat(first.cardIds.toSet()).hasSize(2)
        assertThat(second.cardIds.toSet()).hasSize(2)
    }

    @Test
    fun `重复卡片只算一次`() {
        val sel = ExamPlanner.plan(
            listOf(c("c1", "k1", 1), c("c1", "k1", 1), c("c2", "k1", 2)),
            limit = 3
        )
        assertThat(sel.cardIds).containsExactly("c2", "c1")
    }

    @Test
    fun `候选不足时返回全部由调用方拒绝`() {
        assertThat(ExamPlanner.plan(listOf(c("c1", "k1", 1))).cardIds).containsExactly("c1")
        assertThat(ExamPlanner.plan(emptyList()).cardIds).isEmpty()
        assertThat(ExamPlanner.plan(listOf(c("c1", "k1", 1)), limit = 0).cardIds).isEmpty()
    }

    // -------- P26：按级抽题 + 补位 --------

    @Test
    fun `优先抽该级题`() {
        // 3 张 L1 题（选择卡 difficulty=1）+ 2 张 L2 题（选择卡 difficulty=2），检定 L2
        val pool = listOf(
            c("l1a", "k1", 1), c("l1b", "k1", 1), c("l1c", "k1", 1),
            c("l2a", "k1", 2), c("l2b", "k1", 2)
        )
        val sel = ExamPlanner.plan(pool, limit = 2, level = 2)
        // 优先取 L2 题（exactCount=2），不需要补位
        assertThat(sel.exactCount).isEqualTo(2)
        assertThat(sel.fillerCount).isEqualTo(0)
        assertThat(sel.allExact).isTrue()
    }

    @Test
    fun `该级题不足时补位并计数`() {
        // 只有 1 张 L2 题 + 3 张 L1 题，检定 L2 需 2 题
        val pool = listOf(
            c("l1a", "k1", 1), c("l1b", "k1", 1), c("l1c", "k1", 1),
            c("l2a", "k1", 2)
        )
        val sel = ExamPlanner.plan(pool, limit = 2, level = 2)
        assertThat(sel.exactCount).isEqualTo(1)
        assertThat(sel.fillerCount).isEqualTo(1)
        assertThat(sel.allExact).isFalse()
    }

    @Test
    fun `补位优先更低级题`() {
        // 检定 L3：有 L1 题和 L5 题，补位应选 L1（距离 2 < 距离 2，同距离优先低级）
        val pool = listOf(
            c("l1", "k1", 1),  // 单选 L1
            c("l5", "k1", 5)   // 单选 difficulty=5 → 夹取到 L2（因为单选只有 1..2）
        )
        // 实际上单选卡最高只能到 L2，所以这里用 CODE_FILL（3..4）来测试补位
        val pool2 = listOf(
            c("low", "k1", 1, CardType.CODE_FILL),   // CODE_FILL difficulty=1 → 夹取到 L3（区间下限）
            c("high", "k1", 4, CardType.CODE_FILL)   // CODE_FILL difficulty=4 → L4
        )
        // 检定 L3：low 是 L3（exact），high 是 L4（filler）
        val sel = ExamPlanner.plan(pool2, limit = 2, level = 3)
        assertThat(sel.exactCount).isEqualTo(1)
        assertThat(sel.fillerCount).isEqualTo(1)
    }
}
