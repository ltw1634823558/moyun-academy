package com.moyun.academy.core.domain

import com.moyun.academy.core.model.CardType

/**
 * 能力等级 L1–L5（P26，设计方案第 5 节 + 第 7 节「适合等级」列）。
 *
 * 背景：P1~P25 里 `level` 只是一个 1..5 的整数——`targetLevel` 由内容包给定、`currentLevel`
 * 由 P25 的检定推进，但**「这一道题属于哪一级」从未被定义过**：
 *  - 检定号称「抽 2–3 道**该级**题」，实际只是按 `difficulty` 降序取前几道（P25 边界已记）；
 *  - 掌握度增量固定 `+0.05`，答对一道「判断 TCP 属于传输层」和答对一道「设计短链系统」
 *    收益完全一样，与第 5 节「按题型权重提升 mastery；答对高等级题额外加成」相反。
 *
 * 本文件把两件事变成可测的纯函数：
 *  1. [AbilityLevelRules.band] / [AbilityLevelRules.cardLevel]：题型 → 可考核等级区间 → 具体等级；
 *  2. [MasteryRules.gain]：一次答对应该涨多少掌握度。
 *
 * **刻意不新增 `cards.level` 列**：第 7 节把「适合等级」写成**题型属性**（选择卡 L1–L2、
 * 场景卡 L4–L5），不是每张卡都要人工标注的内容字段。用「题型定区间 + difficulty 夹取」
 * 推导即可，634 张存量卡零迁移、导入器零改动；代价是无法表达「同一题型里某张卡特别难/特别浅」，
 * 这条记在 P26 的边界里。
 */
enum class AbilityLevel(val code: Int, val label: String, val stars: Int) {
    L1(1, "认识", 1),
    L2(2, "理解", 2),
    L3(3, "应用", 3),
    L4(4, "熟练", 4),
    L5(5, "精通", 5);

    companion object {
        /** 越界一律夹到 L1~L5，不让脏数据把等级算成 0 或 6。 */
        fun of(code: Int): AbilityLevel = entries.first { it.code == code.coerceIn(1, 5) }

        fun labelOf(code: Int): String = of(code).label
    }
}

object AbilityLevelRules {

    /**
     * 题型 → 可考核等级区间，逐条对照设计方案第 7 节的「适合等级」列：
     *
     * | 本作题型 | 设计卡类型 | 适合等级 |
     * |---|---|---|
     * | 单选 / 多选 | C1 选择卡 | L1–L2 |
     * | 判断 | C2 判断卡 | L1–L2 |
     * | 匹配 | C3 概念卡（本作用配对实现「概念↔定义」） | L2 |
     * | 排序 | C3 概念卡（本作用排序实现「流程/因果」） | L2–L3 |
     * | 填空 | C4 填空卡 | L2–L3 |
     * | 代码输出 | C5 输出预测卡 | L3 |
     * | 代码填空 | C4/C6 之间（写代码的一行） | L3–L4 |
     * | 代码实现 | C6 代码卡 | L3–L4 |
     * | 情景分析 | C8 场景卡 | L4–L5 |
     *
     * 设计里的 C9 系统设计卡（L5）本作没有对应题型——开放题无法本地客观判定，
     * 这是内容层的缺口（见 P26 边界），不是本映射偷懒。
     */
    fun band(type: CardType): IntRange = when (type) {
        CardType.SINGLE_CHOICE, CardType.MULTIPLE_CHOICE, CardType.TRUE_FALSE -> 1..2
        CardType.MATCHING -> 2..2
        CardType.ORDERING, CardType.FILL_BLANK -> 2..3
        CardType.CODE_OUTPUT -> 3..3
        CardType.CODE_FILL, CardType.CODE_IMPL -> 3..4
        CardType.SCENARIO -> 4..5
    }

    /**
     * 卡片实际考核的等级 = 题型区间 ∩ `difficulty`（夹取）。
     *
     * 为什么用 difficulty 细分：同样是「判断卡」，`difficulty=1` 的「HTTP 默认端口 80」
     * 是 L1 再认，`difficulty=2` 的「TIME_WAIT 存在两倍 MSL 的原因」已经要理解因果（L2）。
     * 夹取保证结果一定落在该题型的合理区间内，单调（difficulty 越高等级不会越低）且可复现。
     */
    fun cardLevel(type: CardType, difficulty: Int): Int {
        val b = band(type)
        return difficulty.coerceIn(b.first, b.last)
    }

    /**
     * 掌握度 → 当前能力等级（1..5，且不超过该知识点的目标等级）。
     *
     * 为什么需要它：重构删掉「升阶检定」后，currentLevel 再没有推进路径，全库永远停在 L1——
     * 图鉴/目录一直显示「当前等级 L1」，而 [MasteryRules.gain] 的「答对不低于当前等级的题
     * 额外加成」也就退化成对所有题恒成立。把等级定义成掌握度的确定性函数，结算时写回，
     * 展示与数值规则才重新自洽：
     *   0% → L1，25% → L2，50% → L3，75% → L4，100% → L5（再被目标等级封顶）。
     */
    fun levelOf(mastery: Float, targetLevel: Int): Int {
        val cap = targetLevel.coerceIn(1, 5)
        val byMastery = 1 + (mastery.coerceIn(0f, 1f) * 4).toInt().coerceIn(0, 4)
        return byMastery.coerceAtMost(cap)
    }

    /** 卡片等级的中文描述，UI 直接显示（如「L3 应用 · 代码填空」）。 */
    fun describe(type: CardType, difficulty: Int): String {
        val lv = cardLevel(type, difficulty)
        return "L$lv ${AbilityLevel.labelOf(lv)}"
    }
}

/**
 * 掌握度增量规则（P26，设计方案第 5 节原文）：
 * 「每次答对按题型权重提升 mastery；答对高等级题（`difficulty ≥ 当前 level`）额外加成。」
 *
 * 权重按「这道题证明了什么」排序，而不是按做题辛苦程度：
 *  - 选择/判断只能证明**再认**（看到能选出来），权重最低；
 *  - 配对/排序/填空要**自己组织出内容**，中等；
 *  - 代码输出/代码填空/代码实现要**真的会写**，较高；
 *  - 情景分析要在**带干扰的真实任务里做取舍**，最高。
 *
 * 数值刻意贴着原来的固定值 0.05 设计（0.04~0.07），这样：
 *  - 「背选择题」变慢（0.05 → 0.04），符合设计意图；
 *  - 「写代码 / 做情景题」变快（0.05 → 0.06~0.07），给出向上走的动力；
 *  - 存量进度没有任何回退（只影响之后的增量）。
 */
object MasteryRules {

    /** 单次答对涨多少（含高等级加成后的上限）。防止一道题直接跨过 0.8 门槛。 */
    const val MAX_GAIN = 0.10f

    /** 答对「不低于当前 KP 等级」的题时的额外加成。 */
    const val HIGH_LEVEL_BONUS = 0.02f

    fun weight(type: CardType): Float = when (type) {
        CardType.SINGLE_CHOICE, CardType.TRUE_FALSE -> 0.04f
        CardType.MULTIPLE_CHOICE -> 0.045f
        CardType.MATCHING, CardType.ORDERING, CardType.FILL_BLANK -> 0.05f
        CardType.CODE_OUTPUT -> 0.055f
        CardType.CODE_FILL, CardType.CODE_IMPL -> 0.06f
        CardType.SCENARIO -> 0.07f
    }

    /**
     * @param kpLevel 该知识点**当前**能力等级；卡片等级 ≥ 它时算「高等级题」，给额外加成。
     *   用 `>=` 而不是 `>`：刚好同级也属于「证明了你在这个等级上站得住」，是设计原文的写法。
     */
    fun gain(type: CardType, cardLevel: Int, kpLevel: Int): Float {
        val base = weight(type)
        val bonus = if (cardLevel >= kpLevel) HIGH_LEVEL_BONUS else 0f
        return (base + bonus).coerceAtMost(MAX_GAIN)
    }

    /** 便捷重载：直接从卡片推导等级（UI 与结算共用同一口径）。 */
    fun gainByDifficulty(type: CardType, difficulty: Int, kpLevel: Int): Float =
        gain(type, AbilityLevelRules.cardLevel(type, difficulty), kpLevel)
}
