package com.moyun.academy.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.BattleAnswerEntity
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.CurrencyEntity
import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.data.room.entity.PlayerStateEntity
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.LeafEconomy
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.model.BattlePhase
import com.moyun.academy.core.model.BattleResult
import com.moyun.academy.core.model.BattleScholarState
import com.moyun.academy.core.model.BattleState
import com.moyun.academy.core.model.Position
import com.moyun.academy.core.model.Rarity
import com.moyun.academy.core.model.SkillType
import com.moyun.academy.core.usecase.AcademyProgressUseCase
import com.moyun.academy.core.usecase.DailyQuestService
import com.moyun.academy.core.usecase.LeafEconomyUseCase
import com.moyun.academy.core.usecase.SettleBattleUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P24 金叶子经济（真实 Room，`am instrument` 直跑）。
 *
 * 钉住设计 11A.4 那三条产出各自的**边界**——它们全都不是「给了就行」，
 * 每一条都有可能被写成刷取漏洞：
 *  1. 签到：按自然日幂等 + 当天必须真有复习；
 *  2. 结算：只有胜场发叶，败场不发（否则「故意速死」比复习省力）；
 *  3. 里程碑：同一个知识点只发一次，第二次答对不能再发。
 */
@RunWith(AndroidJUnit4::class)
class LeafEconomyInstrumentedTest {

    private lateinit var db: MoyunDatabase
    private lateinit var leaf: LeafEconomyUseCase
    private lateinit var academy: AcademyProgressUseCase
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val now = System.currentTimeMillis()
    private val today get() = DailyQuestService.dayStart(now)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MoyunDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        leaf = LeafEconomyUseCase(db.gameDao())
        academy = AcademyProgressUseCase(db.gameDao(), AcademyEngine())
        runBlocking {
            db.gameDao().upsertPlayerState(PlayerStateEntity())
            db.gameDao().upsertCurrency(CurrencyEntity(token = 300, leaf = 0))
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun seedAnswerToday() {
        db.gameDao().upsertAnswers(
            listOf(BattleAnswerEntity(battleId = "b1", cardId = "c1", correct = true, costMs = 1000, grade = 4, answeredAt = now))
        )
    }

    private suspend fun leafNow(): Int = db.gameDao().currency()!!.leaf

    // ---------------- 签到 ----------------

    @Test
    fun 签到发一枚叶并记下签到日() = runBlocking {
        seedAnswerToday()
        val out = leaf.checkIn(now)

        assertTrue(out.ok)
        assertEquals(LeafEconomy.CHECKIN_REWARD, out.granted)
        assertEquals(1, leafNow())
        assertEquals(today, db.gameDao().playerState()!!.lastCheckinDay)
    }

    @Test
    fun 同一天重复签到不再发叶() = runBlocking {
        seedAnswerToday()
        leaf.checkIn(now)
        val second = leaf.checkIn(now)

        assertFalse(second.ok)
        assertEquals(0, second.granted)
        assertTrue(second.status is LeafEconomy.Checkin.AlreadyDone)
        assertEquals(1, leafNow())   // 仍然只有 1 枚，没有刷成 2
    }

    @Test
    fun 当天没复习不能签到() = runBlocking {
        val out = leaf.checkIn(now)

        assertFalse(out.ok)
        assertTrue(out.status is LeafEconomy.Checkin.NeedReview)
        assertEquals(0, leafNow())
        assertEquals(0L, db.gameDao().playerState()!!.lastCheckinDay) // 日期也没被写脏
    }

    @Test
    fun 跨天后可以再签一次() = runBlocking {
        // 昨天签过、今天复习过 → 应当能签
        db.gameDao().upsertPlayerState(PlayerStateEntity(lastCheckinDay = today - 86_400_000L))
        seedAnswerToday()
        val out = leaf.checkIn(now)

        assertTrue(out.ok)
        assertEquals(1, leafNow())
        assertEquals(today, db.gameDao().playerState()!!.lastCheckinDay)
    }

    @Test
    fun 签到快照与判定一致() = runBlocking {
        val before = leaf.snapshot(now)
        assertEquals(0, before.leaf)
        assertFalse(before.canCheckin)
        assertEquals("今天还没复习，先完成一次复习再来", before.blocker)

        seedAnswerToday()
        val ready = leaf.snapshot(now)
        assertTrue(ready.canCheckin)
        assertEquals(null, ready.blocker)

        leaf.checkIn(now)
        val done = leaf.snapshot(now)
        assertFalse(done.canCheckin)
        assertTrue(done.checkedInToday)
        assertEquals("今日已签到", done.blocker)
    }

    // ---------------- 结算发叶 ----------------

    private fun member(id: String, name: String) = BattleScholarState(
        scholarId = id, name = name, rarity = Rarity.SR, position = Position.FRONT,
        skillType = SkillType.SINGLE_TARGET, hp = 100, maxHp = 100, atk = 50, def = 10,
        crit = 0f, rage = 0, skillName = "技"
    )

    private fun state(correct: Int, logCardIds: List<String> = emptyList(), win: Boolean = correct > 0) = BattleState(
        phase = if (win) BattlePhase.BATTLE_WIN else BattlePhase.BATTLE_LOSE,
        cards = emptyList(), currentIndex = 0, team = listOf(member("sch_a", "甲")),
        enemyHp = if (win) 0 else 500, enemyMaxHp = 500, enemyAtk = 0,
        combo = correct, maxCombo = correct, correctCount = correct, firstMoveMine = true,
        logs = logCardIds.map {
            com.moyun.academy.core.model.BattleLogEntry(it, "sch_a", true, 1000, 10, 0.5f, false, 20)
        },
        floating = emptyList(), rngSeed = 1L,
        result = BattleResult(
            win = win, total = maxOf(correct, 1), correct = correct, maxCombo = correct,
            exp = correct * 10, gold = correct * 5, logs = emptyList()
        )
    )

    private fun settle() = SettleBattleUseCase(
        db.gameDao(), db.learningDao(), SrsScheduler(), academy,
        db.scholarDao(), GrowthEngine(), leaf
    )

    private suspend fun seedKp(mastery: Float) {
        db.learningDao().upsertKps(
            listOf(
                KnowledgePointEntity(
                    kpId = "D3.1.1.001", domainPath = "D3.1.1", title = "路径压缩",
                    statement = "", targetLevel = 1, difficulty = 1,
                    mastery = mastery, currentLevel = 1, sourceRef = "http://example.com", sortOrder = 0
                )
            )
        )
        db.learningDao().upsertCards(
            listOf(
                CardEntity(
                    cardId = "c1", kpId = "D3.1.1.001", type = 0, question = "题干",
                    answer = "A", explanation = "", difficulty = 1, extraJson = "{}",
                    sourceRef = "http://example.com", status = 1, generatedBy = "manual",
                    version = 1, updatedAt = 0
                )
            )
        )
    }

    @Test
    fun 胜场发一枚叶_速死不发() = runBlocking {
        settle()(SettleBattleUseCase.Params(state(correct = 1), emptyMap(), now))
        assertEquals(1, leafNow())

        // 速死：0 答对、未胜 → 不给叶（否则「故意送」比复习省力）
        val lose = settle()(SettleBattleUseCase.Params(state(correct = 0), emptyMap(), now))
        assertEquals(0, lose.leafGained)
        assertEquals(1, leafNow())   // 没有变成 2
    }

    @Test
    fun 未胜但答对三题也发叶() = runBlocking {
        // 真机上新号打不空敌方血，这条是新手期唯一的战斗产出路径
        val out = settle()(SettleBattleUseCase.Params(state(correct = 3, win = false), emptyMap(), now))

        assertEquals(LeafEconomy.BATTLE_REWARD, out.leafGained)
        assertEquals(1, leafNow())
    }

    @Test
    fun 未胜且只答对两题不发叶() = runBlocking {
        val out = settle()(SettleBattleUseCase.Params(state(correct = 2, win = false), emptyMap(), now))

        assertEquals(0, out.leafGained)
        assertEquals(0, leafNow())
    }

    @Test
    fun 结算入账不会抹掉签到日() = runBlocking {
        // 回归 P24 真机发现的问题：书院入账重建 PlayerStateEntity 时漏带 lastCheckinDay，
        // 导致「签完到打一场 → 签到日归零 → 同一天能再签一次」。
        seedAnswerToday()
        assertTrue(leaf.checkIn(now).ok)
        val day = db.gameDao().playerState()!!.lastCheckinDay
        assertEquals(today, day)

        settle()(SettleBattleUseCase.Params(state(correct = 3, win = false), emptyMap(), now))

        assertEquals(day, db.gameDao().playerState()!!.lastCheckinDay)
        assertFalse("结算后不该又能签一次", leaf.checkIn(now).ok)
    }

    @Test
    fun 知识点首次达八成掌握发叶且只发一次() = runBlocking {
        seedKp(mastery = 0.77f)
        // 答对一张该 KP 的卡 → mastery 0.77 + 0.05 = 0.82，跨过 0.8
        val first = settle()(SettleBattleUseCase.Params(state(correct = 1, logCardIds = listOf("c1")), emptyMap(), now))

        assertEquals(1, first.leafMilestones)
        assertEquals(LeafEconomy.BATTLE_REWARD + LeafEconomy.MILESTONE_REWARD, first.leafGained)
        assertEquals(2, leafNow())
        assertTrue(db.learningDao().kp("D3.1.1.001")!!.leafMilestoneAwarded)

        // 第二场：0.82 + 0.05 = 0.87，仍然 > 0.8，但不能重复发
        val second = settle()(SettleBattleUseCase.Params(state(correct = 1, logCardIds = listOf("c1")), emptyMap(), now))
        assertEquals(0, second.leafMilestones)
        assertEquals(LeafEconomy.BATTLE_REWARD, second.leafGained)
        assertEquals(3, leafNow())
    }

    @Test
    fun 未达阈值的知识点不发里程碑() = runBlocking {
        seedKp(mastery = 0.5f)
        val out = settle()(SettleBattleUseCase.Params(state(correct = 1, logCardIds = listOf("c1")), emptyMap(), now))

        assertEquals(0, out.leafMilestones)
        assertEquals(LeafEconomy.BATTLE_REWARD, out.leafGained)   // 只有结算奖励
        assertFalse(db.learningDao().kp("D3.1.1.001")!!.leafMilestoneAwarded)
    }
}
