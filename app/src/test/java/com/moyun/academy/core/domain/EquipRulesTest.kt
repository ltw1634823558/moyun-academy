package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 装备位与升阶条件（P23）。
 *
 * 这里钉住的核心事实：**名士只绑定 3~4 个擅长知识点，6 件装备永远凑不齐**。
 * 需求件数必须按实际绑定数收敛，否则「升阶」按钮永远是死的（P1~P22 就是这个状态）。
 */
class EquipRulesTest {

    @Test
    fun `掌握度达门槛才计一件且含等号`() {
        assertThat(EquipRules.equippedSlots(listOf(0.5f))).isEqualTo(1)
        assertThat(EquipRules.equippedSlots(listOf(0.49f))).isEqualTo(0)
        assertThat(EquipRules.equippedSlots(listOf(1f, 0.8f, 0.5f, 0.2f))).isEqualTo(3)
        assertThat(EquipRules.equippedSlots(emptyList())).isEqualTo(0)
    }

    @Test
    fun `需求件数取绑定数与上限的较小者`() {
        assertThat(EquipRules.requiredSlots(boundKpCount = 3, slotCap = 6)).isEqualTo(3)
        assertThat(EquipRules.requiredSlots(boundKpCount = 4, slotCap = 6)).isEqualTo(4)
        assertThat(EquipRules.requiredSlots(boundKpCount = 6, slotCap = 6)).isEqualTo(6)
        assertThat(EquipRules.requiredSlots(boundKpCount = 9, slotCap = 6)).isEqualTo(6)
    }

    @Test
    fun `没有绑定知识点时按上限要求并由 NO_BINDING 阻断`() {
        assertThat(EquipRules.requiredSlots(boundKpCount = 0, slotCap = 6)).isEqualTo(6)
        val r = EquipRules.evaluate(
            level = 20, levelCap = 20, equipped = 6, required = 6,
            goldOwned = 9999, goldCost = 500, hasBinding = false
        )
        assertThat(r.canRankUp).isFalse()
        assertThat(r.blocker).isEqualTo(EquipRules.Blocker.NO_BINDING)
        assertThat(r.hint()).contains("没有绑定擅长知识点")
    }

    @Test
    fun `判定顺序与引擎一致_等级优先于装备优先于金币`() {
        // 未满级 + 装备不足 + 金币不足 → 报等级（第一个真正卡住的条件）
        val notCapped = EquipRules.evaluate(
            level = 5, levelCap = 20, equipped = 0, required = 4, goldOwned = 0, goldCost = 500
        )
        assertThat(notCapped.blocker).isEqualTo(EquipRules.Blocker.LEVEL_NOT_CAPPED)
        assertThat(notCapped.hint()).contains("上限 20")

        // 满级但装备不足 → 报装备（不能只笼统说「条件未满足」）
        val noEquip = EquipRules.evaluate(
            level = 20, levelCap = 20, equipped = 2, required = 4, goldOwned = 0, goldCost = 500
        )
        assertThat(noEquip.blocker).isEqualTo(EquipRules.Blocker.EQUIP_INCOMPLETE)
        assertThat(noEquip.hint()).contains("2/4")

        // 装备齐但金币不足 → 报金币与差额
        val noGold = EquipRules.evaluate(
            level = 20, levelCap = 20, equipped = 4, required = 4, goldOwned = 120, goldCost = 500
        )
        assertThat(noGold.blocker).isEqualTo(EquipRules.Blocker.GOLD_INSUFFICIENT)
        assertThat(noGold.hint()).contains("需 500")
        assertThat(noGold.hint()).contains("现有 120")
    }

    @Test
    fun `全部满足时可升阶且无提示`() {
        val r = EquipRules.evaluate(
            level = 20, levelCap = 20, equipped = 4, required = 4, goldOwned = 500, goldCost = 500
        )
        assertThat(r.canRankUp).isTrue()
        assertThat(r.hint()).isEmpty()
        assertThat(r.equipped).isEqualTo(4)
        assertThat(r.required).isEqualTo(4)
    }

    @Test
    fun `四件绑定全部掌握则升阶可达_这是 P22 之前做不到的`() {
        // 真实绑定数（sch_net 等名士 3~4 个）下，装备位需求收敛为 4
        val masteries = listOf(0.55f, 0.6f, 0.9f, 0.5f)
        val equipped = EquipRules.equippedSlots(masteries)
        val required = EquipRules.requiredSlots(boundKpCount = masteries.size, slotCap = 6)
        assertThat(equipped).isEqualTo(4)
        assertThat(required).isEqualTo(4)
        assertThat(
            EquipRules.evaluate(20, 20, equipped, required, goldOwned = 600, goldCost = 500).canRankUp
        ).isTrue()
    }
}
