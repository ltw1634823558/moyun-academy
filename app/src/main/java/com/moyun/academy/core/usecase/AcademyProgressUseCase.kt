package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.entity.PlayerStateEntity
import com.moyun.academy.core.domain.AcademyEngine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 书院状态的唯一读写入口（设计方案 9.3 / 20.1）。
 *
 * 背景：`player_state` 表从 P0 建表到 P20 **只写不读**——启动时插一行默认值，之后无人问津；
 * 而结算页一直显示「获得金币 +N」，金币却从未入账。P21 把这条链路接通：
 * 经验/金币在结算时真实入账，体力按时间懒惰恢复，等级由累计经验派生。
 *
 * 为什么要一个 UseCase 而不是各页面直连 DAO：
 *  1. 体力是「读改写」资源（读→恢复→扣减→写），两个入口（结算入账、闯关扣体力）并发会双花；
 *     这里用 [Mutex] 把「读-算-写」串成临界区，Room 的单语句原子性管不到这种跨语句语义。
 *  2. 所有落库都经过同一处口径（钳制、派生等级、基准时间），不会出现某条路径写脏数据。
 *
 * 体力口径（与设计一致）：**到期复习不消耗**，只有领域闯关这类「额外挑战」扣体力。
 */
class AcademyProgressUseCase(
    private val gameDao: GameDao,
    private val engine: AcademyEngine
) {
    private val mutex = Mutex()

    /**
     * 界面用的书院状态快照（派生值算好，UI 不再自己推）。
     * @param secondsToNextPoint 距下一点体力恢复的秒数；满体力为 0
     */
    data class AcademySnapshot(
        val level: Int,
        val maxLevel: Int,
        val exp: Int,
        val expIntoLevel: Int,
        val expToNext: Int,
        val stamina: Int,
        val staminaMax: Int,
        val secondsToNextPoint: Long,
        val gold: Int,
        /** 金币补 1 点体力的价格（数值集中在 BalanceConfig，UI 不写魔法数字）。 */
        val refillGoldCost: Int
    ) {
        val isMaxLevel: Boolean get() = expToNext <= 0
        val staminaFull: Boolean get() = stamina >= staminaMax
        val expRatio: Float
            get() = if (expToNext <= 0) 1f else (expIntoLevel.toFloat() / expToNext).coerceIn(0f, 1f)
    }

    /** 结算入账结果（带到结算页做「晋升」反馈）。 */
    data class Award(
        val levelBefore: Int,
        val levelAfter: Int,
        val expGained: Int,
        val goldGained: Int,
        val staminaBonus: Int,
        val snapshot: AcademySnapshot
    ) {
        val leveledUp: Boolean get() = levelAfter > levelBefore
    }

    /** 扣体力结果；不足时带上「还差多少点」与「下一点恢复秒数」，便于给出确定文案。 */
    data class SpendResult(
        val ok: Boolean,
        val snapshot: AcademySnapshot,
        val shortfall: Int = 0
    )

    /** 金币补体力结果。 */
    data class RefillResult(
        val ok: Boolean,
        val message: String,
        val snapshot: AcademySnapshot
    )

    suspend fun snapshot(now: Long = System.currentTimeMillis()): AcademySnapshot = mutex.withLock {
        snapshotLocked(now)
    }

    /**
     * 经验 + 金币入账（仅在真实结算时调用；练习不落库，自然不会走到这里）。
     * 升级补体力一并完成，避免「升了级但体力没加」的中间态。
     */
    suspend fun award(
        expGain: Int,
        goldGain: Int,
        now: Long = System.currentTimeMillis()
    ): Award = mutex.withLock {
        val row = loadLocked(now)
        val result = engine.award(row.toState(), expGain, goldGain)
        gameDao.upsertPlayerState(result.state.toEntity(row))
        Award(
            levelBefore = result.levelBefore,
            levelAfter = result.levelAfter,
            expGained = result.expGained,
            goldGained = result.goldGained,
            staminaBonus = result.staminaBonus,
            snapshot = snapshotLocked(now, persist = false)
        )
    }

    /**
     * 扣体力（领域闯关等「额外挑战」）。成功时把恢复基准点重置为 now——
     * 否则「满体力放了很久再消耗」会立刻被补满（典型的懒惰恢复漏洞）。
     */
    suspend fun spendStamina(
        cost: Int,
        now: Long = System.currentTimeMillis()
    ): SpendResult = mutex.withLock {
        val row = loadLocked(now)
        val price = cost.coerceAtLeast(0)
        if (!engine.canSpend(row.stamina, price)) {
            return@withLock SpendResult(
                ok = false,
                snapshot = snapshotLocked(now, persist = false),
                shortfall = price - row.stamina
            )
        }
        if (price > 0) {
            gameDao.upsertPlayerState(
                row.copy(stamina = row.stamina - price, lastStaminaAt = now)
            )
        }
        SpendResult(ok = true, snapshot = snapshotLocked(now, persist = false))
    }

    /** 以金币补 1 点体力（见 P21 说明中的取舍；P23 起升阶也走金币）。 */
    suspend fun refillWithGold(now: Long = System.currentTimeMillis()): RefillResult = mutex.withLock {
        val row = loadLocked(now)
        val price = engine.refillGoldCost
        if (row.stamina >= engine.staminaMax) {
            return@withLock RefillResult(false, "体力已满，无需补充", snapshotLocked(now, persist = false))
        }
        if (row.gold < price) {
            return@withLock RefillResult(
                false,
                "金币不足（补 1 点需 $price，当前 ${row.gold}）；复习与结算都会产出金币",
                snapshotLocked(now, persist = false)
            )
        }
        gameDao.upsertPlayerState(row.copy(gold = row.gold - price, stamina = row.stamina + 1))
        RefillResult(true, "已花 $price 金币恢复 1 点体力", snapshotLocked(now, persist = false))
    }

    /**
     * 扣金币（P23：名士升阶，设计方案 9.1「升阶消耗金币」）。
     *
     * 金币是「读改写」资源，必须与结算入账、补体力共用同一把锁，否则
     * 「同一笔金币既升了阶又补了体力」的双花会真实发生。
     *
     * @return 成功时返回扣款后的快照；不足时 ok=false 且**不写库**。
     */
    suspend fun spendGold(
        cost: Int,
        now: Long = System.currentTimeMillis()
    ): SpendResult = mutex.withLock {
        val row = loadLocked(now)
        val price = cost.coerceAtLeast(0)
        if (row.gold < price) {
            return@withLock SpendResult(
                ok = false,
                snapshot = snapshotLocked(now, persist = false),
                shortfall = price - row.gold
            )
        }
        if (price > 0) {
            gameDao.upsertPlayerState(row.copy(gold = row.gold - price))
        }
        SpendResult(ok = true, snapshot = snapshotLocked(now, persist = false))
    }

    /**
     * 从备份恢复书院状态：钳制脏值 + 等级按经验重算，不信任备份里的 level 列。
     * 备份可能来自旧版本（无此字段）或被手工改过，宁可按上限收敛也不让界面显示天文数字。
     */
    suspend fun restore(state: PlayerStateEntity) = mutex.withLock {
        val exp = state.exp.coerceAtLeast(0)
        gameDao.upsertPlayerState(
            state.copy(
                userId = DEFAULT_USER,
                exp = exp,
                level = engine.levelFor(exp),
                gold = state.gold.coerceIn(0, MAX_GOLD),
                stamina = state.stamina.coerceIn(0, engine.staminaMax),
                lastStaminaAt = state.lastStaminaAt.coerceAtLeast(0L)
            )
        )
    }

    /**
     * 老用户回填（P0~P20 从未入账）：player_state.exp 仍为 0 且存在战斗记录时，
     * 按 battle_logs 还原累计经验与金币。
     *
     * 幂等守卫是「exp > 0 直接返回」：入账过就不再重复累加；清空进度会同时清空战斗记录，
     * 重置后不会把旧账再加回来。金币按 `ceil(exp/2)` 逐场取整求和（SQL 里用整数除法），
     * 与 BattleEngine 的结算公式一致，不做「总和/2」的近似。
     */
    suspend fun reconcileFromBattleLogs(): Boolean = mutex.withLock {
        val row = gameDao.playerState() ?: return@withLock false
        if (row.exp > 0) return@withLock false
        val exp = gameDao.totalExpGained()
        if (exp <= 0) return@withLock false
        val gold = gameDao.totalGoldEarned()
        gameDao.upsertPlayerState(
            row.copy(
                exp = exp,
                level = engine.levelFor(exp),
                gold = row.gold + gold,
                stamina = row.stamina.coerceIn(0, engine.staminaMax)
            )
        )
        true
    }

    // ---------------- 内部 ----------------

    /** 读状态并结算应恢复的体力；只有「真的变了」或「本来没这行」才写库（避免每分钟空写）。 */
    private suspend fun loadLocked(now: Long): PlayerStateEntity {
        val existing = gameDao.playerState()
        val row = existing ?: PlayerStateEntity()
        val tick = engine.regen(row.stamina, row.lastStaminaAt, now)
        val regened = row.copy(stamina = tick.stamina, lastStaminaAt = tick.lastRegenAt)
        if (existing == null || regened != row) {
            gameDao.upsertPlayerState(regened)
            return regened
        }
        return row
    }

    private suspend fun snapshotLocked(now: Long, persist: Boolean = true): AcademySnapshot {
        val row = if (persist) loadLocked(now) else (gameDao.playerState() ?: PlayerStateEntity())
        val exp = row.exp.coerceAtLeast(0)
        val level = engine.levelFor(exp)
        return AcademySnapshot(
            level = level,
            maxLevel = engine.maxLevel,
            exp = exp,
            expIntoLevel = engine.expIntoLevel(exp),
            expToNext = engine.expToNext(level),
            stamina = row.stamina.coerceIn(0, engine.staminaMax),
            staminaMax = engine.staminaMax,
            secondsToNextPoint = engine.secondsToNextPoint(row.stamina, row.lastStaminaAt, now),
            gold = row.gold,
            refillGoldCost = engine.refillGoldCost
        )
    }

    private fun PlayerStateEntity.toState() = AcademyEngine.State(
        level = level, exp = exp, gold = gold, stamina = stamina, lastStaminaAt = lastStaminaAt
    )

    /**
     * 引擎态 → 实体：**从原行 copy**，而不是新建一个 `PlayerStateEntity`。
     *
     * 这条曾经踩过坑（P24 真机验证时发现）：早先这里是「新建实体只填引擎管得到的 6 个字段」，
     * 于是新加的 `lastCheckinDay` 每次结算都被默认值 0 抹掉——
     * 用户签完到打一场，第二天又能签，等于每天能领两次。
     * 从 `base` 复制可以让「引擎不认识的列」自动存活，后续再加字段也不会重演。
     */
    private fun AcademyEngine.State.toEntity(base: PlayerStateEntity) = base.copy(
        userId = DEFAULT_USER, level = level, exp = exp, gold = gold,
        stamina = stamina, lastStaminaAt = lastStaminaAt
    )

    private companion object {
        const val DEFAULT_USER = "default"

        /** 防脏备份：金币上限取一个「正常玩一辈子也到不了」的数，仅用于挡住溢出/篡改。 */
        const val MAX_GOLD = 10_000_000
    }
}
