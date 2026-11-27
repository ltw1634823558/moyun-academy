package com.moyun.academy.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.importer.ContentImporter
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.PoolScholarEntity
import com.moyun.academy.core.data.room.entity.ScholarProgressEntity
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.usecase.AcademyProgressUseCase
import com.moyun.academy.core.usecase.BootstrapUseCase
import com.moyun.academy.core.usecase.ChallengeService
import com.moyun.academy.core.usecase.DailyQuestService
import com.moyun.academy.core.usecase.GetBiographyUseCase
import com.moyun.academy.core.usecase.GrowScholarUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P19 名士—知识点绑定链路的端到端测试（真实 Room + 真实 Bootstrap，非 mock）。
 *
 * 为什么需要这个测试：P19 修了一个「只在真机上才会暴露」的缺陷——
 * `ScholarDao.upsertScholarKps` 在生产代码零调用，导致 `scholar_kp` 表永远为空，
 * 于是「掌握度进化」（设计里唯一涨战力的路径）与「知识点传记」双双静默失效。
 * 之前只有真机手点才能发现，本测试把它钉死：
 *
 *  1. Bootstrap 跑完后 scholar_kp 必须非空（守断链）
 *  2. 名称绑定的 KP 必须都能在真实内容包里查到（守绑定漂移）
 *  3. 掌握度达标 + 检定全对时 evolveStar 真的成功（守成功路径，此前从未被自动化覆盖）
 *  4. 好感达标后传记返回真实正文；未达标不泄露
 */
@RunWith(AndroidJUnit4::class)
class ScholarBindingInstrumentedTest {

    private lateinit var db: MoyunDatabase
    private lateinit var bootstrap: BootstrapUseCase
    private lateinit var grow: GrowScholarUseCase
    private lateinit var biography: GetBiographyUseCase
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = runBlocking {
        // 内存库：不污染设备上真实数据，每次测试干净
        db = Room.inMemoryDatabaseBuilder(context, MoyunDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val importer = ContentImporter(db.learningDao())
        bootstrap = BootstrapUseCase(
            context, importer, db.gameDao(), db.scholarDao(),
            DailyQuestService(db.gameDao()),
            ChallengeService(db.gameDao(), db.learningDao()),
            BootstrapState(),
            // P21：启动流程多了「按战斗记录回填书院经验」，用默认数值引擎构造即可
            AcademyProgressUseCase(db.gameDao(), AcademyEngine())
        )
        bootstrap()
        grow = GrowScholarUseCase(
            db.scholarDao(), db.gameDao(), db.learningDao(), GrowthEngine(),
            // P23：升阶改为扣金币，需要书院状态入口
            AcademyProgressUseCase(db.gameDao(), AcademyEngine())
        )
        biography = GetBiographyUseCase(db.scholarDao(), db.learningDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun bootstrap_落库scholarKp且全部可在内容包中查到() = runBlocking {
        val allLinks = db.scholarDao().let { dao ->
            // 逐位名士查绑定（DAO 只有按名士查询的接口）
            com.moyun.academy.core.data.StaticContent.scholars.flatMap { s ->
                dao.scholarKpIds(s.id).map { s.id to it }
            }
        }
        // 1) 断链守卫：修复前这里必然是空列表
        assertTrue("scholar_kp 必须非空（断链修复的关键断言）", allLinks.isNotEmpty())
        assertEquals(
            "绑定条数应等于 StaticContent 声明的 kpIds 总数",
            com.moyun.academy.core.data.StaticContent.scholars.sumOf { it.kpIds.size },
            allLinks.size
        )
        // 2) 绑定漂移守卫：每个 kpId 都必须真实存在于已导入内容
        allLinks.forEach { (scholarId, kpId) ->
            val kp = db.learningDao().kp(kpId)
            assertTrue("$scholarId 绑定了不存在的内容 KP: $kpId", kp != null)
        }
    }

    @Test
    fun 领域池成员整体替换_旧残留不复存在() = runBlocking {
        // P29 真机缺陷回归：领域池成员此前是逐池 upsert（只增不删），
        // 首次启动「无专属名士回退全体」写入的成员在配置更新后永远残留——
        // 真机实测 D1「编程语言·结交池」里混着 D2/D3/D6 的 8 位名士。
        val dao = db.scholarDao()
        // 手动塞一个「不属于 D1」的残留成员（模拟历史脏数据）
        dao.upsertPoolScholars(listOf(PoolScholarEntity("pool_D1", "sch_net", 32)))
        assertTrue(dao.poolMembers("pool_D1").any { it.scholarId == "sch_net" })
        // 再次启动（initPools 幂等重建）
        bootstrap()
        val members = dao.poolMembers("pool_D1").map { it.scholarId }
        assertTrue("残留成员必须被整体替换清除: $members", "sch_net" !in members)
        val scholarMap = com.moyun.academy.core.data.StaticContent.scholarMap
        members.forEach { id ->
            val sch = scholarMap[id]!!
            assertEquals("池 pool_D1 成员必须属于 D1: $id", com.moyun.academy.core.model.Domain.D1, sch.domain)
        }
    }

    @Test
    fun 专精池落库且成员真绑定二级领域() = runBlocking {
        // P36：设计 11A.3 第 4 类卡池。真 Room 验证 Bootstrap 把专精池与成员一并落库，
        // 且池名/成员与名士真实 kpIds 一致（不回退全体、不混入未绑定名士）。
        bootstrap()
        val dao = db.scholarDao()
        val persisted = dao.observePoolsOnce().associateBy { it.id }
        val spec = com.moyun.academy.core.data.StaticContent.allPools.filter { it.specialty != null }
        assertTrue("专精池配置不应为空", spec.isNotEmpty())
        spec.forEach { p ->
            val row = persisted[p.id]
            assertTrue("专精池 ${p.id} 未落库", row != null)
            assertEquals("专精池 type 必须为 3", 3, row!!.type)
            assertTrue("专精池 ${p.id} 必须恒开放", row.isOpen)
            val members = dao.poolMembers(p.id)
            assertTrue("专精池 ${p.id} 无成员", members.isNotEmpty())
            members.forEach { m ->
                val sch = com.moyun.academy.core.data.StaticContent.scholarMap[m.scholarId]!!
                assertTrue(
                    "专精池 ${p.id} 混入未在 ${p.specialty} 绑定 KP 的名士 ${m.scholarId}",
                    sch.kpIds.any { it.startsWith("${p.specialty}.") }
                )
            }
        }
    }

    @Test
    fun 掌握度达标且检定全对时_掌握度进化真的成功() = runBlocking {
        val scholarId = "sch_arch"
        val kpIds = db.scholarDao().scholarKpIds(scholarId)
        assertTrue("前提：该名士必须已绑定 KP", kpIds.isNotEmpty())

        // 前提未满足（掌握度 0）→ 必须失败，且原因指向掌握度不足
        val failBefore = grow.evolveStar(scholarId, examAllCorrect = true)
        assertTrue("掌握度为 0 时应拒绝进化", failBefore is GrowScholarUseCase.Result.Fail)

        // 把绑定的 KP 掌握度抬到阈值以上（真实 Entity 更新，模仿答题结算的写入）
        kpIds.forEach { kpId ->
            val kp = db.learningDao().kp(kpId)!!
            db.learningDao().upsertKps(listOf(kp.copy(mastery = 0.9f)))
        }

        val starBefore = db.scholarDao().progress(scholarId)!!.starLevel
        val ok = grow.evolveStar(scholarId, examAllCorrect = true)
        assertTrue("掌握度达标 + 检定全对应进化成功，实际: $ok", ok is GrowScholarUseCase.Result.Ok)
        val after = db.scholarDao().progress(scholarId)!!
        assertEquals("星级应 +1", starBefore + 1, after.starLevel)
    }

    @Test
    fun 检定未全对时拒绝进化且不降级() = runBlocking {
        val scholarId = "sch_arch"
        db.scholarDao().scholarKpIds(scholarId).forEach { kpId ->
            val kp = db.learningDao().kp(kpId)!!
            db.learningDao().upsertKps(listOf(kp.copy(mastery = 0.9f)))
        }
        val starBefore = db.scholarDao().progress(scholarId)!!.starLevel
        val r = grow.evolveStar(scholarId, examAllCorrect = false)
        assertTrue(r is GrowScholarUseCase.Result.Fail)
        assertEquals("检定失败不降级", starBefore, db.scholarDao().progress(scholarId)!!.starLevel)
    }

    @Test
    fun 好感达标后传记返回真实正文_未达标不泄露() = runBlocking {
        val scholarId = "sch_arch"

        // 未达标：affinity = 0
        val locked = biography.invoke(scholarId)
        assertFalse("好感为 0 时不应解锁", locked.thresholdMet)
        assertTrue("未解锁时不得返回任何正文", locked.unlocked.isEmpty())
        assertTrue("应报告还有内容未解锁", locked.lockedCount > 0)

        // 达标：直接写 progress 的 affinity（与 addAffinity 的落库结果一致）
        val p = db.scholarDao().progress(scholarId)!!
        db.scholarDao().upsertProgressOne(p.copy(affinity = 100))

        val unlocked = biography.invoke(scholarId)
        assertTrue("好感 100 应解锁", unlocked.thresholdMet)
        assertTrue("解锁后应有传记条目", unlocked.unlocked.isNotEmpty())
        // 正文必须来自真实内容包（非占位/编造）
        unlocked.unlocked.forEach { entry ->
            assertTrue("传记标题不得为空", entry.title.isNotBlank())
            assertTrue("传记能力描述不得为空: ${entry.kpId}", entry.statement.isNotBlank())
            assertTrue("传记 KP 必须真实存在于库中", db.learningDao().kp(entry.kpId) != null)
        }
    }

    @Test
    fun bootstrap幂等_重复调用不重复写绑定() = runBlocking {
        val before = db.scholarDao().scholarKpIds("sch_arch").size
        bootstrap() // 再跑一次
        val after = db.scholarDao().scholarKpIds("sch_arch").size
        assertEquals("重复 Bootstrap 不应产生重复绑定（REPLACE 幂等）", before, after)
        assertTrue(before > 0)
    }
}