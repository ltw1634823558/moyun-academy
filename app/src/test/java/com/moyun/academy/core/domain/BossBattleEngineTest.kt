package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.KnowledgePoint
import com.moyun.academy.core.model.Position
import com.moyun.academy.core.model.Scholar
import com.moyun.academy.core.model.SkillType
import com.moyun.academy.core.model.TeamSlot
import org.junit.Test

/**
 * 闯关 BOSS 战对战斗引擎的影响（P8）：倍率只放大敌值，不改学习底线
 * （伤害仍乘 mastery、只有答对才出招），且不传 boss 时行为与改造前一致。
 */
class BossBattleEngineTest {

    private val engine = BattleEngine()
    private val scholar = Scholar(
        id = "s1", name = "测试名士", title = "测试",
        domain = Domain.D3, rarity = com.moyun.academy.core.model.Rarity.SR,
        skillName = "技", skillType = SkillType.SINGLE_TARGET,
        baseHp = 80, baseAtk = 55, baseDef = 8, crit = 0.05f, speed = 20
    )
    private val slots = listOf(TeamSlot("s1", Position.FRONT))
    private val cards = listOf(
        Card(
            cardId = "c1", kpId = "D3.1.1.001", domain = Domain.D3, type = CardType.SINGLE_CHOICE,
            question = "q", options = listOf("A", "B"), correctOptionIndexes = listOf(0),
            explanation = "", difficulty = 3, mastery = 0.5f
        )
    )

    @Test
    fun `不传BOSS时敌值与旧逻辑一致`() {
        val normal = engine.createInitialState(cards, slots, mapOf("s1" to scholar))
        val baseHp = cards.size * BalanceConfig.Default.enemyHpPerCard
        val baseAtk = BalanceConfig.Default.enemyBaseAtk + 3 * BalanceConfig.Default.enemyAtkPerDifficulty
        assertThat(normal.enemyHp).isEqualTo(baseHp)
        assertThat(normal.enemyAtk).isEqualTo(baseAtk)
        assertThat(normal.isBossBattle).isFalse()
        assertThat(normal.bossName).isEmpty()
    }

    @Test
    fun `BOSS倍率放大敌值并写入BOSS信息到状态`() {
        val boss = DomainQuest.BossSpec("忘忧兽", "第 1 关 · 计算机基础", 2.0f, 1.5f)
        val state = engine.createInitialState(cards, slots, mapOf("s1" to scholar), boss = boss)
        val baseHp = cards.size * BalanceConfig.Default.enemyHpPerCard
        val baseAtk = BalanceConfig.Default.enemyBaseAtk + 3 * BalanceConfig.Default.enemyAtkPerDifficulty
        assertThat(state.enemyHp).isEqualTo((baseHp * 2.0f).toInt())
        assertThat(state.enemyAtk).isEqualTo((baseAtk * 1.5f).toInt())
        assertThat(state.isBossBattle).isTrue()
        assertThat(state.bossName).isEqualTo("忘忧兽")
        assertThat(state.bossTitle).isEqualTo("第 1 关 · 计算机基础")
    }

    @Test
    fun `BOSS战答对才出招的底线不变`() {
        val before = engine.createInitialState(cards, slots, mapOf("s1" to scholar))
        val wrong = engine.reduce(before, com.moyun.academy.core.model.BattleEvent.Answer("c1", "s1", false, 1000))
        assertThat(wrong.enemyHp).isEqualTo(before.enemyHp) // 答错不掉血
        val right = engine.reduce(before, com.moyun.academy.core.model.BattleEvent.Answer("c1", "s1", true, 1000))
        assertThat(right.enemyHp).isLessThan(before.enemyHp) // 答对才掉血
    }
}
