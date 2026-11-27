package com.moyun.academy.core.data.room.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Room 实体：名士 / 擅长KP / 养成进度 / 卡池 / 抽卡记录 / 货币 / 保底 / 编队 / AI配置（16.2 v1.1/v1.2）。
 * 稀有度 Int：3=R / 4=SR / 5=SSR / 6=UR；archetype Int：1 学科本体 / 2 分支 / 3 先贤。
 */

@Entity(
    tableName = "scholars",
    indices = [Index("mainDomain"), Index("rarity")]
)
data class ScholarEntity(
    @PrimaryKey val scholarId: String,
    val name: String,
    val archetype: Int,
    val rarity: Int,
    val mainDomain: String,
    val subDomain: String,
    val skillType: Int,
    val baseHp: Int,
    val baseAtk: Int,
    val baseDef: Int,
    val skillId: String,
    val crit: Float = 0f,
    val speed: Int = 100,
    val artKey: String = "",
    val paletteSeed: Int = 0,
    val biography: String = ""
)

/** 名士—知识点擅长交叉表。 */
@Entity(
    tableName = "scholar_kp",
    primaryKeys = ["scholarId", "kpId"],
    indices = [Index("kpId")]
)
data class ScholarKpEntity(
    val scholarId: String,
    val kpId: String
)

/** 名士养成状态 1:1：等级/阶/突破/好感/碎片/星级。 */
@Entity(tableName = "scholar_progress")
@Serializable
data class ScholarProgressEntity(
    @PrimaryKey val scholarId: String,
    val owned: Boolean = false,
    val level: Int = 1,
    val rank: Int = 0,
    val breakthrough: Int = 0,
    /** P34：技能等级，随突破提升；v7 旧档由 MIGRATION_7_8 回填 breakthrough+1。 */
    val skillLevel: Int = 1,
    val affinity: Int = 0,
    val fragments: Int = 0,
    val starLevel: Int = 1,
    val exp: Int = 0,
    val equippedCount: Int = 0     // 升阶用装备位（建议 6 件）
)

/** 卡池。isOpen 初始且恒为 true——禁止任何解锁逻辑（11A.3 / 第30节）。 */
@Entity(tableName = "gacha_pools")
data class GachaPoolEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: Int,                 // 0 常驻 / 1 领域 / 2 新手
    val domain: String? = null,
    val isOpen: Boolean = true
)

/** 池内名士及权重。 */
@Entity(
    tableName = "pool_scholar",
    primaryKeys = ["poolId", "scholarId"],
    indices = [Index("scholarId")]
)
data class PoolScholarEntity(
    val poolId: String,
    val scholarId: String,
    val weight: Int
)

@Entity(
    tableName = "draw_records",
    indices = [Index("poolId"), Index("drawnAt")]
)
data class DrawRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val poolId: String,
    val scholarId: String,
    val isDuplicate: Boolean,
    val drawnAt: Long
)

/** 货币余额：花诏令(token, 单抽) / 金叶子(leaf, 十连)。 */
@Entity(tableName = "currency")
@Serializable
data class CurrencyEntity(
    @PrimaryKey val userId: String = "default",
    val token: Int = 300,
    /**
     * P24：金叶子（十连货币）。默认不再是 0——[com.moyun.academy.core.domain.LeafEconomy.WELCOME_GRANT]
     * 是开服礼，老库由 MIGRATION_3_4 补齐，新建库直接拿默认值，两条路径结果一致。
     */
    val leaf: Int = com.moyun.academy.core.domain.LeafEconomy.WELCOME_GRANT
)

/** 每池独立保底计数。 */
@Entity(tableName = "pity_counter")
@Serializable
data class PityCounterEntity(
    @PrimaryKey val poolId: String,
    val sinceSsr: Int = 0,
    val newbiePulls: Int = 0,
    val newbieGotSsr: Boolean = false,
    val newbieGotUr: Boolean = false
)

/** 战斗编队快照：站位 FRONT/BACK + index。 */
@Entity(
    tableName = "team_members",
    primaryKeys = ["battleId", "scholarId"]
)
data class TeamMemberEntity(
    val battleId: String,
    val scholarId: String,
    val position: Int,             // 0 FRONT / 1 BACK
    val index: Int
)

/**
 * AI 配置镜像（16.2 v1.2）：权威源为加密 DataStore，Room 仅存展示用镜像。
 * api_key 绝不存此表、不进备份。
 */
@Entity(tableName = "ai_model_config")
data class AiModelConfigEntity(
    @PrimaryKey val id: Int = 1,
    val aiEnabled: Boolean = false,
    val baseUrl: String = "",
    val model: String = "",
    val timeoutMs: Int = 30000,
    val temperature: Double = 0.3
)
