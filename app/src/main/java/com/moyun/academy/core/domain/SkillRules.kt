package com.moyun.academy.core.domain

import com.moyun.academy.core.model.GrowthEvent

/**
 * 技能等级规则（设计 9.1 突破「提升技能等级与属性」、17.3「技能解锁」、P2-4「技能解锁深化」）。
 *
 * P34 前：突破只加 breakthrough 计数，`skillLevel` 全库零字段，绝技倍率恒为 2.0，
 * 设计承诺的「技能等级上限 / 解锁事件」从未兑现。本对象给出纯函数口径：
 *  - 技能等级由突破次数唯一派生，L1 起步，上限 = maxBreakthrough + 1；
 *  - 等级倍率来自可下载的 [BalanceConfig.skillMultipliers]（数值集中，改配置即改平衡）；
 *  - 跨越 L2/L3/L5 里程碑时发解锁事件，写进 GrowthResult.events 供 UI 呈现。
 *
 * 守住 8.1 底线：这里只影响「已答对攒够怒气」的绝技威力，不改 mastery、不新增答题外伤害入口。
 */
object SkillRules {

    /** 技能里程碑：L2 解锁真绝技、L3 强化、L5 精通。 */
    private val MILESTONES = mapOf(
        2 to "真·绝技",
        3 to "技能强化 I",
        5 to "技能精通"
    )

    /** 由突破次数派生技能等级；旧档回填同公式，避免升级前后口径分裂。 */
    fun levelFor(breakthrough: Int, maxBreakthrough: Int): Int =
        (breakthrough + 1).coerceIn(1, maxBreakthrough + 1)

    fun milestoneAt(level: Int): String? = MILESTONES[level]

    /** 绝技倍率：越界钳到末档，避免旧档或手改数据造成倍率消失。 */
    fun multiplier(config: BalanceConfig, level: Int): Float = config.skillMultiplier(level)

    /**
     * 技能等级变化产生的事件。用区间而非单点，兼容旧档回填后一次跨越多级的情况；
     * 正常突破只会 +1。
     */
    fun eventsFor(previous: Int, next: Int): List<GrowthEvent> {
        if (next <= previous) return emptyList()
        val events = mutableListOf(
            GrowthEvent(GrowthEvent.Type.SKILL_LEVEL_UP, "技能等级 Lv.$previous → Lv.$next")
        )
        for (level in (previous + 1)..next) {
            milestoneAt(level)?.let { name ->
                events += GrowthEvent(GrowthEvent.Type.SKILL_UNLOCK, "解锁「$name」")
            }
        }
        return events
    }
}
