package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * P24 金叶子经济规则单测（纯 JVM，不碰 Room）。
 *
 * 覆盖三件容易出错的事：
 *  1. 十连与单抽的货币分工（十连金叶子、单抽花诏令，不能互相串）；
 *  2. 签到「按天幂等 + 绑定真实复习」两条门槛；
 *  3. 掌握度里程碑「首次达标才发、且只发一次」——包括老存档（已达标但标记为未发）的补发路径。
 */
class LeafEconomyTest {

    // ---------------- 十连价 ----------------

    @Test
    fun `十连收金叶子`() {
        assertThat(LeafEconomy.tenPullCost(10)).isEqualTo(LeafEconomy.LEAF_PER_TEN_PULL)
    }

    @Test
    fun `单抽不收金叶子`() {
        assertThat(LeafEconomy.tenPullCost(1)).isEqualTo(0)
    }

    @Test
    fun `超过十次也按一次十连计价不重复收`() {
        // 抽卡页只有 1 / 10 两个入口；这里守住「不会因为传 20 就收两倍」的语义
        assertThat(LeafEconomy.tenPullCost(20)).isEqualTo(LeafEconomy.LEAF_PER_TEN_PULL)
    }

    @Test
    fun `零次抽卡不收钱`() {
        assertThat(LeafEconomy.tenPullCost(0)).isEqualTo(0)
    }

    // ---------------- 签到 ----------------

    private val today = 1_700_000_000_000L
    private val yesterday = today - 86_400_000L

    @Test
    fun `今天复习过且未签到即可签`() {
        val r = LeafEconomy.checkin(lastCheckinDay = 0L, today = today, reviewedToday = true)
        assertThat(r).isEqualTo(LeafEconomy.Checkin.Ok(LeafEconomy.CHECKIN_REWARD))
    }

    @Test
    fun `昨天签过今天还能再签`() {
        val r = LeafEconomy.checkin(lastCheckinDay = yesterday, today = today, reviewedToday = true)
        assertThat(r).isInstanceOf(LeafEconomy.Checkin.Ok::class.java)
    }

    @Test
    fun `同一天不能签两次`() {
        val r = LeafEconomy.checkin(lastCheckinDay = today, today = today, reviewedToday = true)
        assertThat(r).isEqualTo(LeafEconomy.Checkin.AlreadyDone)
    }

    @Test
    fun `今天没复习不能签`() {
        val r = LeafEconomy.checkin(lastCheckinDay = 0L, today = today, reviewedToday = false)
        assertThat(r).isEqualTo(LeafEconomy.Checkin.NeedReview)
    }

    @Test
    fun `已签到优先判幂等而不是再提示去复习`() {
        // 都签过了就不该再催「先复习」（用户会以为白复习了）；幂等判定排在最前面
        val r = LeafEconomy.checkin(lastCheckinDay = today, today = today, reviewedToday = false)
        assertThat(r).isEqualTo(LeafEconomy.Checkin.AlreadyDone)
    }

    // ---------------- 战斗结算奖励 ----------------

    @Test
    fun `打赢就发一枚`() {
        assertThat(LeafEconomy.battleReward(win = true, correctCount = 0)).isEqualTo(1)
    }

    @Test
    fun `没打赢但答对三题也发`() {
        // 新手期数学上打不空敌方血（DMG 公式决定），这条路径是唯一的战斗产出
        assertThat(LeafEconomy.battleReward(win = false, correctCount = 3)).isEqualTo(1)
    }

    @Test
    fun `没打赢且只答对两题不发`() {
        assertThat(LeafEconomy.battleReward(win = false, correctCount = 2)).isEqualTo(0)
    }

    @Test
    fun `速死零答对不发`() {
        assertThat(LeafEconomy.battleReward(win = false, correctCount = 0)).isEqualTo(0)
    }

    // ---------------- 掌握度里程碑 ----------------

    @Test
    fun `刚好到阈值算达标`() {
        assertThat(LeafEconomy.reachedMilestone(0.8f, alreadyAwarded = false)).isTrue()
    }

    @Test
    fun `差一点不算达标`() {
        assertThat(LeafEconomy.reachedMilestone(0.79f, alreadyAwarded = false)).isFalse()
    }

    @Test
    fun `发过一次就不再发`() {
        assertThat(LeafEconomy.reachedMilestone(0.95f, alreadyAwarded = true)).isFalse()
        assertThat(LeafEconomy.reachedMilestone(1f, alreadyAwarded = true)).isFalse()
    }

    @Test
    fun `老存档已达阈值但未发过则补发`() {
        // P23 之前的掌握度可以超过 80%，但字段从不存在；用「已达标未发放」判定才能补上
        assertThat(LeafEconomy.reachedMilestone(0.9f, alreadyAwarded = false)).isTrue()
    }
}
