package com.moyun.academy.core.data.room.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Room 实体：战斗记录 / 玩家状态 / 成就 / 每日任务 / 内容包（设计方案 16.2）。
 */

@Entity(
    tableName = "battle_logs",
    indices = [Index("endedAt")]
)
@Serializable
data class BattleLogEntity(
    @PrimaryKey val id: String,
    val startedAt: Long,
    val endedAt: Long,
    val cardCount: Int,
    val correctCount: Int,
    val maxCombo: Int,
    val expGained: Int,
    val result: Int                // 0 败 / 1 胜
)

@Entity(
    tableName = "battle_answers",
    indices = [Index("battleId"), Index("cardId"), Index("answeredAt")]
)
data class BattleAnswerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val battleId: String,
    val cardId: String,
    val correct: Boolean,
    val costMs: Long,
    val grade: Int,                // 0..5，供 SRS
    val answeredAt: Long
)

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val userId: String = "default",
    val name: String = "书院主人",
    val createdAt: Long = 0L
)

/** 玩家（书院）状态：等级/经验/金币/体力/恢复时间/设置快照。 */
@Entity(tableName = "player_state")
@Serializable
data class PlayerStateEntity(
    @PrimaryKey val userId: String = "default",
    val level: Int = 1,
    val exp: Int = 0,
    val gold: Int = 300,
    val stamina: Int = 20,
    val lastStaminaAt: Long = 0L,
    /** P24：上次签到的自然日 00:00 时间戳（0 = 从未签到）。签到按天幂等，靠这一列判重。 */
    val lastCheckinDay: Long = 0L,
    val settingsJson: String = "{}"
)

@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val target: Int,
    val progress: Int = 0,
    val unlocked: Boolean = false,
    val unlockedAt: Long = 0L
)

@Entity(tableName = "daily_quests")
data class DailyQuestEntity(
    @PrimaryKey val id: String,
    val title: String,
    val target: Int,
    val progress: Int = 0,
    val rewardGold: Int = 0,
    val rewardToken: Int = 0,
    val questDate: Long,           // 归属日期（本地日 00:00 时间戳）
    val claimed: Boolean = false
)

/**
 * 周/月挑战（设计 11 节「每周主题」，P30）。
 * id 带周期键（wch_2026W47_D2_correct / mch_2026-11_correct），旧周期行保留为历史
 * （与 achievements 的周行同思路，无需重置逻辑）。主题领域在建行时冻结于 themeDomain。
 */
@Entity(tableName = "challenges")
data class ChallengeEntity(
    @PrimaryKey val id: String,
    val periodKey: String,         // 周键 2026W47 或月键 2026-11
    val periodType: Int,           // 0=周 1=月
    val title: String,
    val description: String,
    val themeDomain: String?,      // 周挑战主题领域（"D2"…）；月挑战为 null
    val target: Int,
    val progress: Int = 0,
    val rewardToken: Int = 0,
    val claimed: Boolean = false,
    val createdAt: Long = 0L
)

/**
 * 养成道具持有（设计 9.2 材料体系，P31）：经验书（礼记/诗经/乐府）与玉樱（银纹/金纹）。
 * 语义同 currency——每用户一行一物，count ≥ 0；物品 id 见 `ItemCatalog`。
 */
@Entity(tableName = "player_items")
@Serializable
data class PlayerItemEntity(
    @PrimaryKey val itemId: String,
    val count: Int = 0
)

/** 已导入内容包版本，防重复导入（16.2）。 */
@Entity(tableName = "content_packages")
data class ContentPackageEntity(
    @PrimaryKey val packageId: String,
    val schemaVersion: Int,
    val importedAt: Long,
    val kpCount: Int,
    val cardCount: Int
)
