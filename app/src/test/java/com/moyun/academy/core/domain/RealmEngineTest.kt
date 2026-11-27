package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * P12：学者境界纯引擎验证。
 *  - 阶梯由低到高、门槛单调递增；零数据落在首档；
 *  - 四维贡献公式正确、脏数据（负数）归一为 0；
 *  - 学力值随各维度单调不减、境界只升不降；
 *  - 满级 next=null、progress=1；临界点档位正确；
 *  - wins 不单独计分（避免与 totalCorrect 重复加权）。
 */
class RealmEngineTest {

    @Test
    fun `学衔阶梯按门槛单调递增且首档为蒙学`() {
        assertThat(RealmEngine.TIERS.first().name).isEqualTo("蒙学")
        assertThat(RealmEngine.TIERS.first().minPower).isEqualTo(0)
        for (i in 1 until RealmEngine.TIERS.size) {
            assertThat(RealmEngine.TIERS[i].minPower).isGreaterThan(RealmEngine.TIERS[i - 1].minPower)
        }
    }

    @Test
    fun `零数据落在首档且四项贡献为零`() {
        val r = RealmEngine.evaluate(RealmSnapshot())
        assertThat(r.tier.name).isEqualTo("蒙学")
        assertThat(r.power).isEqualTo(0)
        assertThat(r.contributions.total).isEqualTo(0)
        assertThat(r.toNext).isEqualTo(RealmEngine.TIERS[1].minPower)
        assertThat(r.progress).isEqualTo(0f)
    }

    @Test
    fun `四维贡献公式正确`() {
        val s = RealmSnapshot(masteredKps = 10, totalCorrect = 47, questStars = 5, unlockedAchievements = 3)
        val c = RealmEngine.contributions(s)
        assertThat(c.mastery).isEqualTo(120)      // 10 × 12
        assertThat(c.answers).isEqualTo(9)        // 47 / 5 向下取整
        assertThat(c.quests).isEqualTo(40)        // 5 × 8
        assertThat(c.achievements).isEqualTo(30)  // 3 × 10
        assertThat(c.total).isEqualTo(199)
        assertThat(RealmEngine.powerOf(s)).isEqualTo(199)
    }

    @Test
    fun `脏数据负数归一为零不产生负学力`() {
        val r = RealmEngine.evaluate(RealmSnapshot(masteredKps = -5, totalCorrect = -100, questStars = -3, unlockedAchievements = -2))
        assertThat(r.power).isEqualTo(0)
        assertThat(r.tier.name).isEqualTo("蒙学")
    }

    @Test
    fun `答对题数按五取一不影响不足五题的学力`() {
        assertThat(RealmEngine.powerOf(RealmSnapshot(totalCorrect = 4))).isEqualTo(0)
        assertThat(RealmEngine.powerOf(RealmSnapshot(totalCorrect = 5))).isEqualTo(1)
        assertThat(RealmEngine.powerOf(RealmSnapshot(totalCorrect = 9))).isEqualTo(1)
        assertThat(RealmEngine.powerOf(RealmSnapshot(totalCorrect = 10))).isEqualTo(2)
    }

    @Test
    fun `wins不单独计分避免与答对重复加权`() {
        val a = RealmEngine.powerOf(RealmSnapshot(totalCorrect = 100, wins = 0))
        val b = RealmEngine.powerOf(RealmSnapshot(totalCorrect = 100, wins = 50))
        assertThat(a).isEqualTo(b)
    }

    @Test
    fun `学力值随每个维度单调不减`() {
        val base = RealmSnapshot(masteredKps = 5, totalCorrect = 50, questStars = 3, unlockedAchievements = 2)
        fun idx(s: RealmSnapshot) = RealmEngine.evaluate(s).tier.index
        val b = idx(base)
        assertThat(idx(base.copy(masteredKps = 6))).isAtLeast(b)
        assertThat(idx(base.copy(totalCorrect = 60))).isAtLeast(b)
        assertThat(idx(base.copy(questStars = 4))).isAtLeast(b)
        assertThat(idx(base.copy(unlockedAchievements = 3))).isAtLeast(b)
    }

    @Test
    fun `临界点档位正确取到刚跨过的门槛`() {
        // 秀才 minPower=180：用掌握度 15×12=180 恰好跨入秀才
        val exact = RealmEngine.evaluate(RealmSnapshot(masteredKps = 15))
        assertThat(exact.tier.name).isEqualTo("秀才")
        assertThat(exact.power).isEqualTo(180)
        assertThat(exact.progress).isEqualTo(0f)
        // 差 1 点仍在童生
        val below = RealmEngine.evaluate(RealmSnapshot(totalCorrect = 179 * 5 + 4)) // 179 学力
        assertThat(below.tier.name).isEqualTo("童生")
        assertThat(below.toNext).isEqualTo(1)
    }

    @Test
    fun `满级时next为空且进度满格`() {
        val maxTier = RealmEngine.TIERS.last()
        val r = RealmEngine.evaluate(RealmSnapshot(masteredKps = (maxTier.minPower / 12) + 10))
        assertThat(r.tier).isEqualTo(maxTier)
        assertThat(r.next).isNull()
        assertThat(r.toNext).isEqualTo(0)
        assertThat(r.progress).isEqualTo(1f)
        assertThat(RealmEngine.progressPercent(r)).isEqualTo(100)
    }

    @Test
    fun `进度百分比始终在0到100之间`() {
        listOf(
            RealmSnapshot(),
            RealmSnapshot(masteredKps = 1),
            RealmSnapshot(masteredKps = 10, totalCorrect = 47),
            RealmSnapshot(masteredKps = 212, questStars = 60, unlockedAchievements = 10)
        ).forEach { s ->
            val pct = RealmEngine.progressPercent(RealmEngine.evaluate(s))
            assertThat(pct).isAtLeast(0)
            assertThat(pct).isAtMost(100)
        }
    }

    @Test
    fun `相同快照恒定返回相同结果`() {
        val s = RealmSnapshot(masteredKps = 42, totalCorrect = 333, questStars = 17, unlockedAchievements = 6)
        assertThat(RealmEngine.evaluate(s)).isEqualTo(RealmEngine.evaluate(s))
    }
}
