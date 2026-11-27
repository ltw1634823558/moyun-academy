package com.moyun.academy.core.usecase

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.SrsState
import org.junit.Test

/** 到期卡分摊（P3）：弱项优先、均匀分布、可复现。 */
class ReschedulePlannerTest {

    private val now = 1_800_000_000_000L
    private val day = ReschedulePlanner.DAY_MS

    @Test
    fun `空集合返回空计划`() {
        assertThat(ReschedulePlanner.plan(emptyList(), now, 7)).isEmpty()
    }

    @Test
    fun `掌握度低的卡排在最前面`() {
        val cards = listOf("c_high" to 0.9f, "c_low" to 0.1f, "c_mid" to 0.5f)
        val slots = ReschedulePlanner.plan(cards, now, 3)
        assertThat(slots.map { it.cardId }).containsExactly("c_low", "c_mid", "c_high").inOrder()
    }

    @Test
    fun `均匀分摊到指定天数`() {
        val cards = (1..10).map { "c$it" to 0.5f }
        val slots = ReschedulePlanner.plan(cards, now, 5)
        assertThat(slots).hasSize(10)
        // 第 0 桶给 1 小时缓冲，其余按天递进
        assertThat(slots.take(2).all { it.dueAt == now + 3_600_000L }).isTrue()
        assertThat(slots.drop(2).take(2).all { it.dueAt == now + day }).isTrue()
        assertThat(slots.last().dueAt).isEqualTo(now + 4 * day)
    }

    @Test
    fun `天数至少为一天且不越界`() {
        val cards = (1..3).map { "c$it" to 0.2f }
        assertThat(ReschedulePlanner.plan(cards, now, 0)).hasSize(3)
        assertThat(ReschedulePlanner.plan(cards, now, -5)).hasSize(3)
    }

    @Test
    fun `相同掌握度按 cardId 稳定排序`() {
        val cards = listOf("c3" to 0.4f, "c1" to 0.4f, "c2" to 0.4f)
        val first = ReschedulePlanner.plan(cards, now, 3).map { it.cardId }
        val second = ReschedulePlanner.plan(cards.reversed(), now, 3).map { it.cardId }
        assertThat(first).isEqualTo(second)
        assertThat(first).containsExactly("c1", "c2", "c3").inOrder()
    }

    @Test
    fun `apply 只改动计划内的卡并保留其它字段`() {
        val states = listOf(
            SrsState("c1", repetitions = 3, intervalDays = 6, easeFactor = 2.3f, lapses = 2, dueAt = 100L),
            SrsState("c2", repetitions = 1, intervalDays = 1, easeFactor = 2.5f, lapses = 0, dueAt = 200L)
        )
        val slots = listOf(ReschedulePlanner.Slot("c1", now))
        val updated = ReschedulePlanner.apply(states, slots)
        assertThat(updated).hasSize(1)
        assertThat(updated.first().dueAt).isEqualTo(now)
        assertThat(updated.first().easeFactor).isEqualTo(2.3f)
        assertThat(updated.first().lapses).isEqualTo(2)
    }
}
