package com.moyun.academy.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.data.room.entity.PlayerStateEntity
import com.moyun.academy.core.data.room.entity.ScholarKpEntity
import com.moyun.academy.core.data.room.entity.ScholarProgressEntity
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.model.*
import com.moyun.academy.core.usecase.AcademyProgressUseCase
import com.moyun.academy.core.usecase.GrowScholarUseCase
import com.moyun.academy.core.usecase.ScholarExpGain
import com.moyun.academy.core.usecase.SettleBattleUseCase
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
 * P23 名士养成链路（真实 Room，`am instrument` 直跑）。
 *
 * 钉住三件在 P22 之前根本不成立的事：
 *  1. 结算真的把经验写进 `scholar_progress`（此前 `levelUp` 只传 amount=0，名士永远 Lv.1）；
 *  2. 升阶真的扣**金币**并推进阶数（此前把花诏令当金币传，且装备位恒 0 永远失败）；
 *  3. 装备位由擅长知识点掌握度派生，3~4 件即可满足（不再要求永远凑不齐的 6 件）。
 */
@RunWith(AndroidJUnit4::class)
class ScholarGrowthInstrumentedTest {

    private lateinit var db: MoyunDatabase
    private lateinit var academy: AcademyProgressUseCase
    private lateinit var grow: GrowScholarUseCase
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MoyunDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        academy = AcademyProgressUseCase(db.gameDao(), AcademyEngine())
        grow = GrowScholarUseCase(
            db.scholarDao(), db.gameDao(), db.learningDao(), GrowthEngine(), academy
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    // ---------------- 结算：名士经验 ----------------

    private fun teamState(correct: Int, combo: Int, team: List<BattleScholarState>) = BattleState(
        phase = BattlePhase.BATTLE_WIN,
        cards = emptyList(), currentIndex = 0, team = team,
        enemyHp = 0, enemyMaxHp = 0, enemyAtk = 0,
        combo = combo, maxCombo = combo, correctCount = correct, firstMoveMine = true,
        logs = emptyList(), floating = emptyList(), rngSeed = 1L,
        result = BattleResult(
            win = correct > 0, total = maxOf(correct, 1), correct = correct, maxCombo = combo,
            exp = correct * 10 + combo * 2, gold = (correct * 10 + combo * 2) / 2, logs = emptyList()
        )
    )

    private fun member(id: String, name: String) = BattleScholarState(
        scholarId = id, name = name, rarity = Rarity.SR, position = Position.FRONT,
        skillType = SkillType.SINGLE_TARGET, hp = 100, maxHp = 100, atk = 50, def = 10,
        crit = 0f, rage = 0, skillName = "技"
    )

    private suspend fun seedProgress(id: String, level: Int = 1, exp: Int = 0, rank: Int = 0) {
        db.scholarDao().upsertProgressOne(
            ScholarProgressEntity(scholarId = id, owned = true, level = level, exp = exp, rank = rank)
        )
    }

    private fun settle() = SettleBattleUseCase(
        db.gameDao(), db.learningDao(), SrsScheduler(), academy,
        db.scholarDao(), GrowthEngine(), com.moyun.academy.core.usecase.LeafEconomyUseCase(db.gameDao())
    )

    @Test
    fun 结算给每位出战名士发经验并自动升级() = runBlocking {
        seedProgress("sch_a", level = 1, exp = 0)
        seedProgress("sch_b", level = 1, exp = 49)
        val state = teamState(correct = 2, combo = 2, team = listOf(member("sch_a", "甲"), member("sch_b", "乙")))

        val outcome = settle()(SettleBattleUseCase.Params(state, emptyMap(), 2_000_000_000_000L))

        // 经验 = 答对 2×20 + 连击 2×4 = 48（每位出战名士同额，不按人头摊薄）
        assertEquals(2, outcome.scholars.size)
        val a = outcome.scholars.first { it.scholarId == "sch_a" }
        val b = outcome.scholars.first { it.scholarId == "sch_b" }
        assertEquals(48, a.expGained)
        assertFalse(a.leveledUp)

        // 49+48=97 → Lv.1 门槛 50 → Lv.2，余 47
        assertTrue(b.leveledUp)
        assertEquals(2, b.levelAfter)

        val rowA = db.scholarDao().progress("sch_a")!!
        val rowB = db.scholarDao().progress("sch_b")!!
        assertEquals(48, rowA.exp)
        assertEquals(1, rowA.level)
        assertEquals(2, rowB.level)
        assertEquals(47, rowB.exp)
        // 名士经验不影响掌握度（学习底线）
        assertEquals(0, db.learningDao().allKps().size)
    }

    @Test
    fun 零经验战役不写库() = runBlocking {
        seedProgress("sch_a", exp = 7)
        val state = teamState(correct = 0, combo = 0, team = listOf(member("sch_a", "甲")))
        val outcome = settle()(SettleBattleUseCase.Params(state, emptyMap(), 2_000_000_000_000L))
        assertTrue(outcome.scholars.isEmpty())
        assertEquals(7, db.scholarDao().progress("sch_a")!!.exp)
    }

    @Test
    fun 结算结果只含真实存在的进度行() = runBlocking {
        // 编队里有一个没有 progress 行的 id（脏编队）：不能凭空插一条新行
        seedProgress("sch_a", exp = 0)
        val state = teamState(
            correct = 1, combo = 1,
            team = listOf(member("sch_a", "甲"), member("ghost", "幽灵"))
        )
        val outcome = settle()(SettleBattleUseCase.Params(state, emptyMap(), 2_000_000_000_000L))
        assertEquals(listOf("sch_a"), outcome.scholars.map(ScholarExpGain::scholarId))
        assertEquals(null, db.scholarDao().progress("ghost"))
    }

    // ---------------- 升阶：装备位 + 金币 ----------------

    private suspend fun seedKps(vararg mastery: Float): List<String> = mastery.mapIndexed { i, m ->
        val id = "D3.1.${i + 1}.001"
        db.learningDao().upsertKps(
            listOf(
                KnowledgePointEntity(
                    kpId = id, domainPath = "D3.1.${i + 1}", title = "KP$i",
                    statement = "", targetLevel = 1, difficulty = 1,
                    mastery = m, currentLevel = 0, sourceRef = "http://example.com/$i", sortOrder = i
                )
            )
        )
        id
    }

    @Test
    fun 升阶扣金币并推进阶数_装备位按擅长知识点掌握度派生() = runBlocking {
        val kps = seedKps(0.6f, 0.6f, 0.55f)
        db.scholarDao().upsertScholarKps(kps.map { ScholarKpEntity("sch_net", it) })
        seedProgress("sch_net", level = 20, exp = 0)
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 0, gold = 1000, stamina = 20))
        db.scholarDao().upsertCurrency(com.moyun.academy.core.data.room.entity.CurrencyEntity(token = 300))

        val info = grow.info("sch_net")!!
        assertEquals(3, info.equipped)
        assertEquals(3, info.required)       // min(3 个绑定, 6 件上限) —— 不再是死门槛
        assertEquals(500, info.goldCost)
        assertTrue(info.readiness.canRankUp)

        val r = grow.rankUp("sch_net")
        assertTrue(r is GrowScholarUseCase.Result.Ok)

        val row = db.scholarDao().progress("sch_net")!!
        assertEquals(1, row.rank)
        assertEquals(20, row.level)          // 阶数提升不改等级
        assertEquals(0, row.equippedCount)   // 升阶后装备位归零（引擎语义）
        assertEquals(500, db.gameDao().playerState()!!.gold)  // 1000 - 500，扣的是金币不是花诏令
        assertEquals(300, db.scholarDao().currency()!!.token) // 花诏令一分未动
    }

    @Test
    fun 掌握度不足时升阶被拒且不扣金币() = runBlocking {
        val kps = seedKps(0.6f, 0.2f, 0.1f)
        db.scholarDao().upsertScholarKps(kps.map { ScholarKpEntity("sch_net", it) })
        seedProgress("sch_net", level = 20)
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 0, gold = 1000, stamina = 20))

        val r = grow.rankUp("sch_net")
        assertTrue(r is GrowScholarUseCase.Result.Fail)
        assertTrue((r as GrowScholarUseCase.Result.Fail).reason.contains("装备位不足"))

        assertEquals(0, db.scholarDao().progress("sch_net")!!.rank)
        assertEquals(1000, db.gameDao().playerState()!!.gold)  // 拒绝时一分不扣
    }

    @Test
    fun 未满级时升阶被拒并给等级原因() = runBlocking {
        val kps = seedKps(0.9f, 0.9f)
        db.scholarDao().upsertScholarKps(kps.map { ScholarKpEntity("sch_net", it) })
        seedProgress("sch_net", level = 7)
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 0, gold = 2000, stamina = 20))

        val r = grow.rankUp("sch_net")
        assertTrue(r is GrowScholarUseCase.Result.Fail)
        assertNotNull((r as GrowScholarUseCase.Result.Fail).reason)
        assertTrue(r.reason.contains("等级未满"))
        assertEquals(0, db.scholarDao().progress("sch_net")!!.rank)
        assertEquals(2000, db.gameDao().playerState()!!.gold)
    }

    @Test
    fun 金币不足时升阶被拒且名士状态不变() = runBlocking {
        val kps = seedKps(0.9f, 0.9f)
        db.scholarDao().upsertScholarKps(kps.map { ScholarKpEntity("sch_net", it) })
        seedProgress("sch_net", level = 20)
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 0, gold = 120, stamina = 20))

        val r = grow.rankUp("sch_net")
        assertTrue(r is GrowScholarUseCase.Result.Fail)
        assertTrue((r as GrowScholarUseCase.Result.Fail).reason.contains("金币不足"))
        assertEquals(0, db.scholarDao().progress("sch_net")!!.rank)
        assertEquals(20, db.scholarDao().progress("sch_net")!!.level)
        assertEquals(120, db.gameDao().playerState()!!.gold)
    }

    @Test
    fun 未绑定知识点时升阶被拒并说明原因() = runBlocking {
        seedProgress("sch_net", level = 20)
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 0, gold = 5000, stamina = 20))

        val info = grow.info("sch_net")!!
        assertEquals(0, info.equipped)
        assertFalse(info.readiness.canRankUp)
        val r = grow.rankUp("sch_net")
        assertTrue(r is GrowScholarUseCase.Result.Fail)
        assertTrue((r as GrowScholarUseCase.Result.Fail).reason.contains("没有绑定擅长知识点"))
        assertEquals(5000, db.gameDao().playerState()!!.gold)
    }
}
