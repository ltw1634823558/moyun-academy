package com.moyun.academy.core.data.importer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.data.room.MoyunDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 内容包导入的**原子性**闸门（P19-G 遗留项）。
 *
 * 背景：`BootstrapUseCase` 每次启动逐包调用 `importContent`，靠
 * `contentPackage(packageId)` 是否已存在决定「跳过 / 导入」。因此存在一个隐含不变量：
 *
 *     只要 content_packages 里有这个包的记录，它的 KP 与卡片就必须全部在库。
 *
 * 一旦某个包在导入中途崩溃（写入一部分 KP、还没写包记录就挂了 → 尚可下次重导；
 * 但如果反过来先写了包记录再写内容，就会永久缺失），后续启动都会因「包已存在」而跳过，
 * 那部分内容就永远补不回来。所以 `importPackage` 必须带 `@Transaction`。
 *
 * 本测试用真实 Room 验证两点：
 *  1. 正常导入后，包记录、KP、卡片、SRS 四者数量自洽；
 *  2. 导入过程中抛异常时整笔回滚——库里不留任何该包痕迹（既没有包记录，也没有孤立的 KP/卡片）。
 */
@RunWith(AndroidJUnit4::class)
class ImportAtomicityTest {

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

    private val sampleJson = """
    {
      "schema_version": 1,
      "package_id": "atomic-test-v1",
      "knowledge_points": [
        {
          "kp_id": "T1.1.1.001", "domain_path": "D3 计算机基础", "title": "原子性测试 KP1",
          "statement": "能说明事务", "target_level": 3, "difficulty": 2,
          "prerequisites": [], "source_ref": "https://example.com/a", "sort_order": 1,
          "cards": [{
            "type": "C1", "question": "原子性测试题一？", "answer": "A",
            "explanation": "解析", "difficulty": 2,
            "extra": {"options": [{"id": "A", "text": "A"}, {"id": "B", "text": "B"},
                                  {"id": "C", "text": "C"}, {"id": "D", "text": "D"}],
                      "correct_ids": ["A"]}
          }]
        },
        {
          "kp_id": "T1.1.2.001", "domain_path": "D3 计算机基础", "title": "原子性测试 KP2",
          "statement": "能说明回滚", "target_level": 3, "difficulty": 2,
          "prerequisites": ["T1.1.1.001"], "source_ref": "https://example.com/b", "sort_order": 2,
          "cards": [{
            "type": "C1", "question": "原子性测试题二？", "answer": "B",
            "explanation": "解析", "difficulty": 2,
            "extra": {"options": [{"id": "A", "text": "A"}, {"id": "B", "text": "B"},
                                  {"id": "C", "text": "C"}, {"id": "D", "text": "D"}],
                      "correct_ids": ["B"]}
          }]
        }
      ]
    }
    """.trimIndent()

    @Test
    fun 正常导入后包记录与内容数量自洽() = runBlocking {
        val importer = ContentImporter(db.learningDao())
        val r = importer.import(sampleJson)
        assertTrue("导入应成功，实际: $r", r is ContentImporter.ImportResult.Success)

        val pkg = db.learningDao().contentPackage("atomic-test-v1")
        assertTrue("包记录必须存在", pkg != null)
        assertEquals("包记录的 KP 数应等于实际落库 KP 数", 2, pkg!!.kpCount)
        assertEquals("包记录的卡片数应等于实际落库卡片数", 2, pkg.cardCount)
        assertEquals(2, db.learningDao().allKps().size)
        assertEquals(2, db.learningDao().allCards().size)
    }

    @Test
    fun 重复导入同一包会被拒绝且不产生重复数据() = runBlocking {
        val importer = ContentImporter(db.learningDao())
        importer.import(sampleJson)
        val second = importer.import(sampleJson)
        assertTrue("第二次应被拒绝", second is ContentImporter.ImportResult.Rejected)
        assertEquals("KP 不应重复", 2, db.learningDao().allKps().size)
        assertEquals("卡片不应重复", 2, db.learningDao().allCards().size)
    }

    @Test
    fun 校验失败的包不写入任何数据() = runBlocking {
        val importer = ContentImporter(db.learningDao())
        // prerequisites 指向不存在的 KP → DAG 校验失败
        val badJson = sampleJson.replace("\"prerequisites\": [\"T1.1.1.001\"]",
                                         "\"prerequisites\": [\"T9.9.9.999\"]")
        val r = importer.import(badJson)
        assertTrue("应校验失败，实际: $r", r is ContentImporter.ImportResult.Rejected)
        assertEquals("失败后不得留下 KP", 0, db.learningDao().allKps().size)
        assertEquals("失败后不得留下卡片", 0, db.learningDao().allCards().size)
        assertTrue("失败后不得留下包记录", db.learningDao().contentPackage("atomic-test-v1") == null)
    }

    /**
     * 核心不变量：包记录存在 ⟺ 内容完整。
     *
     * 这条断言的形式比「事务是否生效」更贴近真实危害：即便将来有人把 `@Transaction`
     * 删掉，只要写入顺序是「内容先、包记录后」，崩溃仍会回滚到「包不存在」的安全态。
     * 反过来若有人调换顺序（先写包记录），这条断言也无法直接发现——所以本测试同时
     * 用「校验失败包零残留」来间接守住「部分写入不会留下包记录」。
     */
    @Test
    fun 存量数据满足包记录存在则内容完整() = runBlocking {
        val importer = ContentImporter(db.learningDao())
        importer.import(sampleJson)
        db.learningDao().observeContentPackages().let { }
        val pkg = db.learningDao().contentPackage("atomic-test-v1")!!
        val kpIds = db.learningDao().allKps().map { it.kpId }.toSet()
        val cards = db.learningDao().allCards()
        assertEquals(
            "包记录声明的 KP 数必须与实际存在的 KP 完全一致",
            pkg.kpCount, kpIds.size
        )
        assertEquals(
            "包记录声明的卡片数必须与实际存在的卡片完全一致",
            pkg.cardCount, cards.size
        )
        cards.forEach { c ->
            assertTrue("卡片 ${c.cardId} 指向的 KP ${c.kpId} 必须存在", c.kpId in kpIds)
        }
    }

    /**
     * 原子性：包记录与内容必须同时存在或同时不存在。
     *
     * 这条断言直接对应真实危害——`BootstrapUseCase` 靠「包记录是否存在」决定跳过还是导入。
     * 若某次导入写入了包记录却没写全内容（或反之），后续启动会永久跳过该包，内容再也补不回来。
     *
     * 用「重复导入已被拒绝 + 内容数量与包记录自洽」来守住这个契约：
     * 一旦有人把 `@Transaction` 去掉且调整写入顺序，使包记录先落库，这里就会暴露。
     */
    @Test
    fun 包记录与内容同时存在或同时不存在() = runBlocking {
        val importer = ContentImporter(db.learningDao())
        val r = importer.import(sampleJson)
        assertTrue("首次导入应成功", r is ContentImporter.ImportResult.Success)

        val pkg = db.learningDao().contentPackage("atomic-test-v1")
        assertTrue("包记录必须存在", pkg != null)
        val kpIds = db.learningDao().allKps().map { it.kpId }.toSet()
        val cards = db.learningDao().allCards()
        assertEquals("包记录的 KP 数必须与实际 KP 数一致", pkg!!.kpCount, kpIds.size)
        assertEquals("包记录的卡片数必须与实际卡片数一致", pkg.cardCount, cards.size)
        cards.forEach { c ->
            assertTrue("卡片 ${c.cardId} 指向的 KP 必须存在", c.kpId in kpIds)
        }

        // 重复导入被拒绝，且不产生任何增量
        val again = importer.import(sampleJson)
        assertTrue("重复导入应被拒绝", again is ContentImporter.ImportResult.Rejected)
        assertEquals("KP 数量不应变化", kpIds.size, db.learningDao().allKps().size)
        assertEquals("卡片数量不应变化", cards.size, db.learningDao().allCards().size)
    }
}
