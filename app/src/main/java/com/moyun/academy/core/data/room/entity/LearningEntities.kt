package com.moyun.academy.core.data.room.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room 实体：知识点 / 前置依赖 / 卡片 / SRS / 卡组（设计方案 16.2）。
 * 领域枚举以 Int 存储，由 Repository 在边界处转换，保持 core-model 纯 Kotlin。
 */

@Entity(
    tableName = "knowledge_points",
    indices = [Index("domainPath")]
)
data class KnowledgePointEntity(
    @PrimaryKey val kpId: String,
    val domainPath: String,
    val title: String,
    val statement: String,
    val targetLevel: Int,
    val difficulty: Int,
    val mastery: Float,
    val currentLevel: Int,
    val sourceRef: String,
    /**
     * P24：该知识点的掌握度里程碑（首次达 80%）奖励是否已发放。
     * 用一列布尔而不是账本表：设计只要「不重复发」，不需要来源明细；
     * 加列可走 `ALTER TABLE ADD COLUMN`，比新建表 + 迁移搬数据轻得多。
     */
    val leafMilestoneAwarded: Boolean = false,
    val sortOrder: Int = 0
)

/** 前置依赖交叉表；后继 kp_id / 前置 prereq_id 复合主键。入库前拓扑检测环（17.4）。 */
@Entity(
    tableName = "kp_prereq",
    primaryKeys = ["kpId", "prereqId"],
    indices = [Index("prereqId")]
)
data class KpPrereqEntity(
    val kpId: String,
    val prereqId: String
)

/** 卡片。type=C1..C9 用 Int(0..8) 存储；extra_json 存题型专有字段（JSON）。 */
@Entity(
    tableName = "cards",
    indices = [Index("kpId"), Index("status"), Index("status", "kpId")]
)
@kotlinx.serialization.Serializable
data class CardEntity(
    @PrimaryKey val cardId: String,
    val kpId: String,
    val type: Int,
    val question: String,
    val answer: String,
    val explanation: String,
    val difficulty: Int,
    val extraJson: String,
    val sourceRef: String,
    val status: Int,               // 0 草稿 / 1 发布 / 2 待修 / 3 历史归档
    val generatedBy: String?,
    val version: Int,
    val updatedAt: Long,
    /** P33：设计 13.4 可追溯字段——生成时的提示词版本，内容包卡片为 null。 */
    val promptVersion: String? = null,
    /** P33：生成时刻（epoch ms），内容包卡片为 0。 */
    val generatedAt: Long = 0L
)

data class DiagnosisCardRow(val cardId: String, val kpId: String, val type: Int)

/** SRS 状态，与卡 1:1。 */
@Entity(
    tableName = "srs_states",
    indices = [Index("dueDate")]
)
data class SrsStateEntity(
    @PrimaryKey val cardId: String,
    val ease: Float,
    val intervalDays: Int,
    val repetitions: Int,
    val dueDate: Long,
    val lapses: Int
)

/**
 * 自选卡组（P22，设计方案 19 节 DeckEditorScreen / 2.2「专项突破：自选卡组」）。
 *
 * 表从 P0 就建好了，但一直**没有任何 DAO 读写它**——直到 P22 才真正落地。
 * 同一批改动里把 `deck_card`（卡级关联）换成 [DeckKpEntity]（知识点级关联）：
 * 内容包会持续补卡，卡级集合会把同一知识点后续新增的卡漏在组外；
 * 而用户心智里的「进程调度」本来就是一个知识点，不是某一张卡。
 *
 * v10 修正：上面那条取舍对「整章/整领域塞进卡组」成立，但对
 * 「我就想反复练这三道题的错法」不成立——用户明确点名了题目本身。
 * 因此两种成员并存：知识点成员（动态展开为卡）+ 题目成员（钉死具体卡）。
 */
@Entity(tableName = "decks")
data class DeckEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long
)

/** 卡组 ↔ 知识点（多对多）。卡组成员只用知识点表达，卡片在开战时按 KP 动态取。 */
@Entity(
    tableName = "deck_kp",
    primaryKeys = ["deckId", "kpId"],
    indices = [Index("kpId")]
)
data class DeckKpEntity(
    val deckId: String,
    val kpId: String
)

/**
 * 卡组 ↔ 单道题（v10 新增）。
 *
 * 与 [DeckKpEntity] 并存而非替代：知识点成员解决「这一章都要练」，
 * 题目成员解决「就这几道」。开战时取并集再去重。
 */
@Entity(
    tableName = "deck_card",
    primaryKeys = ["deckId", "cardId"],
    indices = [Index("cardId")]
)
data class DeckCardEntity(
    val deckId: String,
    val cardId: String
)

/**
 * 手动加入错题本的卡（v10 新增）。
 *
 * 错题本原来是纯派生的：`srs_states.lapses > 0` 即错题，答对重练后自动移出。
 * 这保住了 SRS 数据诚实性，但漏了用户的真实需求——「这题我现在做对了，
 * 但它很容易忘，我要盯着它」。手动加入是显式意图，因此单独存一张表：
 *  - 自动项（lapses>0）仍只能靠答对移出（不提供手动删除，保护 SRS 口径）；
 *  - 手动项（本表）可随时移出，删这张表的行不影响任何 SRS 数据。
 */
@Entity(tableName = "manual_wrong")
data class ManualWrongEntity(
    @PrimaryKey val cardId: String,
    val addedAt: Long
)
