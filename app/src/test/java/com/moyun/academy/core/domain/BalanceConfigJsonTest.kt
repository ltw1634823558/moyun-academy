package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.*
import org.junit.Test

/**
 * P2-6 数值配置外置：JSON 覆盖、非法拦截、下发到战斗公式（TC-P2-05）。
 */
class BalanceConfigJsonTest {

    private fun card(id: String = "c1") = Card(
        cardId = id, kpId = "D3.1.1", domain = Domain.D3, type = CardType.SINGLE_CHOICE,
        question = "题", options = listOf("A", "B"), correctOptionIndexes = listOf(0),
        explanation = "", difficulty = 1, mastery = 0.5f
    )

    private fun scholar() = Scholar(
        id = "s1", name = "s1", title = "学科", domain = Domain.D3, rarity = Rarity.R,
        skillName = "技", skillType = SkillType.SINGLE_TARGET,
        baseHp = 100, baseAtk = 50, baseDef = 10, crit = 0f, speed = 100
    )

    /** 答错一次，返回前台名士实际掉血量。 */
    private fun takenDamage(cfg: BalanceConfig): Int {
        val engine = BattleEngine(cfg)
        val c = card()
        var state = engine.createInitialState(
            listOf(c), listOf(TeamSlot("s1", Position.FRONT)), mapOf("s1" to scholar())
        )
        val before = state.team.first().hp
        state = engine.reduce(state, BattleEvent.Answer(c.cardId, "s1", false, 1_000L))
        return before - state.team.first().hp
    }

    @Test
    fun `只写想改的项其余沿用默认`() {
        val cfg = BalanceConfigJson.parse("""{"enemyBaseAtk": 40}""")
        assertThat(cfg.enemyBaseAtk).isEqualTo(40)
        assertThat(cfg.enemyHpPerCard).isEqualTo(BalanceConfig.Default.enemyHpPerCard)
        assertThat(cfg.masteryScale).isEqualTo(BalanceConfig.Default.masteryScale)
        assertThat(cfg.hpByRarity).isEqualTo(BalanceConfig.Default.hpByRarity)
    }

    @Test
    fun `稀有度键大小写兼容且可局部覆盖`() {
        val cfg = BalanceConfigJson.parse("""{"hpByRarity": {"ur": 300}}""")
        assertThat(cfg.hpByRarity[Rarity.UR]).isEqualTo(300)
        // 未写的 SR 仍保留默认
        assertThat(cfg.hpByRarity[Rarity.SR]).isEqualTo(BalanceConfig.Default.hpByRarity[Rarity.SR])
    }

    @Test
    fun `稀有度概率之和不为1时拒绝`() {
        val error = runCatching { BalanceConfigJson.parse("""{"rateUr": 0.5}""") }.exceptionOrNull()
        assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(error!!.message).contains("概率")
    }

    @Test
    fun `怒气上限小于技能消耗时拒绝`() {
        val error = runCatching {
            BalanceConfigJson.parse("""{"rageMax": 60, "ultimateCost": 100}""")
        }.exceptionOrNull()
        assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    }

    // TC-P2-05：改配置 → 战斗伤害随之变化，且符合公式 ATK × K/(K+DEF)
    @Test
    fun `改敌方基础攻击后受击伤害随之变化`() {
        val base = takenDamage(BalanceConfig.Default)
        val hardened = takenDamage(BalanceConfigJson.parse("""{"enemyBaseAtk": 48}"""))
        val softened = takenDamage(BalanceConfigJson.parse("""{"enemyBaseAtk": 0, "enemyAtkPerDifficulty": 1}"""))

        assertThat(hardened).isGreaterThan(base)
        assertThat(softened).isLessThan(base)
        // 默认：12+1×2=14 → 14×100/(100+8)=12
        assertThat(base).isEqualTo(12)
        // 覆盖：48+1×2=50 → 50×100/108=46
        assertThat(hardened).isEqualTo(46)
    }

    @Test
    fun `配置编码后可原样解析`() {
        val json = BalanceConfigJson.encode(BalanceConfig.Default)
        val parsed = BalanceConfigJson.parse(json)
        assertThat(parsed).isEqualTo(BalanceConfig.Default)
    }
}
