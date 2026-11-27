package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Achievement

/**
 * 成就与周挑战（P2-5）。
 *
 * 纯函数：输入「当前统计快照 + 已有成就 + 定义表」，输出更新后的成就列表与新解锁项。
 * 不访问数据库、不取系统时间（now 由调用方注入），便于单测与复现。
 */

/** 统计快照：由 AchievementService 从 Room 汇总后传入。 */
data class AchievementSnapshot(
    val totalBattles: Int = 0,
    val wins: Int = 0,
    val totalCorrect: Int = 0,
    val bestCombo: Int = 0,
    val perfectBattles: Int = 0,
    val totalDraws: Int = 0,
    val masteredKps: Int = 0,
    val maxStar: Int = 0,
    val longestStreak: Int = 0,   // P16：历史最长连续复习天数（P15 HabitEngine 派生）；里程碑成就用「曾达成」语义，进度单调不回退
    val weekCorrect: Int = 0,
    val weekBattles: Int = 0,
    // ---- P30：设计 11 节「首次点亮某领域 L4 / 单领域 100 KP / 图鉴收集」----
    val maxKpLevel: Int = 0,      // 全库知识点当前最高 level（P25 检定升阶产物）
    val maxDomainLit: Int = 0,    // 单领域点亮（mastery ≥ 0.8）KP 数的最大值
    val cardsCollected: Int = 0   // 卡牌收录：battle_answers 中答过 ≥1 次的 distinct 卡数
)

/** 成就定义：metric 为「从快照取当前进度」的纯函数。 */
data class AchievementDef(
    val id: String,
    val title: String,
    val description: String,
    val target: Int,
    val rewardToken: Int,
    val weekly: Boolean = false,
    val metric: (AchievementSnapshot) -> Int
)

data class AchievementUpdate(
    val items: List<Achievement>,
    val newlyUnlocked: List<Achievement>
)

object AchievementCatalog {

    /** 长期成就（不重置）。 */
    fun permanent(): List<AchievementDef> = listOf(
        AchievementDef(
            id = "ach_first_win", title = "初战告捷", description = "首次战胜遗忘怪兽",
            target = 1, rewardToken = 20, metric = { it.wins }
        ),
        AchievementDef(
            id = "ach_battles_10", title = "十战不辍", description = "累计完成 10 场战斗",
            target = 10, rewardToken = 40, metric = { it.totalBattles }
        ),
        AchievementDef(
            id = "ach_correct_50", title = "积学五十", description = "累计答对 50 道题",
            target = 50, rewardToken = 40, metric = { it.totalCorrect }
        ),
        AchievementDef(
            id = "ach_combo_5", title = "一气呵成", description = "单场达成 5 连击",
            target = 5, rewardToken = 30, metric = { it.bestCombo }
        ),
        AchievementDef(
            id = "ach_perfect", title = "无一失手", description = "单场全部答对并获胜",
            target = 1, rewardToken = 60, metric = { it.perfectBattles }
        ),
        AchievementDef(
            id = "ach_draw_10", title = "广结名士", description = "累计结交 10 次",
            target = 10, rewardToken = 40, metric = { it.totalDraws }
        ),
        AchievementDef(
            id = "ach_mastery_10", title = "点亮十点", description = "10 个知识点掌握度达到 0.8",
            target = 10, rewardToken = 60, metric = { it.masteredKps }
        ),
        AchievementDef(
            id = "ach_star_3", title = "登堂入室", description = "任一名士进化到 3 星",
            target = 3, rewardToken = 80, metric = { it.maxStar }
        ),
        AchievementDef(
            id = "ach_streak_7", title = "七日不辍", description = "曾连续 7 天坚持复习（用功不断档）",
            target = 7, rewardToken = 100, metric = { it.longestStreak }
        ),
        // ---- P30：设计 11 节成就条目补全（L4 / 单域 100 KP）+ 图鉴收集 ----
        AchievementDef(
            id = "ach_kp_l4", title = "登峰造极", description = "任一知识点首次点亮 L4（检定升阶）",
            target = 4, rewardToken = 120, metric = { it.maxKpLevel }
        ),
        AchievementDef(
            id = "ach_domain_100", title = "专精一域", description = "单个领域点亮 100 个知识点",
            target = 100, rewardToken = 150, metric = { it.maxDomainLit }
        ),
        AchievementDef(
            id = "ach_cards_200", title = "集录初窥", description = "图鉴收录 200 张卡牌（答过即收录）",
            target = 200, rewardToken = 60, metric = { it.cardsCollected }
        ),
        AchievementDef(
            id = "ach_cards_1000", title = "图鉴千卡", description = "图鉴收录 1000 张卡牌",
            target = 1000, rewardToken = 200, metric = { it.cardsCollected }
        )
    )

    /**
     * 本周挑战：id 带周键（如 week_2026W47_correct），每周生成新行、进度自然从 0 开始，
     * 旧周记录保留为历史，无需额外「重置」逻辑。
     */
    fun weekly(weekKey: String): List<AchievementDef> = listOf(
        AchievementDef(
            id = "week_${weekKey}_correct", title = "本周苦读", description = "本周累计答对 50 道题",
            target = 50, rewardToken = 60, weekly = true, metric = { it.weekCorrect }
        ),
        AchievementDef(
            id = "week_${weekKey}_battles", title = "本周勤修", description = "本周完成 5 场战斗",
            target = 5, rewardToken = 40, weekly = true, metric = { it.weekBattles }
        )
    )

    fun all(weekKey: String): List<AchievementDef> = permanent() + weekly(weekKey)
}

object AchievementEngine {

    fun evaluate(
        defs: List<AchievementDef>,
        snapshot: AchievementSnapshot,
        existing: List<Achievement>,
        now: Long
    ): AchievementUpdate {
        val byId = existing.associateBy { it.id }
        val items = mutableListOf<Achievement>()
        val newly = mutableListOf<Achievement>()

        defs.forEach { def ->
            val prev = byId[def.id]
            val raw = def.metric(snapshot).coerceAtLeast(0)
            val progress = raw.coerceAtMost(def.target)
            val wasUnlocked = prev?.unlocked == true
            val unlocked = wasUnlocked || raw >= def.target

            val entity = Achievement(
                id = def.id,
                title = def.title,
                description = def.description,
                target = def.target,
                progress = progress,
                unlocked = unlocked,
                // 已解锁的保留原始解锁时间，避免重复发奖与时间抖动
                unlockedAt = when {
                    wasUnlocked -> prev?.unlockedAt ?: now
                    unlocked -> now
                    else -> 0L
                }
            )
            items += entity
            if (unlocked && !wasUnlocked) newly += entity
        }
        return AchievementUpdate(items, newly)
    }
}
