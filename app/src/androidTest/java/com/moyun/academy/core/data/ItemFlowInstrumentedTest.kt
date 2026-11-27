package com.moyun.academy.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.BattleAnswerEntity
import com.moyun.academy.core.data.room.entity.PlayerItemEntity
import com.moyun.academy.core.data.room.entity.ScholarProgressEntity
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.ItemCatalog
import com.moyun.academy.core.model.GrowthEvent
import com.moyun.academy.core.usecase.AcademyProgressUseCase
import com.moyun.academy.core.usecase.FeedBooksUseCase
import com.moyun.academy.core.usecase.GrowScholarUseCase
import com.moyun.academy.core.usecase.LeafEconomyUseCase
import com.moyun.academy.core.usecase.grantItems
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P31 养成道具链路的设备端测试（真实 Room，非 mock）。
 *
 * 为什么需要：真机 UI 走查在本场被设备安全锁屏挡住（ADB 无法绕过），
 * 按 P10 先例「用设备端测试补验存储链路」——道具的发放/扣除走真实 SQL，
 * 锁屏状态下 `am instrument` 照常执行。覆盖：
 *  1. 签到发银纹玉樱（复用「当天必须复习过」防刷门槛）
 *  2. 突破扣真玉樱、**不动花诏令**（P31 核心纠偏）
 *  3. UR 突破只认金纹（银纹再多也不放行）
 *  4. 喂经验书真实入账升级（只动 level/exp）
 */
@RunWith(AndroidJUnit4::class)
class ItemFlowInstrumentedTest {

    private lateinit var db: MoyunDatabase
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MoyunDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun 签到发银纹玉樱_未复习则不发() = runBlocking {
        val leaf = LeafEconomyUseCase(db.gameDao())
        val today = com.moyun.academy.core.usecase.DailyQuestService.dayStart(System.currentTimeMillis())

        // 未复习 → 签到被挡，银纹不发
        val blocked = leaf.checkIn()
        assertTrue(blocked.status is com.moyun.academy.core.domain.LeafEconomy.Checkin.NeedReview)
        assertEquals(0, db.gameDao().item(ItemCatalog.JADE_S)?.count ?: 0)

        // 当天答过一题 → 签到放行：金叶子 +1 且银纹 +1（P31 设计 9.2 玉樱来源=签到）
        db.gameDao().upsertAnswers(
            listOf(BattleAnswerEntity(battleId = "b1", cardId = "c1", correct = true, costMs = 1, grade = 5, answeredAt = today + 1000))
        )
        val ok = leaf.checkIn()
        assertTrue(ok.status is com.moyun.academy.core.domain.LeafEconomy.Checkin.Ok)
        assertEquals(1, db.gameDao().item(ItemCatalog.JADE_S)!!.count)
    }

    @Test
    fun 突破扣银纹玉樱_花诏令一分不动() = runBlocking {
        val dao = db.gameDao()
        val scholars = db.scholarDao()
        // SSR 名士（rarity 5），碎片 30、银纹 1
        scholars.upsertScholars(listOf(com.moyun.academy.core.data.room.entity.ScholarEntity(
            scholarId = "s1", name = "测试", archetype = 0, rarity = 5,
            mainDomain = "D3", subDomain = "", skillType = 0,
            baseHp = 100, baseAtk = 50, baseDef = 10, skillId = ""
        )))
        scholars.upsertProgressOne(ScholarProgressEntity(scholarId = "s1", owned = true, fragments = 30))
        dao.upsertItems(listOf(PlayerItemEntity(ItemCatalog.JADE_S, 1)))
        dao.upsertCurrency(com.moyun.academy.core.data.room.entity.CurrencyEntity(token = 300))
        val tokenBefore = dao.currency()!!.token

        val grow = GrowScholarUseCase(
            scholars, dao, db.learningDao(), GrowthEngine(),
            AcademyProgressUseCase(dao, AcademyEngine())
        )
        val r = grow.breakthrough("s1")
        assertTrue("应突破成功：$r", r is GrowScholarUseCase.Result.Ok)
        assertEquals(0, dao.item(ItemCatalog.JADE_S)!!.count)          // 银纹 -1
        assertEquals(tokenBefore, dao.currency()!!.token)              // 花诏令不动
        assertEquals(1, scholars.progress("s1")!!.breakthrough)
        // P34：设计 9.1「突破提升技能等级」必须真的落盘，并给出解锁事件
        assertEquals(2, scholars.progress("s1")!!.skillLevel)
        assertTrue((r as GrowScholarUseCase.Result.Ok).events.any {
            it.type == GrowthEvent.Type.SKILL_LEVEL_UP || it.type == GrowthEvent.Type.SKILL_UNLOCK
        })
    }

    @Test
    fun UR突破只认金纹_银纹再多不放行() = runBlocking {
        val dao = db.gameDao()
        val scholars = db.scholarDao()
        scholars.upsertScholars(listOf(com.moyun.academy.core.data.room.entity.ScholarEntity(
            scholarId = "turing", name = "图灵", archetype = 0, rarity = 6, // UR
            mainDomain = "D3", subDomain = "", skillType = 0,
            baseHp = 150, baseAtk = 80, baseDef = 20, skillId = ""
        )))
        scholars.upsertProgressOne(ScholarProgressEntity(scholarId = "turing", owned = true, fragments = 30))
        dao.upsertItems(listOf(PlayerItemEntity(ItemCatalog.JADE_S, 9))) // 只有银纹

        val grow = GrowScholarUseCase(
            scholars, dao, db.learningDao(), GrowthEngine(),
            AcademyProgressUseCase(dao, AcademyEngine())
        )
        val fail = grow.breakthrough("turing")
        assertTrue(fail is GrowScholarUseCase.Result.Fail)
        assertTrue((fail as GrowScholarUseCase.Result.Fail).reason.contains("金纹"))

        // 补金纹后成功，扣金纹不扣银纹
        dao.upsertItems(listOf(PlayerItemEntity(ItemCatalog.JADE_L, 1)))
        assertTrue(grow.breakthrough("turing") is GrowScholarUseCase.Result.Ok)
        assertEquals(0, dao.item(ItemCatalog.JADE_L)!!.count)
        assertEquals(9, dao.item(ItemCatalog.JADE_S)!!.count)
    }

    @Test
    fun 喂经验书真实入账升级() = runBlocking {
        val dao = db.gameDao()
        val scholars = db.scholarDao()
        scholars.upsertProgressOne(ScholarProgressEntity(scholarId = "s1", owned = true, level = 1, exp = 0))
        dao.grantItems(mapOf(ItemCatalog.EXP_S to 1))

        val feed = FeedBooksUseCase(scholars, dao, GrowthEngine())
        val r = feed.feed("s1", ItemCatalog.EXP_S, 1).getOrThrow()
        // 礼记 +600：曲线 50/100/… 至少升 4 级
        assertEquals(600, r.expGained)
        assertTrue("levelsGained=${r.levelsGained}", r.levelsGained >= 4)
        assertEquals(0, dao.item(ItemCatalog.EXP_S)!!.count) // 书被吃掉
        assertEquals(r.growth!!.level, scholars.progress("s1")!!.level)
    }

    /**
     * P39：挑战领取随发中高阶经验书（设计 413/9.2 收口）。
     * 真实 ChallengeService 全链：生成周期行 → 达标 → 领取 → player_items 落库断言。
     */
    @Test
    fun 挑战领取随发诗经乐府金纹() = runBlocking {
        val dao = db.gameDao()
        val service = com.moyun.academy.core.usecase.ChallengeService(dao, db.learningDao())
        // 显式落一行货币，避免「表空时 tokenBefore=0、claim 内部却按默认 300 落库」的基线错位
        dao.upsertCurrency(com.moyun.academy.core.data.room.entity.CurrencyEntity())
        val rows = service.ensurePeriod()
        assertTrue("应生成周/月挑战行", rows.isNotEmpty())

        val tokenBefore = dao.currency()?.token ?: 0
        // 周挑战 → 诗经 ×1
        val weekly = rows.first { it.id.startsWith("wch_") }
        dao.upsertChallenges(listOf(
            com.moyun.academy.core.data.room.entity.ChallengeEntity(
                id = weekly.id, periodKey = weekly.periodKey, periodType = weekly.periodType,
                title = weekly.title, description = weekly.description, themeDomain = weekly.themeDomain,
                target = weekly.target, progress = weekly.target, rewardToken = weekly.rewardToken,
                claimed = false, createdAt = 0L
            )
        ))
        assertEquals(weekly.rewardToken, service.claim(weekly.id))
        assertEquals(1, dao.item(ItemCatalog.EXP_M)!!.count)
        assertEquals(tokenBefore + weekly.rewardToken, dao.currency()!!.token)

        // 月「月度攻坚」→ 乐府 ×1；月「博闻之月」→ 金纹 ×1（P31 口径不变）
        val monthly = rows.filter { it.periodType == com.moyun.academy.core.model.Challenge.TYPE_MONTH }
        val bySuffix = monthly.associateBy { it.id.substringAfterLast('_') }
        for ((suffix, expected) in mapOf("correct" to ItemCatalog.EXP_L, "breadth" to ItemCatalog.JADE_L)) {
            val c = bySuffix.getValue(suffix)
            dao.upsertChallenges(listOf(
                com.moyun.academy.core.data.room.entity.ChallengeEntity(
                    id = c.id, periodKey = c.periodKey, periodType = c.periodType,
                    title = c.title, description = c.description, themeDomain = c.themeDomain,
                    target = c.target, progress = c.target, rewardToken = c.rewardToken,
                    claimed = false, createdAt = 0L
                )
            ))
            service.claim(c.id)
            assertEquals(1, dao.item(expected)!!.count)
        }

        // 幂等：重复领取不再发书（count 不变）、花诏令不再增加
        val tokenAfter = dao.currency()!!.token
        assertEquals(0, service.claim(weekly.id))
        assertEquals(1, dao.item(ItemCatalog.EXP_M)!!.count)
        assertEquals(tokenAfter, dao.currency()!!.token)
    }
}
