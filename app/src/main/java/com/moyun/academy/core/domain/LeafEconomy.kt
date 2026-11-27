package com.moyun.academy.core.domain

/**
 * 金叶子经济（设计方案 11A.4 / 20.2A）。
 *
 * 设计原文把两种结交货币明确分工：
 *  - 花诏令 → **单抽**，来自每日任务 / 成就 / 周挑战；
 *  - 金叶子 → **十连**，来自战斗结算 / 签到 / 掌握度里程碑。
 *
 * 而在 P23 之前，`currency.leaf` 是一个纯装饰字段：抽卡页把它显示在顶部，
 * 但**全代码库没有一处写入、也没有一处扣减**，十连一直是扣 100 花诏令。
 * 本对象把这条经济的「规则」抽成纯函数，方便 JVM 直接测，也避免各处写魔法数字。
 *
 * 三条产出都刻意绑在真实学习行为上（11A.4 末条「货币产出速率绑定真实复习量」）：
 *  1. **战斗结算**：计入复习的战斗胜利 +1（练习/自测局不走结算，天然不产出）；
 *  2. **签到**：当天至少复习过 1 张卡才能签，不做「登录即领」；
 *  3. **掌握度里程碑**：某个知识点掌握度**首次**达到 80% 时 +1，每点一次，不重复发。
 */
object LeafEconomy {

    /** 十连价格（设计未给具体值，工程拍板：1 叶 = 1 抽的等价，十连 = 10 叶）。 */
    const val LEAF_PER_TEN_PULL = 10

    /**
     * 开服礼：新用户与老用户都一次性拿到 10 叶。
     *
     * 老用户兜底的必要性：P23 之前 leaf 恒为 0，如果十连突然只收金叶子，
     * 存量用户会**立刻失去十连能力**（手里 300 花诏令却抽不了），这是最典型的「升级即受损」。
     * 因此迁移里给 `leaf = 0` 的存量账号补这一笔，与新建库的默认值保持一致。
     */
    const val WELCOME_GRANT = 10

    /** 一场计入复习的战斗奖励（不是每答对一题都发，避免把货币变成计件工资）。 */
    const val BATTLE_REWARD = 1

    /**
     * 拿到战斗奖励需要答对的题数下限。
     *
     * 为什么不是「只认胜利」：真机验证时才发现，本作的胜负条件是把敌方血量打空
     * （`DMG = ATK × (0.3 + 0.7×mastery) × …`，敌人血 = 卡数 × 60），
     * 低掌握度时 5 题全对也只能打掉约一半血——**新手在很长一段时间里数学上不可能赢**。
     * 若只认胜利，这条产出对绝大多数用户等于空挂，十连只能靠签到慢慢攒。
     * 所以改成「胜利 或 答对 ≥3 题」，前者奖励打得好，后者保证正常复习有产出；
     * 「故意速死」仍然拿不到（0~2 题）。
     */
    const val BATTLE_CORRECT_THRESHOLD = 3

    /** 每日签到奖励。 */
    const val CHECKIN_REWARD = 1

    /** 单个知识点首次达成掌握度里程碑的奖励。 */
    const val MILESTONE_REWARD = 1

    /** 里程碑阈值：与回炉补漏 / 掌握度进化共用 0.8 这条「算掌握了」的线。 */
    const val MILESTONE_MASTERY = 0.8f

    /** 十连所需次数（设计 11A.5 的十连保底也是 10）。 */
    const val TEN = 10

    /**
     * 一场战斗该发几枚金叶子。
     *
     * @param win          是否把敌方血量打空
     * @param correctCount 本场答对题数
     */
    fun battleReward(win: Boolean, correctCount: Int): Int =
        if (win || correctCount >= BATTLE_CORRECT_THRESHOLD) BATTLE_REWARD else 0

    /**
     * 十连消耗的金叶子。
     *
     * 只有「一次抽满 10 次」才走金叶子；单抽永远花诏令。
     * 传入非法次数返回 0，由调用方自行校验（抽卡页只有 1 与 10 两个入口）。
     */
    fun tenPullCost(count: Int): Int = if (count >= TEN) LEAF_PER_TEN_PULL else 0

    /** 签到判定结果。 */
    sealed class Checkin {
        /** 可以签，[reward] 为本次到手数量。 */
        data class Ok(val reward: Int) : Checkin()

        /** 今天已经签过（同一自然日只能一次）。 */
        object AlreadyDone : Checkin()

        /** 今天还没复习过任何一张卡——签到绑定真实复习量，不做登录即领。 */
        object NeedReview : Checkin()
    }

    /**
     * 签到判定（纯函数）。
     *
     * @param lastCheckinDay 上次签到所属自然日的 00:00 时间戳；从未签到为 0
     * @param today          今天 00:00 时间戳（由 DailyQuestService.dayStart 统一口径）
     * @param reviewedToday  今天是否已有作答记录
     */
    fun checkin(lastCheckinDay: Long, today: Long, reviewedToday: Boolean): Checkin = when {
        lastCheckinDay >= today -> Checkin.AlreadyDone
        !reviewedToday -> Checkin.NeedReview
        else -> Checkin.Ok(CHECKIN_REWARD)
    }

    /**
     * 掌握度里程碑是否该发放。
     *
     * 口径是「**未发放过 且 当前已达标**」，而不是「本次跨过阈值」：
     * 老存档里可能有 mastery 早就不低于 0.8、但字段还是默认 false 的知识点，
     * 用「跨阈值」判定会让它们永远发不出来；用「已达标未发放」则下一次答对自然补上，
     * 且`alreadyAwarded` 一旦置真就不会二次发放。
     */
    fun reachedMilestone(masteryAfter: Float, alreadyAwarded: Boolean): Boolean =
        !alreadyAwarded && masteryAfter >= MILESTONE_MASTERY
}
