package com.moyun.academy.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.data.room.entity.PlayerStateEntity
import com.moyun.academy.core.data.room.entity.ScholarEntity
import com.moyun.academy.core.data.room.entity.ScholarKpEntity
import com.moyun.academy.core.data.room.entity.ScholarProgressEntity
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.domain.BattleEngine
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.QuestionEngine
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.model.*
import com.moyun.academy.core.usecase.AcademyProgressUseCase
import com.moyun.academy.core.usecase.ExamUseCase
import com.moyun.academy.core.usecase.GrowScholarUseCase
import com.moyun.academy.core.usecase.LeafEconomyUseCase
import com.moyun.academy.core.usecase.LevelUpKpUseCase
import com.moyun.academy.core.usecase.SettleBattleUseCase
import com.moyun.academy.core.usecase.StartBattleUseCase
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
 * P25 检定与进化链路（真实 Room，`am instrument` 直跑）。
 *
 * 钉住三件 P24 及以前根本不成立的事：
 *  ① `LevelUpKpUseCase` 零调用、`currentLevel` 恒为 1——图鉴写着「等级 1/4」但永远不会变；
 *  ② 名士「掌握度进化」按钮把 `examAllCorrect = true` 硬编码，点一下就升星；
 *  ③ 名士星级只喂一个成就，战斗属性完全不生效，而设计称它是「唯一真正提升战力的路径」。
 *
 * 另外钉住 P25 改动的两条口径：好感只能从「答对主领域的题」来（不再有 +10 按钮），
 * 检定战斗不写 SRS/战绩（它是考试，不是复习）。
 */
@RunWith(AndroidJUnit4::class)
class ExamChainInstrumentedTest {

    private lateinit var db: MoyunDatabase
    private lateinit var academy: AcademyProgressUseCase
    private lateinit var grow: GrowScholarUseCase
    private lateinit var exam: ExamUseCase
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val now = 2_000_000_000_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MoyunDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        academy = AcademyProgressUseCase(db.gameDao(), AcademyEngine())
        grow = GrowScholarUseCase(db.scholarDao(), db.gameDao(), db.learningDao(), GrowthEngine(), academy)
        exam = ExamUseCase(
            db.learningDao(), db.scholarDao(), GrowthEngine(), grow, LevelUpKpUseCase(db.learningDao())
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    // ---------------- 造数据 ----------------

    private suspend fun seedKp(
        id: String,
        domain: String = "D3",
        mastery: Float = 0.9f,
        level: Int = 1,
        target: Int = 4
    ) {
        db.learningDao().upsertKps(
            listOf(
                KnowledgePointEntity(
                    kpId = id, domainPath = "$domain.1.1", title = "KP-$id", statement = "",
                    targetLevel = target, difficulty = 2, mastery = mastery,
                    currentLevel = level, sourceRef = "test", sortOrder = 0
                )
            )
        )
    }

    private suspend fun seedCards(kpId: String, vararg ids: String) {
        db.learningDao().upsertCards(
            ids.map { id ->
                CardEntity(
                    cardId = id, kpId = kpId, type = 0, question = "题 $id", answer = "答案",
                    explanation = "", difficulty = 2, extraJson = "{}", sourceRef = "test",
                    status = 1, generatedBy = null, version = 1, updatedAt = 0L
                )
            }
        )
    }

    private suspend fun seedScholar(id: String, name: String, domain: String, star: Int = 1) {
        db.scholarDao().upsertScholars(
            listOf(
                ScholarEntity(
                    scholarId = id, name = name, archetype = 1, rarity = 4,
                    mainDomain = domain, subDomain = "D3.1", skillType = 0,
                    baseHp = 100, baseAtk = 50, baseDef = 10, skillId = "skill"
                )
            )
        )
        db.scholarDao().upsertProgressOne(
            ScholarProgressEntity(scholarId = id, owned = true, starLevel = star)
        )
        db.gameDao().upsertPlayerState(PlayerStateEntity(exp = 0, gold = 1000, stamina = 20))
    }

    private fun member(id: String, name: String) = BattleScholarState(
        scholarId = id, name = name, rarity = Rarity.SR, position = Position.FRONT,
        skillType = SkillType.SINGLE_TARGET, hp = 100, maxHp = 100, atk = 50, def = 10,
        crit = 0f, rage = 0, skillName = "技"
    )

    private fun log(cardId: String, scholarId: String, correct: Boolean) = BattleLogEntry(
        cardId = cardId, scholarId = scholarId, correct = correct, costMs = 2000,
        damage = if (correct) 30 else 0, masteryUsed = 0.9f,
        critTriggered = false, rageAfter = 25
    )

    private fun stateWith(logs: List<BattleLogEntry>, team: List<BattleScholarState>): BattleState {
        val correct = logs.count { it.correct }
        return BattleState(
            phase = BattlePhase.BATTLE_WIN, cards = emptyList(), currentIndex = 0, team = team,
            enemyHp = 0, enemyMaxHp = 0, enemyAtk = 0, combo = 0, maxCombo = 0,
            correctCount = correct, firstMoveMine = true,
            logs = logs, floating = emptyList(), rngSeed = 1L,
            result = BattleResult(
                win = correct > 0, total = logs.size, correct = correct, maxCombo = 0,
                exp = correct * 10, gold = correct * 5, logs = logs
            )
        )
    }

    private fun settle() = SettleBattleUseCase(
        db.gameDao(), db.learningDao(), SrsScheduler(), academy,
        db.scholarDao(), GrowthEngine(), LeafEconomyUseCase(db.gameDao())
    )

    // ---------------- 好感：只能来自答题 ----------------

    @Test
    fun `答对主领域的题才入账好感`() = runBlocking {
        seedScholar("sch_net", "网络学士", "D3")
        seedKp("D3.1.1.001", domain = "D3")
        seedKp("D2.1.1.001", domain = "D2")
        seedCards("D3.1.1.001", "c_net")
        seedCards("D2.1.1.001", "c_prog")
        val team = listOf(member("sch_net", "网络学士"))

        val outcome = settle()(
            SettleBattleUseCase.Params(
                state = stateWith(
                    listOf(
                        log("c_net", "sch_net", true),
                        log("c_prog", "sch_net", false)
                    ),
                    team
                ),
                grades = mapOf("c_net" to 4, "c_prog" to 1), now = now
            )
        )

        // D3 题答对 +2；D2 题答错 0
        assertEquals(listOf("sch_net"), outcome.affinity.map { it.scholarId })
        assertEquals(2, outcome.affinity.first().amount)
        assertEquals(2, db.scholarDao().progress("sch_net")!!.affinity)
    }

    @Test
    fun `单场好感有上限`() = runBlocking {
        seedScholar("sch_net", "网络学士", "D3")
        seedKp("D3.1.1.001", domain = "D3")
        seedCards("D3.1.1.001", "c1", "c2", "c3", "c4", "c5", "c6")
        val logs = (1..6).map { log("c$it", "sch_net", true) }

        val outcome = settle()(
            SettleBattleUseCase.Params(
                state = stateWith(logs, listOf(member("sch_net", "网络学士"))),
                grades = emptyMap(), now = now
            )
        )

        assertEquals(10, outcome.affinity.first().amount)  // 6×2=12 → 上限 10
        assertEquals(10, db.scholarDao().progress("sch_net")!!.affinity)
    }

    @Test
    fun `好感来源领域不匹配时为零`() = runBlocking {
        seedScholar("sch_ai", "人工智能学士", "D6")
        seedKp("D3.1.1.001", domain = "D3")
        seedCards("D3.1.1.001", "c1")

        val outcome = settle()(
            SettleBattleUseCase.Params(
                state = stateWith(listOf(log("c1", "sch_ai", true)), listOf(member("sch_ai", "AI"))),
                grades = emptyMap(), now = now
            )
        )

        assertTrue(outcome.affinity.isEmpty())
        assertEquals(0, db.scholarDao().progress("sch_ai")!!.affinity)
    }

    // ---------------- 知识点升级检定 ----------------

    @Test
    fun `连对达标后通过检定才升级`() = runBlocking {
        seedKp("D3.1.1.001", mastery = 0.9f, level = 1, target = 4)
        seedCards("D3.1.1.001", "c1", "c2", "c3")
        db.scholarDao().upsertScholars(
            listOf(
                ScholarEntity(
                    scholarId = "s", name = "甲", archetype = 1, rarity = 4, mainDomain = "D3",
                    subDomain = "D3.1", skillType = 0, baseHp = 100, baseAtk = 50, baseDef = 10, skillId = "k"
                )
            )
        )
        db.scholarDao().upsertProgressOne(ScholarProgressEntity(scholarId = "s", owned = true))
        // 三题连对（真实战斗才写 battle_answers）
        settle()(
            SettleBattleUseCase.Params(
                state = stateWith(
                    listOf(log("c1", "s", true), log("c2", "s", true), log("c3", "s", true)),
                    listOf(member("s", "甲"))
                ),
                grades = emptyMap(), now = now
            )
        )

        val plan = exam.prepareKpExam("D3.1.1.001")
        assertTrue(plan.isSuccess)
        assertEquals(listOf("D3.1.1.001"), plan.getOrThrow().kpIds)

        val outcome = exam.finish(plan.getOrThrow().spec, correct = 2, total = 2)
        assertTrue(outcome.passed)
        assertEquals(1, outcome.levelBefore)
        assertEquals(2, outcome.levelAfter)
        assertEquals(2, db.learningDao().kp("D3.1.1.001")!!.currentLevel)
    }

    @Test
    fun `检定未全对不升级且不降级`() = runBlocking {
        seedKp("D3.1.1.001", mastery = 0.9f, level = 2, target = 4)
        seedCards("D3.1.1.001", "c1", "c2", "c3")
        db.scholarDao().upsertScholars(
            listOf(
                ScholarEntity(
                    scholarId = "s", name = "甲", archetype = 1, rarity = 4, mainDomain = "D3",
                    subDomain = "D3.1", skillType = 0, baseHp = 100, baseAtk = 50, baseDef = 10, skillId = "k"
                )
            )
        )
        db.scholarDao().upsertProgressOne(ScholarProgressEntity(scholarId = "s", owned = true))
        settle()(
            SettleBattleUseCase.Params(
                state = stateWith(
                    listOf(log("c1", "s", true), log("c2", "s", true), log("c3", "s", true)),
                    listOf(member("s", "甲"))
                ),
                grades = emptyMap(), now = now
            )
        )

        val plan = exam.prepareKpExam("D3.1.1.001").getOrThrow()
        val outcome = exam.finish(plan.spec, correct = 2, total = 3)

        assertFalse(outcome.passed)
        assertEquals(2, outcome.levelAfter)                    // 不降级
        assertEquals(2, db.learningDao().kp("D3.1.1.001")!!.currentLevel)
    }

    @Test
    fun `连对不足时不能发起知识点检定`() = runBlocking {
        seedKp("D3.1.1.001", mastery = 0.9f, level = 1, target = 4)
        seedCards("D3.1.1.001", "c1", "c2")

        val r = exam.prepareKpExam("D3.1.1.001")
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("连续答对"))
    }

    // ---------------- 名士星级检定 ----------------

    @Test
    fun `名士检定通过才升星`() = runBlocking {
        seedScholar("sch_net", "网络学士", "D3")
        seedKp("D3.1.1.001", mastery = 0.9f)
        seedKp("D3.1.1.002", mastery = 0.85f)
        seedCards("D3.1.1.001", "c1", "c2")
        seedCards("D3.1.1.002", "c3", "c4")
        db.scholarDao().upsertScholarKps(
            listOf(ScholarKpEntity("sch_net", "D3.1.1.001"), ScholarKpEntity("sch_net", "D3.1.1.002"))
        )

        val plan = exam.prepareStarExam("sch_net").getOrThrow()
        assertTrue(plan.kpIds.containsAll(listOf("D3.1.1.001", "D3.1.1.002")))

        val ok = exam.finish(plan.spec, correct = 2, total = 2)
        assertTrue(ok.passed)
        assertEquals(2, ok.levelAfter)
        assertEquals(2, db.scholarDao().progress("sch_net")!!.starLevel)

        // 第二级检定答错一题：星级保持不变（不降级）
        val plan2 = exam.prepareStarExam("sch_net").getOrThrow()
        val fail = exam.finish(plan2.spec, correct = 1, total = 2)
        assertFalse(fail.passed)
        assertEquals(2, db.scholarDao().progress("sch_net")!!.starLevel)
    }

    @Test
    fun `满星或掌握度不足时不能发起名士检定`() = runBlocking {
        seedScholar("full", "满星学士", "D3", star = 5)
        seedKp("D3.1.1.001", mastery = 0.9f)
        seedCards("D3.1.1.001", "c1", "c2")
        db.scholarDao().upsertScholarKps(listOf(ScholarKpEntity("full", "D3.1.1.001")))
        assertTrue(exam.prepareStarExam("full").isFailure)

        seedScholar("weak", "新手学士", "D3")
        seedKp("D3.1.1.002", mastery = 0.3f)
        seedCards("D3.1.1.002", "c3", "c4")
        db.scholarDao().upsertScholarKps(listOf(ScholarKpEntity("weak", "D3.1.1.002")))
        val r = exam.prepareStarExam("weak")
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("掌握度"))
    }

    // ---------------- 检定战斗：不写 SRS/战绩 ----------------

    @Test
    fun `检定战斗按知识点出题且不落复习排期`() = runBlocking {
        seedScholar("sch_net", "网络学士", "D3")
        seedKp("D3.1.1.001", mastery = 0.9f)
        seedCards("D3.1.1.001", "c1", "c2", "c3")
        val spec = ExamSpec(
            kind = ExamSpec.Kind.SCHOLAR_STAR, scholarId = "sch_net",
            title = "名士检定 · 网络学士", levelBefore = 1
        )

        val start = StartBattleUseCase(db.learningDao(), db.scholarDao(), QuestionEngine(), BattleEngine())
        val state = start(
            StartBattleUseCase.Params(
                strategy = StartBattleUseCase.PickStrategy.EXAM,
                limit = 3,
                examKpIds = listOf("D3.1.1.001"),
                exam = spec,
                now = now
            )
        ).getOrThrow()

        assertTrue(state.practice)                       // 检定=自测，不写 SRS/战绩
        assertNotNull(state.exam)
        assertTrue(state.cards.all { it.kpId == "D3.1.1.001" })
        // P43：每 KP 备齐 3 张卡后，检定必须是满 3 题局（此前全库只有 2 张/ KP，永远凑不满）
        assertEquals(3, state.cards.size)
        assertTrue(db.learningDao().allSrs().isEmpty())
        assertTrue(db.gameDao().observeBattleLogsOnce().isEmpty())
    }

    /** P43 检定 3 题局：题库每 KP 有 3 张卡时，就绪度与出题都必须真的到 3。 */
    @Test
    fun `三张卡撑起三题局`() = runBlocking {
        seedScholar("sch_net", "网络学士", "D3")
        seedKp("D3.1.1.001", mastery = 0.9f)
        seedCards("D3.1.1.001", "c1", "c2", "c3")
        settle()(
            SettleBattleUseCase.Params(
                state = stateWith(
                    listOf(log("c1", "sch_net", true), log("c2", "sch_net", true), log("c3", "sch_net", true)),
                    listOf(member("sch_net", "网络学士"))
                ),
                grades = emptyMap(), now = now
            )
        )

        // ① 就绪度如实报 3 道（UI 的「凑不出 N 道检定题」判定用的是这个数）
        val readiness = exam.readinessOf(db.learningDao().kp("D3.1.1.001")!!)
        assertEquals(3, readiness.questionCount)
        assertTrue(readiness.canExam)

        // ② 计划题量上限 = 3
        val plan = exam.prepareKpExam("D3.1.1.001").getOrThrow()
        assertEquals(3, plan.limit)

        // ③ 真出题也满 3 道，且全来自该 KP
        val start = StartBattleUseCase(db.learningDao(), db.scholarDao(), QuestionEngine(), BattleEngine())
        val state = start(
            StartBattleUseCase.Params(
                strategy = StartBattleUseCase.PickStrategy.EXAM,
                limit = plan.limit,
                examKpIds = plan.kpIds,
                exam = plan.spec,
                now = now
            )
        ).getOrThrow()
        assertEquals(3, state.cards.size)
        assertEquals(3, state.cards.map { it.cardId }.toSet().size)   // 不重复出同一张
        assertTrue(state.cards.all { it.kpId == "D3.1.1.001" })
    }

    @Test
    fun `检定战斗的复习排期不变`() = runBlocking {
        seedScholar("sch_net", "网络学士", "D3")
        seedKp("D3.1.1.001", mastery = 0.9f)
        seedCards("D3.1.1.001", "c1", "c2")
        // 先给卡建一条排期，确认检定不碰它
        db.learningDao().upsertSrs(
            com.moyun.academy.core.data.room.entity.SrsStateEntity(
                cardId = "c1", ease = 2.5f, intervalDays = 3, repetitions = 2,
                dueDate = now + 86_400_000L, lapses = 0
            )
        )
        val before = db.learningDao().srs("c1")!!

        val start = StartBattleUseCase(db.learningDao(), db.scholarDao(), QuestionEngine(), BattleEngine())
        start(
            StartBattleUseCase.Params(
                strategy = StartBattleUseCase.PickStrategy.EXAM, limit = 2,
                examKpIds = listOf("D3.1.1.001"),
                exam = ExamSpec(ExamSpec.Kind.KP_LEVEL, kpId = "D3.1.1.001", title = "检定", levelBefore = 1),
                now = now
            )
        ).getOrThrow()

        assertEquals(before, db.learningDao().srs("c1"))
        // 只是开始战斗（没作答/没结算）：等级也不该动
        assertEquals(1, db.learningDao().kp("D3.1.1.001")!!.currentLevel)
    }

    // ---------------- P26：按级抽题 + mastery 按题型权重 ----------------

    @Test
    fun `按级抽题优先取该级题并计数补位`() = runBlocking {
        // KP 当前等级 L2；造 1 张 L2 题（选择 difficulty=2）+ 3 张 L1 题（选择 difficulty=1）
        seedKp("D3.1.1.001", mastery = 0.9f, level = 2, target = 4)
        // type=0 是 SINGLE_CHOICE（L1-L2），difficulty=2 → cardLevel=2；difficulty=1 → cardLevel=1
        db.learningDao().upsertCards(
            listOf(
                CardEntity(cardId = "l2", kpId = "D3.1.1.001", type = 0, question = "Q", answer = "A",
                    explanation = "", difficulty = 2, extraJson = "{}", sourceRef = "t",
                    status = 1, generatedBy = null, version = 1, updatedAt = 0L),
                CardEntity(cardId = "l1a", kpId = "D3.1.1.001", type = 0, question = "Q", answer = "A",
                    explanation = "", difficulty = 1, extraJson = "{}", sourceRef = "t",
                    status = 1, generatedBy = null, version = 1, updatedAt = 0L),
                CardEntity(cardId = "l1b", kpId = "D3.1.1.001", type = 0, question = "Q", answer = "A",
                    explanation = "", difficulty = 1, extraJson = "{}", sourceRef = "t",
                    status = 1, generatedBy = null, version = 1, updatedAt = 0L)
            )
        )
        // 连对 3 次（P25 要求）
        seedScholar("s", "甲", "D3")
        settle()(
            SettleBattleUseCase.Params(
                state = stateWith(
                    listOf(log("l2", "s", true), log("l1a", "s", true), log("l1b", "s", true)),
                    listOf(member("s", "甲"))
                ),
                grades = emptyMap(), now = now
            )
        )

        val plan = exam.prepareKpExam("D3.1.1.001").getOrThrow()
        // L2 本级题只有 1 张，其余 2 张是补位（MAX_EXAM_QUESTIONS=3）
        assertEquals(3, plan.spec.exactCount + plan.spec.fillerCount)
        assertEquals(1, plan.spec.exactCount)   // 1 张 L2
        assertEquals(2, plan.spec.fillerCount)  // 2 张补位
    }

    @Test
    fun `mastery按题型权重入账`() = runBlocking {
        seedKp("D3.1.1.001", mastery = 0.5f, level = 1, target = 4)
        // type=0 SINGLE_CHOICE → weight=0.04；difficulty=1 → L1；kpLevel=1 → L1>=L1 有加成
        seedCards("D3.1.1.001", "c1")
        seedScholar("s", "甲", "D3")

        settle()(
            SettleBattleUseCase.Params(
                state = stateWith(listOf(log("c1", "s", true)), listOf(member("s", "甲"))),
                grades = emptyMap(), now = now
            )
        )

        val kp = db.learningDao().kp("D3.1.1.001")!!
        // 基础 0.04 + 高等级加成 0.02 = 0.06
        assertEquals(0.56f, kp.mastery, 0.01f)
    }

    @Test
    fun `答低级题无额外加成`() = runBlocking {
        seedKp("D3.1.1.001", mastery = 0.5f, level = 3, target = 5)
        // type=0 SINGLE_CHOICE difficulty=1 → L1；kpLevel=3 → L1 < L3 无加成
        seedCards("D3.1.1.001", "c1")
        seedScholar("s", "甲", "D3")

        settle()(
            SettleBattleUseCase.Params(
                state = stateWith(listOf(log("c1", "s", true)), listOf(member("s", "甲"))),
                grades = emptyMap(), now = now
            )
        )

        val kp = db.learningDao().kp("D3.1.1.001")!!
        // 只有基础 0.04，无加成
        assertEquals(0.54f, kp.mastery, 0.01f)
    }
}
