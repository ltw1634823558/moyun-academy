package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Rarity
import org.junit.Test

/**
 * P31 养成道具产出规则（设计 9.2）：掉落门槛与突破材料分层。
 */
class ItemEconomyTest {

    @Test
    fun `战斗掉落与金叶子同门槛`() {
        // 胜利 → 礼记
        assertThat(ItemEconomy.battleDrop(win = true, correctCount = 0))
            .containsEntry(ItemCatalog.EXP_S, 1)
        // 未胜利但答对 ≥3 → 礼记（新手期保护，与 LeafEconomy.battleReward 同口径）
        assertThat(ItemEconomy.battleDrop(win = false, correctCount = 3))
            .containsEntry(ItemCatalog.EXP_S, 1)
        // 未胜利且答对 <3 → 不发
        assertThat(ItemEconomy.battleDrop(win = false, correctCount = 2)).isEmpty()
    }

    @Test
    fun `任务随奖每条发书宿敌任务额外发银纹`() {
        assertThat(ItemEconomy.questDrop(isNemesisQuest = false))
            .containsExactly(ItemCatalog.EXP_S, 1)
        assertThat(ItemEconomy.questDrop(isNemesisQuest = true))
            .containsExactly(ItemCatalog.EXP_S, 1, ItemCatalog.JADE_S, 1)
    }

    @Test
    fun `签到发银纹`() {
        assertThat(ItemEconomy.checkinDrop()).containsExactly(ItemCatalog.JADE_S, 1)
    }

    /** P39：中高阶经验书产出挂点（设计 413/9.2）。 */
    @Test
    fun `挑战掉落周挑战发诗经月度攻坚发乐府博闻发金纹`() {
        // 周挑战（主题攻坚 / 主题开卷）→ 诗经 ×1：周节奏匹配中阶书，两条周挑战各一本
        assertThat(ItemEconomy.challengeDrop("wch_2026-W47_D3_correct"))
            .containsExactly(ItemCatalog.EXP_M, 1)
        assertThat(ItemEconomy.challengeDrop("wch_2026-W47_D3_battles"))
            .containsExactly(ItemCatalog.EXP_M, 1)
        // 月挑战「月度攻坚」（答对 300 题）→ 乐府 ×1：月节奏 + 大目标匹配高阶书稀缺度
        assertThat(ItemEconomy.challengeDrop("mch_2026-11_correct"))
            .containsExactly(ItemCatalog.EXP_L, 1)
        // 月挑战「博闻之月」→ 金纹 ×1（P31 口径不变，金纹仍是 UR 突破料唯一稳定出口）
        assertThat(ItemEconomy.challengeDrop("mch_2026-11_breadth"))
            .containsExactly(ItemCatalog.JADE_L, 1)
        // 未知挑战 id 不发任何道具
        assertThat(ItemEconomy.challengeDrop("mch_2026-11_unknown")).isEmpty()
        assertThat(ItemEconomy.challengeDrop("")).isEmpty()
    }

    /** P41：掉落表 → 展示文案（任务/挑战卡奖励行随发道具提示）。 */
    @Test
    fun `掉落文案按中文名与数量拼接`() {
        assertThat(ItemEconomy.dropsText(ItemEconomy.questDrop(false))).isEqualTo("礼记×1")
        assertThat(ItemEconomy.dropsText(ItemEconomy.questDrop(true)))
            .isEqualTo("礼记×1 + 银纹玉樱×1")
        assertThat(ItemEconomy.dropsText(ItemEconomy.challengeDrop("wch_2026-W47_D3_correct")))
            .isEqualTo("诗经×1")
        assertThat(ItemEconomy.dropsText(ItemEconomy.challengeDrop("mch_2026-11_correct")))
            .isEqualTo("乐府×1")
        assertThat(ItemEconomy.dropsText(ItemEconomy.challengeDrop("mch_2026-11_breadth")))
            .isEqualTo("金纹玉樱×1")
        // 空掉落（未知挑战 id）→ 空文案，UI 不追加显示
        assertThat(ItemEconomy.dropsText(emptyMap())).isEmpty()
    }

    @Test
    fun `突破材料分层UR用金纹其余用银纹`() {
        assertThat(ItemCatalog.jadeFor(Rarity.R)).isEqualTo(ItemCatalog.JADE_S)
        assertThat(ItemCatalog.jadeFor(Rarity.SR)).isEqualTo(ItemCatalog.JADE_S)
        assertThat(ItemCatalog.jadeFor(Rarity.SSR)).isEqualTo(ItemCatalog.JADE_S)
        assertThat(ItemCatalog.jadeFor(Rarity.UR)).isEqualTo(ItemCatalog.JADE_L)
    }

    @Test
    fun `突破材料缺口提示按优先级`() {
        // 碎片不够优先提示碎片
        assertThat(
            ItemEconomy.breakthroughBlocker(Rarity.SR, 0, fragmentsOwned = 10, jadeOwned = 5, fragmentsNeeded = 30, jadeNeeded = 1)
        ).contains("碎片不足")
        // 碎片够、玉樱不够 → 提示玉樱名（银纹）
        assertThat(
            ItemEconomy.breakthroughBlocker(Rarity.SSR, 1, fragmentsOwned = 50, jadeOwned = 0, fragmentsNeeded = 50, jadeNeeded = 2)
        ).contains("银纹玉樱不足")
        // UR 缺口提示金纹
        assertThat(
            ItemEconomy.breakthroughBlocker(Rarity.UR, 0, fragmentsOwned = 30, jadeOwned = 0, fragmentsNeeded = 30, jadeNeeded = 1)
        ).contains("金纹玉樱不足")
        // 材料齐全
        assertThat(
            ItemEconomy.breakthroughBlocker(Rarity.R, 0, fragmentsOwned = 30, jadeOwned = 1, fragmentsNeeded = 30, jadeNeeded = 1)
        ).isNull()
    }

    @Test
    fun `经验书数值为设计量级`() {
        val c = BalanceConfig.Default
        assertThat(ItemCatalog.expOf(ItemCatalog.EXP_S, c)).isEqualTo(600)
        assertThat(ItemCatalog.expOf(ItemCatalog.EXP_M, c)).isEqualTo(5000)
        assertThat(ItemCatalog.expOf(ItemCatalog.EXP_L, c)).isEqualTo(30000)
        assertThat(ItemCatalog.expOf(ItemCatalog.JADE_S, c)).isEqualTo(0) // 玉樱不是经验书
    }
}
