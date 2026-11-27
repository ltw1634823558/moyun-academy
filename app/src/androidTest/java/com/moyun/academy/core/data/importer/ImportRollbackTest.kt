package com.moyun.academy.core.data.importer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.entity.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 内容包导入的**崩溃回滚**验证（P19-H 遗留项的补测）。
 *
 * 上一轮我把这条风险标为「代码结构正确但无自动化保障」——因为无法在 Room 事务内部注入崩溃。
 * 这次换了个不改生产代码的办法：直接调用 `dao.importPackage`，让**最后一步**（写包记录）
 * 因主键冲突失败，再看前三步写入的 KP / 前置 / 卡片 / SRS 是否被整体回滚。
 *
 * 为什么这样能测到事务：
 *  - `insertContentPackage` 是 `@Insert(onConflict = ABORT)`，同一 packageId 二次写入必抛异常；
 *  - 而且它是 `importPackage` 里的**最后一步**，前面四步都已经写过了；
 *  - 若没有 `@Transaction`，前四步会被真实提交，库里就会留下 KP/卡片但无包记录；
 *  - 有 `@Transaction` 时，异常触发整笔回滚，库里什么都不该剩。
 *
 * 这就是「事务是否生效」的判定性证据：去掉 `@Transaction` 后本测试必须失败。
 */
@RunWith(AndroidJUnit4::class)
class ImportRollbackTest {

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

    private fun kp(id: String) = KnowledgePointEntity(
        kpId = id, domainPath = "D3 计算机基础", title = "KP $id", statement = "能说明",
        targetLevel = 3, difficulty = 2, mastery = 0f, currentLevel = 1,
        sourceRef = "https://example.com", sortOrder = 1
    )

    private fun card(id: String, kpId: String) = CardEntity(
        cardId = id, kpId = kpId, type = 0, question = "题 $id", answer = "0",
        explanation = "解析", difficulty = 2, extraJson = "{}", sourceRef = "https://example.com",
        status = 1, generatedBy = "manual", version = 1, updatedAt = 0
    )

    private fun srs(cardId: String) = SrsStateEntity(
        cardId = cardId, ease = 2.5f, intervalDays = 0, repetitions = 0, dueDate = 0, lapses = 0
    )

    private fun pkg(id: String, kpCount: Int, cardCount: Int) = ContentPackageEntity(
        packageId = id, schemaVersion = 1, importedAt = 0, kpCount = kpCount, cardCount = cardCount
    )

    @Test
    fun 最后一步写包记录失败时前三步写入必须整体回滚() = runBlocking {
        val dao = db.learningDao()

        // 先占位：让 packageId 已存在，后续 insertContentPackage 必冲突（ABORT）
        dao.insertContentPackage(pkg("rollback-test-v1", 0, 0))

        val kp1 = kp("RB.1.1.001")
        val c1 = card("rollback-test-v1-C1", kp1.kpId)

        // 直接调 DAO：前四步写 KP/前置/卡片/SRS 都会成功，最后一步 insertContentPackage 抛异常
        val failed = runCatching {
            dao.importPackage(
                kps = listOf(kp1),
                prereqs = emptyList(),
                cards = listOf(c1),
                states = listOf(srs(c1.cardId)),
                pkg = pkg("rollback-test-v1", 1, 1)   // 同 packageId → ABORT
            )
        }
        assertTrue("最后一步应因主键冲突抛异常，实际: $failed", failed.isFailure)

        // 关键断言：前三步的写入必须被回滚
        assertEquals("KP 写入必须回滚，不得残留", 0, dao.allKps().size)
        assertEquals("卡片写入必须回滚，不得残留", 0, dao.allCards().size)
        assertNull("SRS 写入必须回滚", dao.srs(c1.cardId))
        assertEquals("原有包记录应保持原样", 0, dao.contentPackage("rollback-test-v1")!!.kpCount)
    }

    @Test
    fun 正常写入成功后四类数据与包记录都在() = runBlocking {
        val dao = db.learningDao()
        val kp1 = kp("RB.2.1.001")
        val c1 = card("ok-test-v1-C1", kp1.kpId)
        dao.importPackage(
            kps = listOf(kp1), prereqs = emptyList(), cards = listOf(c1),
            states = listOf(srs(c1.cardId)), pkg = pkg("ok-test-v1", 1, 1)
        )
        assertEquals(1, dao.allKps().size)
        assertEquals(1, dao.allCards().size)
        assertTrue("SRS 必须写入", dao.srs(c1.cardId) != null)
        assertEquals(1, dao.contentPackage("ok-test-v1")!!.kpCount)
    }
}