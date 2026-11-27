package com.moyun.academy.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.BattleLogEntity
import com.moyun.academy.core.data.room.entity.PlayerStateEntity
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.model.BattleLogEntry
import com.moyun.academy.core.model.BattlePhase
import com.moyun.academy.core.model.BattleResult
import com.moyun.academy.core.model.BattleState
import com.moyun.academy.core.usecase.AcademyProgressUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 书院养成落库链路（P21）——设备端测试，真实 Room + 真实 SQL。
 *
 * 为什么不用纯 JVM 单测：`AcademyEngine` 的算数已被 `AcademyEngineTest` 覆盖，
 * 但**「算对了却没写进去」正是本项目反复踩过的坑**（P19 的 scholar_kp 零写入、P20 的金币从未入账）。
 * 这里专门钉住三件事：
 *  1. 入账/扣体力/恢复真的落到 player_state；
 *  2. 体力「读改写」不会因为重复恢复而白送（基准点重置语义）；
 *  3. 老用户回填幂等（第二次调用不重复累加）。
 */
@RunWith(AndroidJUnit4::class)
class AcademyProgressInstrumentedTest {

    private lateinit var db: MoyunDatabase
    private lateinit var academy: AcademyProgressUseCase
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MoyunDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        academy = AcademyProgressUseCase(db.gameDao(), AcademyEngine())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun 结算入账_经验金币落库且升级补体力() = runBlocking {
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 100, gold = 300, stamina = 18))

        val r = academy.award(expGain = 30, goldGain = 15)

        assertEquals(2, r.levelAfter)
        assertTrue(r.leveledUp)
        val row = db.gameDao().playerState()
        assertNotNull(row)
        assertEquals(130, row!!.exp)
        assertEquals(2, row.level)
        assertEquals(315, row.gold)
        assertEquals(20, row.stamina)   // 18 + 5 补体力，钳到上限
    }

    @Test
    fun 闯关扣体力_并重置恢复基准点() = runBlocking {
        val now = 2_000_000_000_000L
        db.gameDao().upsertPlayerState(PlayerStateEntity(stamina = 10, lastStaminaAt = 0L))

        val r = academy.spendStamina(3, now)

        assertTrue(r.ok)
        assertEquals(7, r.snapshot.stamina)
        val row = db.gameDao().playerState()!!
        assertEquals(7, row.stamina)
        // 满体力放了很久再消耗，若不重置基准点会被瞬间补满（懒惰恢复的经典漏洞）
        assertEquals(now, row.lastStaminaAt)
    }

    @Test
    fun 体力不足_不扣减并给出缺口() = runBlocking {
        db.gameDao().upsertPlayerState(PlayerStateEntity(stamina = 2, lastStaminaAt = 0L))

        val r = academy.spendStamina(3, 2_000_000_000_000L)

        assertFalse(r.ok)
        assertEquals(1, r.shortfall)
        assertEquals(2, db.gameDao().playerState()!!.stamina)   // 一点都没扣
    }

    @Test
    fun 懒惰恢复_每三十分钟补一点并落库() = runBlocking {
        val now = 2_000_000_000_000L
        val base = now - 3 * 30 * 60_000L - 5 * 60_000L   // 3 个整周期 + 5 分钟零头
        db.gameDao().upsertPlayerState(PlayerStateEntity(stamina = 5, lastStaminaAt = base))

        val snap = academy.snapshot(now)

        assertEquals(8, snap.stamina)
        assertEquals(25 * 60L, snap.secondsToNextPoint)     // 只吃掉 3 个整周期，剩下 5 分钟零头继续攒
        assertEquals(8, db.gameDao().playerState()!!.stamina)  // 恢复结果已落库，不是只算不写
    }

    @Test
    fun 老用户回填_按战斗记录还原经验金币且幂等() = runBlocking {
        // 模拟 P0~P20 的用户：打了很多场，但 player_state.exp 一直是 0
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 0, gold = 300, stamina = 20))
        db.gameDao().upsertBattleLog(
            BattleLogEntity("b1", 1, 2, 5, 5, 3, expGained = 100, result = 1)
        )
        db.gameDao().upsertBattleLog(
            BattleLogEntity("b2", 3, 4, 5, 3, 1, expGained = 51, result = 1)
        )

        assertTrue(academy.reconcileFromBattleLogs())
        val row = db.gameDao().playerState()!!
        assertEquals(151, row.exp)
        // 金币逐场 ceil(exp/2)：50 + 26 = 76（不是 151/2 的近似）
        assertEquals(376, row.gold)
        assertEquals(AcademyEngine().levelFor(151), row.level)

        // 幂等：再次启动不得重复累加
        assertFalse(academy.reconcileFromBattleLogs())
        assertEquals(151, db.gameDao().playerState()!!.exp)
    }

    @Test
    fun 恢复备份_钳制脏值并按经验重算等级() = runBlocking {
        // 手工改过的/跨版本的备份：体力越界、金币为负、level 与 exp 不一致
        academy.restore(
            PlayerStateEntity(level = 1, exp = 300, gold = -5, stamina = 999, lastStaminaAt = -1)
        )

        val row = db.gameDao().playerState()!!
        assertEquals(300, row.exp)
        assertEquals(AcademyEngine().levelFor(300), row.level)   // 等级以经验为准
        assertEquals(0, row.gold)
        assertEquals(20, row.stamina)                            // 钳到上限
        assertEquals(0L, row.lastStaminaAt)
    }

    @Test
    fun 金币补体力_扣金币加一点_金币不足则拒绝() = runBlocking {
        db.gameDao().upsertPlayerState(PlayerStateEntity(gold = 40, stamina = 10, lastStaminaAt = 0L))

        val ok = academy.refillWithGold(2_000_000_000_000L)
        assertTrue(ok.ok)
        val row = db.gameDao().playerState()!!
        assertEquals(10, row.gold)     // 40 - 30
        assertEquals(11, row.stamina)

        db.gameDao().upsertPlayerState(PlayerStateEntity(gold = 5, stamina = 10, lastStaminaAt = 0L))
        val denied = academy.refillWithGold(2_000_000_000_000L)
        assertFalse(denied.ok)
        assertEquals(10, db.gameDao().playerState()!!.stamina)
    }

    /**
     * 结算链路（SettleBattleUseCase）真的把经验/金币写进 player_state，并把入账结果带回 UI。
     * 这是 P21 最关键的一条：结算页从 P1 起就显示「获得经验/金币」，但 P20 之前从未写库。
     */
    @Test
    fun 结算用例_经验金币真实入账并随结果返回() = runBlocking {
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 0, gold = 300, stamina = 20))
        val settle = com.moyun.academy.core.usecase.SettleBattleUseCase(
            db.gameDao(), db.learningDao(),
            com.moyun.academy.core.domain.SrsScheduler(), academy,
            db.scholarDao(), com.moyun.academy.core.domain.GrowthEngine(),
            com.moyun.academy.core.usecase.LeafEconomyUseCase(db.gameDao())
        )
        val logs = listOf(
            BattleLogEntry("c1", "sch_net", true, 1200, 10, 0.5f, false, 25),
            BattleLogEntry("c2", "sch_os", true, 1500, 12, 0.6f, false, 50)
        )
        val state = BattleState(
            phase = BattlePhase.BATTLE_WIN,
            cards = emptyList(), currentIndex = 0, team = emptyList(),
            enemyHp = 0, enemyMaxHp = 0, enemyAtk = 0,
            combo = 2, maxCombo = 2, correctCount = 2, firstMoveMine = true,
            logs = logs, floating = emptyList(), rngSeed = 1L,
            result = BattleResult(
                win = true, total = 2, correct = 2, maxCombo = 2,
                exp = 24, gold = 12, logs = logs
            )
        )

        val outcome = settle(
            com.moyun.academy.core.usecase.SettleBattleUseCase.Params(state, emptyMap(), 2_000_000_000_000L)
        )

        assertTrue(outcome.academy != null)
        assertEquals(24, outcome.academy!!.expGained)
        assertEquals(12, outcome.academy!!.goldGained)
        val row = db.gameDao().playerState()!!
        assertEquals(24, row.exp)
        assertEquals(312, row.gold)
    }
}
