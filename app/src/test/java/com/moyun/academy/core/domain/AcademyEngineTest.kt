package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 书院养成引擎单测（P21）。
 *
 * 这些断言对应设计方案 9.3 的两条硬规则与一个隐含陷阱：
 *  - 体力「每 30 分钟 +1，上限 20」——边界必须精确（29:59 不涨、30:00 涨 1）；
 *  - 「到期复习不消耗体力」——体力只由闯关扣，引擎只管恢复与上限；
 *  - 陷阱：懒惰恢复的**零头不能丢**（45 分钟后应只前推 30 分钟，留 15 分钟），
 *    以及**满体力不能攒溢出**（否则放一夜再消耗会瞬间回满）。
 */
class AcademyEngineTest {

    private val engine = AcademyEngine()
    private val minute = 60_000L
    private val interval = 30 * minute

    // ---------------- 等级曲线 ----------------

    @Test
    fun `一级门槛与递增步长`() {
        assertThat(engine.expToNext(1)).isEqualTo(120)
        assertThat(engine.expToNext(2)).isEqualTo(180)
        assertThat(engine.expToNext(3)).isEqualTo(240)
        // 满级没有「下一级」
        assertThat(engine.expToNext(engine.maxLevel)).isEqualTo(0)
    }

    @Test
    fun `累计经验换算等级 - 边界精确`() {
        assertThat(engine.levelFor(0)).isEqualTo(1)
        assertThat(engine.levelFor(119)).isEqualTo(1)
        assertThat(engine.levelFor(120)).isEqualTo(2)   // 刚好跨过第一道门槛
        assertThat(engine.levelFor(299)).isEqualTo(2)   // 120+180-1
        assertThat(engine.levelFor(300)).isEqualTo(3)   // 120+180
    }

    @Test
    fun `跨多级一次算对`() {
        // 120+180+240 = 540 → Lv.4
        assertThat(engine.levelFor(540)).isEqualTo(4)
        assertThat(engine.levelFor(539)).isEqualTo(3)
    }

    @Test
    fun `级内经验与剩余门槛`() {
        val total = 120 + 50   // Lv.2 已积累 50
        assertThat(engine.levelFor(total)).isEqualTo(2)
        assertThat(engine.expIntoLevel(total)).isEqualTo(50)
        assertThat(engine.expToNext(2) - engine.expIntoLevel(total)).isEqualTo(130)
    }

    @Test
    fun `等级封顶不越界`() {
        val huge = 10_000_000
        assertThat(engine.levelFor(huge)).isEqualTo(engine.maxLevel)
        assertThat(engine.expToNext(engine.maxLevel)).isEqualTo(0)
        assertThat(engine.expIntoLevel(huge)).isEqualTo(0)   // 满级不再显示「还差多少」
    }

    @Test
    fun `负数经验按 0 处理`() {
        assertThat(engine.levelFor(-100)).isEqualTo(1)
        assertThat(engine.expIntoLevel(-100)).isEqualTo(0)
    }

    // ---------------- 体力恢复 ----------------

    @Test
    fun `不足一个周期不恢复`() {
        val now = 1_000_000_000L
        val tick = engine.regen(stamina = 5, lastRegenAt = now - (interval - 1), now = now)
        assertThat(tick.stamina).isEqualTo(5)
        assertThat(tick.lastRegenAt).isEqualTo(now - (interval - 1))  // 基准点不推进
    }

    @Test
    fun `刚好一个周期恢复 1 点并前推基准点`() {
        val now = 1_000_000_000L
        val base = now - interval
        val tick = engine.regen(stamina = 5, lastRegenAt = base, now = now)
        assertThat(tick.stamina).isEqualTo(6)
        assertThat(tick.lastRegenAt).isEqualTo(now)
    }

    @Test
    fun `零头保留 - 45 分钟只兑现 1 点且留 15 分钟`() {
        val now = 1_000_000_000L
        val base = now - 45 * minute
        val tick = engine.regen(stamina = 5, lastRegenAt = base, now = now)
        assertThat(tick.stamina).isEqualTo(6)
        // 只前推兑现的 30 分钟，剩下 15 分钟继续攒
        assertThat(tick.lastRegenAt).isEqualTo(base + interval)
        assertThat(engine.secondsToNextPoint(tick.stamina, tick.lastRegenAt, now)).isEqualTo(15 * 60L)
    }

    @Test
    fun `长时间离线按整周期补点`() {
        val now = 1_000_000_000L
        val base = now - 4 * interval - 1  // 4 个完整周期 + 1ms
        val tick = engine.regen(stamina = 3, lastRegenAt = base, now = now)
        assertThat(tick.stamina).isEqualTo(7)
        assertThat(tick.lastRegenAt).isEqualTo(base + 4 * interval)
    }

    @Test
    fun `恢复不越过上限`() {
        val now = 1_000_000_000L
        val tick = engine.regen(stamina = 19, lastRegenAt = now - 10 * interval, now = now)
        assertThat(tick.stamina).isEqualTo(engine.staminaMax)
        // 吃满上限后重计时，避免「满着攒一堆」再瞬间溢出到别的操作
        assertThat(tick.lastRegenAt).isEqualTo(now)
    }

    @Test
    fun `满体力不改写基准点（否则每次读都写库）`() {
        val now = 1_000_000_000L
        val base = now - 3 * interval
        val tick = engine.regen(stamina = engine.staminaMax, lastRegenAt = base, now = now)
        assertThat(tick.stamina).isEqualTo(engine.staminaMax)
        assertThat(tick.lastRegenAt).isEqualTo(base)
    }

    @Test
    fun `首次记录不白送体力`() {
        val now = 1_000_000_000L
        val tick = engine.regen(stamina = 7, lastRegenAt = 0L, now = now)
        assertThat(tick.stamina).isEqualTo(7)
        assertThat(tick.lastRegenAt).isEqualTo(now)
    }

    @Test
    fun `时钟回拨不刷体力`() {
        val now = 1_000_000_000L
        val tick = engine.regen(stamina = 7, lastRegenAt = now + 5 * interval, now = now)
        assertThat(tick.stamina).isEqualTo(7)
        assertThat(tick.lastRegenAt).isEqualTo(now)
    }

    @Test
    fun `脏体力值被钳制到合法区间`() {
        val now = 1_000_000_000L
        assertThat(engine.regen(stamina = -3, lastRegenAt = 0L, now = now).stamina).isEqualTo(0)
        assertThat(engine.regen(stamina = 999, lastRegenAt = 0L, now = now).stamina)
            .isEqualTo(engine.staminaMax)
    }

    @Test
    fun `下一点恢复秒数`() {
        val now = 1_000_000_000L
        // 满体力：没有「下一点」
        assertThat(engine.secondsToNextPoint(engine.staminaMax, 0L, now)).isEqualTo(0)
        // 刚消耗：整整一个周期
        assertThat(engine.secondsToNextPoint(5, now, now)).isEqualTo(interval / 1000)
        // 已过 10 分钟：还剩 20 分钟
        assertThat(engine.secondsToNextPoint(5, now - 10 * minute, now)).isEqualTo(20 * 60L)
        // 恰好整周期：下一次仍是一个完整周期（不是 0，否则界面会显示「立即恢复」却不动）
        assertThat(engine.secondsToNextPoint(5, now - interval, now)).isEqualTo(interval / 1000)
    }

    @Test
    fun `体力是否够扣`() {
        assertThat(engine.canSpend(3, 3)).isTrue()
        assertThat(engine.canSpend(2, 3)).isFalse()
        assertThat(engine.canSpend(0, 0)).isTrue()
    }

    // ---------------- 经验/金币入账 ----------------

    @Test
    fun `入账不升级时只加经验金币`() {
        val before = AcademyEngine.State(level = 1, exp = 0, gold = 300, stamina = 10, lastStaminaAt = 0)
        val r = engine.award(before, expGain = 50, goldGain = 25)
        assertThat(r.leveledUp).isFalse()
        assertThat(r.state.exp).isEqualTo(50)
        assertThat(r.state.gold).isEqualTo(325)
        assertThat(r.state.stamina).isEqualTo(10)   // 没升级不补体力
        assertThat(r.staminaBonus).isEqualTo(0)
    }

    @Test
    fun `升级补体力且不越上限`() {
        val before = AcademyEngine.State(exp = 100, gold = 0, stamina = 18)
        val r = engine.award(before, expGain = 30, goldGain = 15)  // 130 → Lv.2
        assertThat(r.levelBefore).isEqualTo(1)
        assertThat(r.levelAfter).isEqualTo(2)
        assertThat(r.leveledUp).isTrue()
        // 18 + 5 = 23 → 钳到 20
        assertThat(r.state.stamina).isEqualTo(engine.staminaMax)
        assertThat(r.staminaBonus).isEqualTo(2)
    }

    @Test
    fun `跨两级按级数累计补体力`() {
        val before = AcademyEngine.State(exp = 0, gold = 0, stamina = 5)
        val r = engine.award(before, expGain = 300, goldGain = 150)  // 300 → Lv.3
        assertThat(r.levelAfter).isEqualTo(3)
        assertThat(r.staminaBonus).isEqualTo(10)   // 2 级 × 5
        assertThat(r.state.stamina).isEqualTo(15)
    }

    @Test
    fun `体力已满时升级不浪费溢出`() {
        val before = AcademyEngine.State(exp = 110, gold = 0, stamina = engine.staminaMax)
        val r = engine.award(before, expGain = 20, goldGain = 10)
        assertThat(r.leveledUp).isTrue()
        assertThat(r.staminaBonus).isEqualTo(0)
        assertThat(r.state.stamina).isEqualTo(engine.staminaMax)
    }

    @Test
    fun `等级以经验为准 - level 列撒谎时被纠正`() {
        // 旧数据可能 level 列与 exp 不一致（历史手改/回填），入账后必须自洽
        val before = AcademyEngine.State(level = 1, exp = 500, gold = 0, stamina = 10)
        val r = engine.award(before, expGain = 0, goldGain = 0)
        assertThat(r.levelAfter).isEqualTo(3)
        assertThat(r.state.level).isEqualTo(3)
    }

    @Test
    fun `负的经验金币被忽略而不是扣减`() {
        val before = AcademyEngine.State(exp = 200, gold = 100, stamina = 10)
        val r = engine.award(before, expGain = -50, goldGain = -30)
        assertThat(r.state.exp).isEqualTo(200)
        assertThat(r.state.gold).isEqualTo(100)
    }

    @Test
    fun `满级后继续入账不再升级`() {
        val maxExp = (1 until engine.maxLevel).sumOf { engine.expToNext(it) }
        val before = AcademyEngine.State(exp = maxExp, gold = 0, stamina = 10)
        assertThat(engine.levelFor(maxExp)).isEqualTo(engine.maxLevel)
        val r = engine.award(before, expGain = 10_000, goldGain = 5_000)
        assertThat(r.levelAfter).isEqualTo(engine.maxLevel)
        assertThat(r.leveledUp).isFalse()
        assertThat(r.state.gold).isEqualTo(5_000)
    }

    @Test
    fun `数值走运行时配置 - 换配置即换曲线`() {
        val tight = BalanceConfig(maxAcademyLevel = 3, levelBaseExp = 10, levelExpStep = 0, staminaMax = 5)
        val custom = AcademyEngine(tight)
        assertThat(custom.expToNext(1)).isEqualTo(10)
        assertThat(custom.levelFor(100)).isEqualTo(3)
        assertThat(custom.regen(stamina = 4, lastRegenAt = 0L, now = 1_000_000_000L).stamina).isEqualTo(4)
        assertThat(custom.regen(stamina = 4, lastRegenAt = 1L, now = 1L + 30 * minute).stamina).isEqualTo(5)
    }
}
