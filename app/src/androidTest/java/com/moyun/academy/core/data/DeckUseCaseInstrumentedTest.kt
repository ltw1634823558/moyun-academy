package com.moyun.academy.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import com.moyun.academy.core.usecase.DeckUseCase
import com.moyun.academy.core.usecase.StartBattleUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 卡组落库链路（P22）——设备端测试，真实 Room + 真实 SQL。
 *
 * 为什么必须有这一层：本项目已经因为「表建了但没人写」栽过两次
 * （P19 `scholar_kp` 零写入、P21 `player_state` 只写不读）。卡组是新启用的表，
 * 只靠 JVM 单测证明不了「保存后真的能从库里读回来、删除真的连带删成员」。
 */
@RunWith(AndroidJUnit4::class)
class DeckUseCaseInstrumentedTest {

    private lateinit var db: MoyunDatabase
    private lateinit var decks: DeckUseCase
    private lateinit var practiceStore: PracticeConfigStore
    private val now = 1_700_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, MoyunDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        practiceStore = PracticeConfigStore()
        decks = DeckUseCase(db.deckDao(), db.learningDao(), practiceStore)
        seed()
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** 两个知识点、三张卡：kp1 有两张（其中一张今天到期），kp2 一张（未到期）。 */
    private suspend fun seed() {
        db.learningDao().upsertKps(
            listOf(
                kp("D3.1.1.001", "进程与线程", mastery = 0.4f),
                kp("D3.1.1.002", "进程调度算法", mastery = 0.8f)
            )
        )
        db.learningDao().upsertCards(
            listOf(
                card("c1", "D3.1.1.001"),
                card("c2", "D3.1.1.001"),
                card("c3", "D3.1.1.002")
            )
        )
        db.learningDao().upsertSrsStates(
            listOf(
                SrsStateEntity("c1", 2.5f, 1, 1, now - day, 0),   // 到期
                SrsStateEntity("c2", 2.5f, 1, 1, now + day, 0),   // 未到期
                SrsStateEntity("c3", 2.5f, 1, 1, now + day, 0)
            )
        )
    }

    private fun kp(id: String, title: String, mastery: Float) = KnowledgePointEntity(
        kpId = id, domainPath = "$id.1", title = title, statement = "s",
        targetLevel = 2, difficulty = 2, mastery = mastery, currentLevel = 1,
        sourceRef = "test"
    )

    private fun card(id: String, kpId: String) = CardEntity(
        cardId = id, kpId = kpId, type = 0, question = "q-$id", answer = "0",
        explanation = "", difficulty = 2, extraJson = """{"options":["A","B"]}""",
        sourceRef = "test", status = 1, generatedBy = null, version = 1, updatedAt = 0
    )

    // ---------------- 建组 / 统计 ----------------

    @Test
    fun 建组后成员落库且统计正确() = runBlocking {
        val id = decks.create("进程调度", listOf("D3.1.1.001", "D3.1.1.002"), now).getOrThrow()

        // 真从库里读回来，而不是信任内存里的入参
        assertEquals(listOf("D3.1.1.001", "D3.1.1.002"), db.deckDao().kpIdsOf(id))

        val item = decks.list(now).single()
        assertEquals("进程调度", item.name)
        assertEquals(2, item.kpCount)
        assertEquals(3, item.cardCount)
        assertEquals(1, item.dueCount)                     // 只有 c1 到期
        assertTrue(item.avgMastery > 0.59f && item.avgMastery < 0.61f)  // (0.4+0.8)/2
        assertTrue(item.startable)
    }

    @Test
    fun 改名与改成员是整体替换不是追加() = runBlocking {
        val id = decks.create("旧名", listOf("D3.1.1.001", "D3.1.1.002"), now).getOrThrow()

        decks.save(id, "新名", listOf("D3.1.1.002"), now + 1000).getOrThrow()

        val item = decks.list(now + 1000).single()
        assertEquals("新名", item.name)
        assertEquals(1, item.kpCount)
        // 旧成员必须被清掉，否则卡组会越改越大
        assertEquals(listOf("D3.1.1.002"), db.deckDao().kpIdsOf(id))
        assertEquals(now + 1000, item.updatedAt)
    }

    @Test
    fun 重名与空名与空选点都会被拒且不落库() = runBlocking {
        decks.create("进程调度", listOf("D3.1.1.001"), now).getOrThrow()

        assertTrue(decks.create("进程调度", listOf("D3.1.1.002"), now).isFailure)
        assertTrue(decks.create("   ", listOf("D3.1.1.002"), now).isFailure)
        assertTrue(decks.create("另一个", emptyList(), now).isFailure)
        // 三次失败都不该留下半条记录
        assertEquals(1, db.deckDao().decksOnce().size)
    }

    @Test
    fun 删除卡组会连带删掉成员行() = runBlocking {
        val id = decks.create("待删", listOf("D3.1.1.001"), now).getOrThrow()
        assertEquals(1, db.deckDao().allMembers().size)

        decks.delete(id)

        assertNull(db.deckDao().deck(id))
        assertEquals(0, db.deckDao().allMembers().size)
        assertTrue(decks.list(now).isEmpty())
    }

    // ---------------- 开战 ----------------

    @Test
    fun 开战把成员知识点写进练习配置() = runBlocking {
        val id = decks.create("进程调度", listOf("D3.1.1.001"), now).getOrThrow()

        decks.start(id, limit = 5, practice = true, now = now).getOrThrow()

        val cfg = practiceStore.pending
        assertNotNull(cfg)
        cfg!!
        assertEquals(StartBattleUseCase.PickStrategy.DECK, cfg.strategy)
        assertEquals(PracticeConfigStore.Source.DECK, cfg.source)
        assertEquals(listOf("D3.1.1.001"), cfg.deckKpIds)
        assertEquals("进程调度", cfg.deckName)
        assertTrue(cfg.practice)
    }

    @Test
    fun 空卡组无法开战() = runBlocking {
        // 直接绕过 create 的「至少 1 个知识点」校验：模拟成员被内容包换版清空后的状态
        val id = decks.create("空组", listOf("D3.1.1.001"), now).getOrThrow()
        db.deckDao().clearMembers(id)

        assertTrue(decks.start(id, now = now).isFailure)
        assertNull(practiceStore.pending)   // 失败不能留下待消费的配置，否则进战斗页会莫名出题
    }

    // ---------------- 备份 ----------------

    @Test
    fun 备份快照可完整还原且丢掉内容包里不存在的知识点() = runBlocking {
        val id = decks.create("进程调度", listOf("D3.1.1.001", "D3.1.1.002"), now).getOrThrow()
        val snapshot = decks.snapshot()
        assertEquals(1, snapshot.size)
        assertEquals(2, snapshot.first().kpIds.size)

        // 模拟换机：新库只有 kp1，kp2 那个知识点在对方内容包里不存在
        decks.clearAll()
        db.learningDao().upsertKps(listOf(kp("D3.1.1.001", "进程与线程", 0.4f)))
        val restored = decks.restore(
            listOf(snapshot.first().copy(kpIds = listOf("D3.1.1.001", "D3.1.1.999")))
        )

        assertEquals(1, restored)
        assertEquals(id, decks.list(now).single().id)
        // 不存在的 KP 被剔除，剩下的仍在
        assertEquals(listOf("D3.1.1.001"), db.deckDao().kpIdsOf(id))
    }

    @Test
    fun 恢复空列表时不动本地卡组() = runBlocking {
        decks.create("保留我", listOf("D3.1.1.001"), now).getOrThrow()

        assertEquals(0, decks.restore(emptyList()))
        assertEquals(1, decks.list(now).size)
    }

    @Test
    fun 重置进度会清空卡组但保留知识点() = runBlocking {
        decks.create("清我", listOf("D3.1.1.001"), now).getOrThrow()

        decks.clearAll()

        assertTrue(db.deckDao().decksOnce().isEmpty())
        assertEquals(0, db.deckDao().allMembers().size)
        // 知识点与卡片不受影响：重置的是「学习计划」，不是题库
        assertEquals(2, db.learningDao().allKps().size)
        assertFalse(db.learningDao().allCards().isEmpty())
    }
}
