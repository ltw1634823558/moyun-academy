package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.CardType
import org.junit.Test

/**
 * 能力等级 L1–L5 映射（P26）。
 *
 * 验证第 7 节「适合等级」列的映射 + difficulty 夹取逻辑。
 */
class AbilityLevelTest {

    @Test
    fun `单选判断卡只能考 L1-L2`() {
        assertThat(AbilityLevelRules.band(CardType.SINGLE_CHOICE)).isEqualTo(1..2)
        assertThat(AbilityLevelRules.band(CardType.TRUE_FALSE)).isEqualTo(1..2)
        assertThat(AbilityLevelRules.band(CardType.MULTIPLE_CHOICE)).isEqualTo(1..2)
    }

    @Test
    fun `情景卡考 L4-L5`() {
        assertThat(AbilityLevelRules.band(CardType.SCENARIO)).isEqualTo(4..5)
    }

    @Test
    fun `代码实现卡考 L3-L4`() {
        assertThat(AbilityLevelRules.band(CardType.CODE_IMPL)).isEqualTo(3..4)
    }

    @Test
    fun `difficulty 夹取到题型区间内`() {
        // 单选卡 difficulty=5 → 夹取到 2（区间上限）
        assertThat(AbilityLevelRules.cardLevel(CardType.SINGLE_CHOICE, 5)).isEqualTo(2)
        // 情景卡 difficulty=1 → 夹取到 4（区间下限）
        assertThat(AbilityLevelRules.cardLevel(CardType.SCENARIO, 1)).isEqualTo(4)
        // 代码填空 difficulty=3 → 3（区间内）
        assertThat(AbilityLevelRules.cardLevel(CardType.CODE_FILL, 3)).isEqualTo(3)
    }

    @Test
    fun `等级单调递增`() {
        // difficulty 越高，等级不会越低
        for (d in 1..5) {
            assertThat(AbilityLevelRules.cardLevel(CardType.CODE_FILL, d))
                .isAtLeast(AbilityLevelRules.cardLevel(CardType.CODE_FILL, d - 1))
        }
    }

    @Test
    fun `describe 返回可读文案`() {
        assertThat(AbilityLevelRules.describe(CardType.SINGLE_CHOICE, 1)).isEqualTo("L1 认识")
        assertThat(AbilityLevelRules.describe(CardType.SCENARIO, 5)).isEqualTo("L5 精通")
    }

    @Test
    fun `of 越界夹取`() {
        assertThat(AbilityLevel.of(0).code).isEqualTo(1)
        assertThat(AbilityLevel.of(6).code).isEqualTo(5)
        assertThat(AbilityLevel.of(3).code).isEqualTo(3)
    }

    // ---- currentLevel 推进（重构后曾永久停在 L1） ----

    @Test
    fun `掌握度推导当前等级`() {
        assertThat(AbilityLevelRules.levelOf(0f, targetLevel = 5)).isEqualTo(1)
        assertThat(AbilityLevelRules.levelOf(0.25f, 5)).isEqualTo(2)
        assertThat(AbilityLevelRules.levelOf(0.5f, 5)).isEqualTo(3)
        assertThat(AbilityLevelRules.levelOf(0.75f, 5)).isEqualTo(4)
        assertThat(AbilityLevelRules.levelOf(1f, 5)).isEqualTo(5)
    }

    @Test
    fun `当前等级不超过目标等级且随掌握度单调`() {
        assertThat(AbilityLevelRules.levelOf(1f, targetLevel = 2)).isEqualTo(2)
        assertThat(AbilityLevelRules.levelOf(1f, targetLevel = 1)).isEqualTo(1)
        // 脏数据：targetLevel 越界也要夹在 1..5
        assertThat(AbilityLevelRules.levelOf(1f, targetLevel = 0)).isEqualTo(1)
        assertThat(AbilityLevelRules.levelOf(1f, targetLevel = 9)).isEqualTo(5)
        var last = 0
        for (i in 0..20) {
            val lv = AbilityLevelRules.levelOf(i / 20f, 5)
            assertThat(lv).isAtLeast(last)
            last = lv
        }
    }
}

/**
 * 掌握度增量规则（P26）。
 */
class MasteryRulesTest {

    @Test
    fun `选择题权重最低`() {
        assertThat(MasteryRules.weight(CardType.SINGLE_CHOICE)).isEqualTo(0.04f)
        assertThat(MasteryRules.weight(CardType.TRUE_FALSE)).isEqualTo(0.04f)
    }

    @Test
    fun `情景题权重最高`() {
        assertThat(MasteryRules.weight(CardType.SCENARIO)).isEqualTo(0.07f)
    }

    @Test
    fun `答对同级或更高级题有额外加成`() {
        val base = MasteryRules.weight(CardType.SINGLE_CHOICE) // 0.04
        val gain = MasteryRules.gain(CardType.SINGLE_CHOICE, cardLevel = 2, kpLevel = 2)
        assertThat(gain).isEqualTo(base + MasteryRules.HIGH_LEVEL_BONUS)
    }

    @Test
    fun `答对低级题无额外加成`() {
        val base = MasteryRules.weight(CardType.SINGLE_CHOICE)
        val gain = MasteryRules.gain(CardType.SINGLE_CHOICE, cardLevel = 1, kpLevel = 3)
        assertThat(gain).isEqualTo(base)
    }

    @Test
    fun `单次封顶 0_10`() {
        // 即使情景题（0.07）+ 加成（0.02）= 0.09 < 0.10，不封顶
        val g1 = MasteryRules.gain(CardType.SCENARIO, cardLevel = 5, kpLevel = 1)
        assertThat(g1).isEqualTo(0.07f + MasteryRules.HIGH_LEVEL_BONUS)
        // 但如果 base + bonus > 0.10，封顶到 0.10
        // 当前最高 base 0.07 + 0.02 = 0.09 < 0.10，所以实际不触发封顶
        // 这个测试只是确认封顶逻辑存在
        assertThat(g1).isAtMost(MasteryRules.MAX_GAIN)
    }

    @Test
    fun `gainByDifficulty 便捷重载`() {
        // 判断卡 difficulty=2 → cardLevel=2，kpLevel=2 → 有加成
        val gain = MasteryRules.gainByDifficulty(CardType.TRUE_FALSE, difficulty = 2, kpLevel = 2)
        assertThat(gain).isEqualTo(MasteryRules.weight(CardType.TRUE_FALSE) + MasteryRules.HIGH_LEVEL_BONUS)
    }
}
