package com.moyun.academy.core.domain

/**
 * 书院（玩家）养成引擎 —— 设计方案 9.3「玩家（书院）养成」+ 20.1「主页门头」。
 *
 * 设计条款（原文要点）：
 *  - 玩家有等级、体力、金币；体力随时间恢复（每 30 分钟 +1，上限 20）；
 *  - **到期复习不消耗体力**，仅「额外挑战关卡 / 抽卡外的消耗」受限，避免学习被体力卡死；
 *  - 经验来自答对题，等级是学习投入的副产品（不是另一种需要肝的资源）。
 *
 * 本引擎只做**纯计算**（无 Room、无 Android）：经验→等级、体力懒惰恢复、升级补体力。
 * 落库与并发串行化在 `AcademyProgressUseCase`，两边职责不重叠，所以这里能被 JVM 单测全覆盖。
 *
 * 关键取舍：
 *  1. **等级由累计经验派生**，level 列只是同一写入口落库的冗余快照。读侧一律重算，
 *     这样即使某次写入漏了 level，界面也不会显示错级（P19 `scholar_kp` 零写入的教训）。
 *  2. **体力用「懒惰恢复」而非后台任务**：只记录 lastStaminaAt，读取时按经过时间补点。
 *     常驻定时器在国产 ROM 上会被冻结，而懒惰恢复只在用户真正看/用时算一次，永远准确。
 *  3. **恢复零头不丢**：只把「真正兑现的点数」推进基准时间，剩下的分钟数留到下次。
 *  4. **满体力不累积溢出**：满时把基准点拉到 now，否则攒了 10 小时再消耗会瞬间回满。
 */
class AcademyEngine(private val configProvider: () -> BalanceConfig) {

    /** 固定配置构造（单测与只读场景）；DI 走函数式构造以支持 P2-6 运行时重载数值。 */
    constructor(config: BalanceConfig = BalanceConfig.Default) : this({ config })

    private val config: BalanceConfig get() = configProvider()

    val maxLevel: Int get() = config.maxAcademyLevel
    val staminaMax: Int get() = config.staminaMax
    val questStaminaCost: Int get() = config.questStaminaCost
    val refillGoldCost: Int get() = config.staminaRefillGoldCost
    private val intervalMs: Long get() = config.staminaRegenMinutes * 60_000L

    /** 从 [level] 升到下一级所需经验；满级返回 0。 */
    fun expToNext(level: Int): Int {
        if (level >= config.maxAcademyLevel) return 0
        val lv = level.coerceAtLeast(1)
        return config.levelBaseExp + (lv - 1) * config.levelExpStep
    }

    /** 累计经验 → 等级（1..maxAcademyLevel）。 */
    fun levelFor(totalExp: Int): Int {
        var level = 1
        var rest = totalExp.coerceAtLeast(0)
        while (level < config.maxAcademyLevel) {
            val need = expToNext(level)
            if (need <= 0 || rest < need) break
            rest -= need
            level++
        }
        return level
    }

    /** 升到 [level] 之前总共需要的经验（用于算「当前级内经验」）。 */
    fun expBeforeLevel(level: Int): Int {
        var sum = 0
        for (lv in 1 until level.coerceIn(1, config.maxAcademyLevel)) sum += expToNext(lv)
        return sum
    }

    /** 当前级内已积累的经验（满级时返回 0，界面按「已满级」显示）。 */
    fun expIntoLevel(totalExp: Int): Int {
        val level = levelFor(totalExp)
        if (level >= config.maxAcademyLevel) return 0
        return (totalExp.coerceAtLeast(0) - expBeforeLevel(level)).coerceIn(0, expToNext(level))
    }

    // ---------------- 体力 ----------------

    /** 恢复计算的结果：新体力值 + 新的计时基准点。 */
    data class StaminaTick(val stamina: Int, val lastRegenAt: Long)

    /**
     * 懒惰恢复：把 [lastRegenAt] 到 [now] 之间攒下的体力一次性结算。
     *
     * @param stamina     落库的体力值（脏数据会被钳到 0..上限）
     * @param lastRegenAt 上次结算基准时间；<=0 表示从未记录
     * @param now         当前时间
     */
    fun regen(stamina: Int, lastRegenAt: Long, now: Long): StaminaTick {
        val max = config.staminaMax
        val cur = stamina.coerceIn(0, max)
        // 满体力：不攒溢出，**也不改写基准点**（否则每次读都写库）；消耗时由调用方把基准点设为当下
        if (cur >= max) return StaminaTick(max, lastRegenAt)
        // 首次记录 / 时钟回拨：基准点归位，不白送体力
        if (lastRegenAt <= 0L || now <= lastRegenAt) return StaminaTick(cur, now)
        val points = ((now - lastRegenAt) / intervalMs).toInt()
        if (points <= 0) return StaminaTick(cur, lastRegenAt)
        val after = (cur + points).coerceAtMost(max)
        val granted = after - cur
        // 吃满上限时直接归零重计时；否则只推进已兑现的点数，零头留到下次
        val base = if (after >= max) now else lastRegenAt + granted * intervalMs
        return StaminaTick(after, base)
    }

    /** 距下一点体力恢复还有多少秒；满体力返回 0。 */
    fun secondsToNextPoint(stamina: Int, lastRegenAt: Long, now: Long): Long {
        if (stamina >= config.staminaMax) return 0L
        if (lastRegenAt <= 0L || lastRegenAt > now) return intervalMs / 1000
        val elapsed = now - lastRegenAt
        val remain = intervalMs - (elapsed % intervalMs)
        return ((remain + 999) / 1000).coerceAtLeast(1L)
    }

    fun canSpend(stamina: Int, cost: Int): Boolean = cost <= 0 || stamina >= cost

    // ---------------- 经验 / 金币 / 升级 ----------------

    /** 落库口径的书院状态（与 PlayerStateEntity 同构，避免领域层依赖 Room）。 */
    data class State(
        val level: Int = 1,
        val exp: Int = 0,
        val gold: Int = 300,
        val stamina: Int = 20,
        val lastStaminaAt: Long = 0L
    )

    /** 入账结果：新状态 + 等级变化 + 升级补的体力。 */
    data class AwardResult(
        val state: State,
        val levelBefore: Int,
        val levelAfter: Int,
        val staminaBonus: Int,
        val expGained: Int,
        val goldGained: Int
    ) {
        val leveledUp: Boolean get() = levelAfter > levelBefore
    }

    /**
     * 经验与金币入账。
     *
     * 等级**只由累计经验派生**（不信任 state.level），跨多级也能一次算对；
     * 每次升级补 [BalanceConfig.staminaOnLevelUp] 点体力，但不越过上限。
     */
    fun award(state: State, expGain: Int, goldGain: Int): AwardResult {
        val expDelta = expGain.coerceAtLeast(0)
        val goldDelta = goldGain.coerceAtLeast(0)
        val before = levelFor(state.exp)
        val totalExp = state.exp + expDelta
        val after = levelFor(totalExp)
        val bonus = if (after > before) {
            (config.staminaOnLevelUp * (after - before))
                .coerceAtMost((config.staminaMax - state.stamina).coerceAtLeast(0))
        } else 0
        return AwardResult(
            state = state.copy(
                level = after,
                exp = totalExp,
                gold = (state.gold + goldDelta).coerceAtLeast(0),
                stamina = (state.stamina + bonus).coerceAtMost(config.staminaMax)
            ),
            levelBefore = before,
            levelAfter = after,
            staminaBonus = bonus,
            expGained = expDelta,
            goldGained = goldDelta
        )
    }
}
