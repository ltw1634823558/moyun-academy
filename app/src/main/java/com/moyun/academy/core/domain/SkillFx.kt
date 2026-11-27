package com.moyun.academy.core.domain

import com.moyun.academy.core.model.SkillType

/**
 * P11：名士技能演出的「母题」（纯 Kotlin，零 Android 依赖，可单测）。
 *
 * 5 种 SkillType 各对应一种独立的粒子/镜头演出；UI 层（ui/components/SkillFx.kt）只负责
 * 按母题绘制，颜色/动画时长等表现细节在 UI 层，战斗引擎与领域层不感知任何绘制逻辑。
 *
 * 设计取舍：
 *  - [particleCount] / [durationMs] 是演出参数（不是战斗数值），只影响观感，绝不参与伤害公式；
 *  - [label] 是技能类型的中文标识，供无障碍播报与演出角标复用；
 *  - 未知/null 技能类型回退 [SINGLE_TARGET]，保证演出永不为空。
 */
enum class SkillFxMotif(
    val label: String,
    val particleCount: Int,
    val durationMs: Int
) {
    SLASH("单体·斩", 9, 620),      // SINGLE_TARGET：一道斜向剑气贯穿
    SHOCKWAVE("群攻·荡", 14, 760),  // AREA：多重同心冲击波扩散
    BLOOM("治疗·生", 12, 720),     // HEAL：碧色光点上升绽放
    WARD("护盾·守", 8, 700),       // SHIELD：环形护罩收束/张开
    AURA("辅助·增益", 10, 740);    // SUPPORT：金色符环旋转上升

    companion object {
        /** 引擎写入 BattleFx 的原始 SkillType → 演出母题；null/未知回退单体斩击。 */
        fun of(type: SkillType?): SkillFxMotif = when (type) {
            SkillType.SINGLE_TARGET -> SLASH
            SkillType.AREA -> SHOCKWAVE
            SkillType.HEAL -> BLOOM
            SkillType.SHIELD -> WARD
            SkillType.SUPPORT -> AURA
            else -> SLASH
        }
    }
}
