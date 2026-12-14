package com.moyun.academy.core.data.room.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Room 实体：作答记录 / 用户档案 / 内容包（裁剪重构后）。
 *
 * 已移除：battle_logs（场次汇总由 battle_answers 按 sessionId 聚合）、
 * player_state、achievements、daily_quests、challenges、player_items。
 */

/**
 * 逐题作答明细。
 *
 * `battleId` 语义为**会话标识**（sessionId）：一次答题会话内所有题共用一个值，
 * 统计页按它 GROUP BY 得出「场次 / 每场正确率」。列名沿用历史命名，避免迁移改表。
 */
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
    val grade: Int,
    val answeredAt: Long
)

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val userId: String = "default",
    val name: String = "书院主人",
    val createdAt: Long = 0L
)

/** 已导入内容包版本，防重复导入。 */
@Entity(tableName = "content_packages")
data class ContentPackageEntity(
    @PrimaryKey val packageId: String,
    val schemaVersion: Int,
    val importedAt: Long,
    val kpCount: Int,
    val cardCount: Int,
    @androidx.room.ColumnInfo(defaultValue = "0") val contentVersion: Int = 0
)

@Entity(tableName = "settled_sessions")
data class SettledSessionEntity(@PrimaryKey val sessionId: String, val outcome: String)

@Entity(tableName = "session_draft")
data class SessionDraftEntity(
    @PrimaryKey val id: Int = 1,
    val generation: Long = 0,
    val snapshot: String? = null
)
