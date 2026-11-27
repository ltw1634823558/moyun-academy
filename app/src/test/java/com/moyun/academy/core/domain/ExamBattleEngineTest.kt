package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import org.junit.Test

/**
 * 检定战斗的结束条件（P25）。
 *
 * 真机发现：检定沿用「敌方血量归零即胜」时，高练度名士两题就把 3 题的血条打空，
 * 第 3 题根本没出，结果按 2/3 判「未全对」——玩家明明全对也过不了检定。
 * 检定必须只看「题是否都答完 / 是否全对」。
 */
class ExamBattleEngineTest {

    private val engine = BattleEngine(BalanceConfig.Default)

    private fun card(id: String) = Card(
        cardId = id, kpId = "D3.1.1.001", domain = Domain.D3, type = CardType.SINGLE_CHOICE,
        question = "题:$id", options = listOf("A", "B"), correctOptionIndexes = listOf(0),
        explanation = "", difficulty = 2, mastery = 0.9f
    )

    /** 高攻名士：保证两题就能打空 3 张卡的血条。 */
    private fun strongScholar() = Scholar(
        id = "s1", name = "s1", title = "学科", domain = Domain.D3, rarity = Rarity.UR,
        skillName = "技", skillType = SkillType.AREA,
        baseHp = 500, baseAtk = 400, baseDef = 10, crit = 0f, speed = 100
    ).copy(level = 20, rank = 2, breakthrough = 3, starLevel = 4)

    private fun examState(total: Int = 3): BattleState {
        val cards = (1..total).map { card("c$it") }
        val s = strongScholar()
        val base = engine.createInitialState(cards, listOf(TeamSlot(s.id, Position.FRONT)), mapOf(s.id to s))
        return base.copy(exam = ExamSpec(kind = ExamSpec.Kind.KP_LEVEL, kpId = "D3.1.1.001", title = "检定"))
    }

    private fun answer(state: BattleState, index: Int, correct: Boolean): BattleState {
        val card = state.cards[index]
        return engine.reduce(
            state,
            BattleEvent.Answer(cardId = card.cardId, scholarId = "s1", correct = correct, costMs = 5000)
        )
    }

    @Test
    fun `敌人血被打空也要把题出完`() {
        var s = examState()
        s = answer(s, 0, correct = true)
        // 第一题伤害远超 3 题总血量
        assertThat(s.enemyHp).isEqualTo(0)
        assertThat(s.phase).isEqualTo(BattlePhase.QUESTION_SHOW)
        assertThat(s.currentIndex).isEqualTo(1)
        assertThat(s.result).isNull()

        s = answer(s, 1, correct = true)
        assertThat(s.currentIndex).isEqualTo(2)
        assertThat(s.result).isNull()
    }

    @Test
    fun `全对才判胜并结算`() {
        var s = examState()
        s = answer(s, 0, true)
        s = answer(s, 1, true)
        s = answer(s, 2, true)

        assertThat(s.phase).isEqualTo(BattlePhase.BATTLE_WIN)
        val r = s.result!!
        assertThat(r.win).isTrue()
        assertThat(r.correct).isEqualTo(3)
        assertThat(r.total).isEqualTo(3)
        assertThat(PromotionRules.passed(r.correct, r.total)).isTrue()
    }

    @Test
    fun `答错一题则检定不通过`() {
        var s = examState()
        s = answer(s, 0, true)
        s = answer(s, 1, false)
        s = answer(s, 2, true)

        assertThat(s.phase).isEqualTo(BattlePhase.BATTLE_LOSE)  // 题答完了，但没有全对
        val r = s.result!!
        assertThat(r.win).isFalse()
        assertThat(r.correct).isEqualTo(2)
        assertThat(PromotionRules.passed(r.correct, r.total)).isFalse()
    }

    @Test
    fun `普通战斗仍然按敌方血量判胜`() {
        val cards = (1..2).map { card("c$it") }
        val s = strongScholar()
        val base = engine.createInitialState(cards, listOf(TeamSlot(s.id, Position.FRONT)), mapOf(s.id to s))
        val after = answer(base, 0, correct = true)

        assertThat(after.enemyHp).isEqualTo(0)
        assertThat(after.phase).isEqualTo(BattlePhase.BATTLE_WIN)   // 无 exam：照旧以血量定胜负
    }
}
