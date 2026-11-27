package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.GrowthEvent
import org.junit.Test

/** 技能等级规则单测（设计 9.1 / 17.3 / P2-4）。纯 JVM。 */
class SkillRulesTest {

    @Test
    fun `技能等级由突破派生且封顶`() {
        assertThat(SkillRules.levelFor(0, 6)).isEqualTo(1)
        assertThat(SkillRules.levelFor(1, 6)).isEqualTo(2)
        assertThat(SkillRules.levelFor(6, 6)).isEqualTo(7)
        assertThat(SkillRules.levelFor(99, 6)).isEqualTo(7)
        assertThat(SkillRules.levelFor(-2, 6)).isEqualTo(1)
    }

    @Test
    fun `绝技倍率单调递增且越界钳到末档`() {
        val cfg = BalanceConfig.Default
        assertThat(cfg.skillMultiplier(1)).isEqualTo(1.0f)
        assertThat(cfg.skillMultiplier(7)).isEqualTo(1.90f)
        for (level in 2..7) {
            assertThat(cfg.skillMultiplier(level)).isGreaterThan(cfg.skillMultiplier(level - 1))
        }
        assertThat(cfg.skillMultiplier(0)).isEqualTo(cfg.skillMultiplier(1))
        assertThat(cfg.skillMultiplier(99)).isEqualTo(cfg.skillMultiplier(7))
        // 外部配置可改倍率（P2-6 数值外置），且经 DTO 叠加后仍能读回
        val changed = BalanceConfigDto(skillMultipliers = listOf(1f, 2f, 3f)).applyTo(cfg)
        assertThat(SkillRules.multiplier(changed, 2)).isEqualTo(2f)
    }

    @Test
    fun `跨越里程碑才发解锁事件且降级不发`() {
        val events = SkillRules.eventsFor(1, 3)
        assertThat(events.map { it.type }).containsExactly(
            GrowthEvent.Type.SKILL_LEVEL_UP,
            GrowthEvent.Type.SKILL_UNLOCK,
            GrowthEvent.Type.SKILL_UNLOCK
        ).inOrder()
        assertThat(events.filter { it.type == GrowthEvent.Type.SKILL_UNLOCK }.map { it.message })
            .containsExactly("解锁「真·绝技」", "解锁「技能强化 I」").inOrder()
        assertThat(SkillRules.eventsFor(3, 3)).isEmpty()
        assertThat(SkillRules.eventsFor(4, 3)).isEmpty()
        assertThat(SkillRules.milestoneAt(5)).isEqualTo("技能精通")
        assertThat(SkillRules.milestoneAt(4)).isNull()
    }
}
