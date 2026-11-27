package com.moyun.academy.core.model

import kotlinx.serialization.Serializable

/**
 * core-model：纯 Kotlin 领域实体，禁止 import android.*（设计方案第 15 节）。
 * 所有游戏数值为可调设计值，集中放在 core-domain/BalanceConfig。
 */

/** 稀有度，UR > SSR > SR > R（11A.1）。 */
@Serializable
enum class Rarity(val displayName: String) {
    R("R"), SR("SR"), SSR("SSR"), UR("UR");

    val rank: Int get() = when (this) {
        R -> 0
        SR -> 1
        SSR -> 2
        UR -> 3
    }
}

/** 一级领域（8 个主干，第 4.1 节）。领域主色见 UI 主题 DomainColors。 */
@Serializable
enum class Domain(val code: String, val label: String) {
    D1("D1", "编程语言"),
    D2("D2", "程序设计"),
    D3("D3", "计算机基础"),
    D4("D4", "前端开发"),
    D5("D5", "后端架构"),
    D6("D6", "人工智能"),
    D7("D7", "工程工具"),
    D8("D8", "安全合规");

    companion object {
        fun from(code: String): Domain = entries.firstOrNull { it.code == code } ?: D3
    }
}

/**
 * 卡型（第 7 节共 9 种 + P4 增补 C10 代码实现）。
 * 注意：DB 里 `cards.type` 存的是 ordinal，**新卡型只能追加在末尾**，否则历史数据会错位。
 */
@Serializable
enum class CardType {
    SINGLE_CHOICE,      // C1 单选
    MULTIPLE_CHOICE,    // C2 多选
    TRUE_FALSE,         // C3 判断
    FILL_BLANK,         // C4 填空
    MATCHING,           // C5 匹配
    ORDERING,           // C6 排序
    CODE_FILL,          // C7 代码填空
    CODE_OUTPUT,        // C8 代码输出
    SCENARIO,           // C9 情景分析
    CODE_IMPL           // C10 代码实现（真实运行判题，P4）
}

/**
 * C10 判题用例（P4）。
 * 用 JSON 文本承载参数与期望值，而不是「可执行表达式」：
 *  - argsJson 是参数数组的 JSON（如 `[[2,7,11,15],9]`），由判题器直接 apply 到用户函数上，不做 eval；
 *  - expectJson 是期望返回值的 JSON，与 `JSON.stringify(actual)` 做字符串比对（数组/对象/数字/字符串都可比）。
 * 好处：内容包能被静态校验（非法 JSON 在导入期就拦下），也不会因为表达式写错而「静默判错」。
 */
@Serializable
data class CodeTestCase(
    val name: String,
    val argsJson: String,
    val expectJson: String
)

/**
 * 知识点。mastery 为 0.0–1.0，是学习底线的核心量（8.1）。
 */
@Serializable
data class KnowledgePoint(
    val kpId: String,
    val domain: Domain,
    val title: String,
    val statement: String,
    val difficulty: Int,
    val targetLevel: Int,
    val currentLevel: Int,
    val mastery: Float,
    val sourceRef: String,
    val sortOrder: Int = 0
)

/**
 * 题目卡。P0 静态写在 StaticContent；mastery 直接挂在卡上，便于 BattleEngine 计算伤害系数。
 * correctOptionIds 用选项文本下标（0-based），避免依赖稳定 id。
 */
@Serializable
data class Card(
    val cardId: String,
    val kpId: String,
    val domain: Domain,
    val type: CardType,
    val question: String,
    val options: List<String>,
    val correctOptionIndexes: List<Int>,
    val explanation: String,
    val difficulty: Int,
    val mastery: Float,
    val sourceRef: String = "",
    /** C5 匹配：[leftIndex, rightIndex] 对；约定 options 前一半为左项、后一半为右项 */
    val matchPairs: List<List<Int>> = emptyList(),
    /** C6 排序：正确顺序（options 下标的一个排列） */
    val correctOrder: List<Int> = emptyList(),
    /** C10 代码实现：预填模板（含函数签名与注释提示） */
    val codeTemplate: String = "",
    /** C10 代码实现：判题时调用的入口函数名（必须由模板声明） */
    val codeEntry: String = "",
    /** C10 代码实现：判题用例；全通过才算答对 */
    val codeTests: List<CodeTestCase> = emptyList()
) {
    init {
        require(options.isNotEmpty()) { "Card $cardId 选项不可为空" }
        require(correctOptionIndexes.isNotEmpty()) { "Card $cardId 必须至少一个正确选项" }
        require(correctOptionIndexes.all { it in options.indices }) { "Card $cardId 正确选项下标越界" }
        require(mastery in 0f..1f) { "Card $cardId mastery 必须在 0..1" }
        // C10 没有用例就无法判分，宁可导入期就报错也不要生成「永远判错」的卡
        require(type != CardType.CODE_IMPL || codeTests.isNotEmpty()) {
            "Card $cardId 代码实现题必须带判题用例"
        }
    }
}

/** 名士技能类型（8.4：单体高伤 / 群体 / 治疗 / 护盾 / 辅助）。 */
@Serializable
enum class SkillType {
    SINGLE_TARGET,   // 单体高伤
    AREA,            // 群体
    HEAL,            // 治疗
    SHIELD,          // 护盾
    SUPPORT          // 辅助（加攻/加怒）
}

