package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Rarity
import org.junit.Test

/**
 * P2-6 数值配置外置：JSON 覆盖、非法拦截（裁剪后）。
 *
 * 已移除：依赖 BattleEngine / Scholar / TeamSlot 的战斗公式验证
 * （战斗层随游戏化改造删除，这些断言的对象已不存在）。
 */
class BalanceConfigJsonTest {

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

    @Test
    fun `配置编码后可原样解析`() {
        val json = BalanceConfigJson.encode(BalanceConfig.Default)
        val parsed = BalanceConfigJson.parse(json)
        assertThat(parsed).isEqualTo(BalanceConfig.Default)
    }
}
