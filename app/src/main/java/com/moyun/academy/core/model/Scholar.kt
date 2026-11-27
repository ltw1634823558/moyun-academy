package com.moyun.academy.core.model

import kotlinx.serialization.Serializable

/**
 * 名士 = 学科拟人角色（11A.1，Q9）。
 * 基础属性按稀有度给上限；实际战力仍受 mastery 系数约束（8.1 底线）。
 */
@Serializable
data class Scholar(
    val id: String,
    val name: String,
    val title: String,              // 称号 / 学科名，如「计算机网络」
    val domain: Domain,
    val rarity: Rarity,
    val skillName: String,
    val skillType: SkillType,
    val baseHp: Int,
    val baseAtk: Int,
    val baseDef: Int,
    val crit: Float,                // 基础暴击率 0..1
    val speed: Int,                 // 先手值
    val initialRage: Int = 0,       // 初始怒气
    val kpIds: List<String> = emptyList(),  // 擅长知识点
    val artKey: String = "",        // 21A.4 资源名索引键，程序化占位期可为空
    val paletteSeed: Int = 0,       // 程序化占位美术的确定性配色种子
    val biography: String = "",     // 知识点传记 / 人设（P0 简要）
    // ---- P23：养成档位（来自 scholar_progress）----
    // 设计方案 9.1「升阶/突破只加属性」需要参战属性才能生效；此前这三项从未进入战斗计算。
    val level: Int = 1,
    val rank: Int = 0,
    val breakthrough: Int = 0,
    /** P34：技能等级（L1~L7），随突破提升，决定绝技倍率；不涨 mastery。 */
    val skillLevel: Int = 1,
    /**
     * P25：掌握度进化星级（1~5）。设计把这条轨定义为「唯一真正提升战力的路径」，
     * 但 P1~P24 里它只喂了「登堂入室」成就，战斗属性完全没算——现在计入 [BattleEngine]。
     */
    val starLevel: Int = 1
)

/** 站位：前排优先承伤，答错时前排名士受击（8.2）。 */
@Serializable
enum class Position { FRONT, BACK }

/** 上阵名士：静态定义 + 战斗态字段在 BattleScholarState 中。 */
@Serializable
data class TeamSlot(
    val scholarId: String,
    val position: Position
)
