package com.moyun.academy.core.data.room

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Room 迁移测试（P3）：v1 → v2。
 *
 * 覆盖点：
 *  1. 用导出的 v1 schema 建库（不靠手写 SQL），保证「旧库真实形态」；
 *  2. 跑 MIGRATION_1_2 并用 validate = true 让 Room 校验迁移后的 schema 与实体一致；
 *  3. 断言新增的两个索引确实存在（查询走索引的前提）。
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test.db"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MoyunDatabase::class.java
    )

    @Test
    fun migrate1To2_addsIndexesAndKeepsSchemaValid() {
        // 1) 建 v1 库并写入一行，验证迁移不丢数据
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL(
                "INSERT INTO cards (cardId, kpId, type, question, answer, explanation, difficulty, extraJson, sourceRef, status, generatedBy, version, updatedAt) " +
                    "VALUES ('c1','D3.1.1.001',0,'题干','A','解析',2,'{}','http',1,'manual',1,0)"
            )
        }

        // 2) 迁移到 v2，并让 Room 校验 schema 是否与当前实体一致
        val db = helper.runMigrationsAndValidate(dbName, 2, true, MoyunDatabase.MIGRATION_1_2)

        // 3) 新索引存在
        val indexes = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type='index'").use { c ->
            while (c.moveToNext()) indexes += c.getString(0)
        }
        assertTrue("缺少复合索引 index_cards_status_kpId", indexes.contains("index_cards_status_kpId"))
        assertTrue("缺少 answeredAt 索引", indexes.contains("index_battle_answers_answeredAt"))

        // 4) 旧数据仍在
        db.query("SELECT COUNT(*) FROM cards").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }

        // 5) 版本号推进
        db.query("PRAGMA user_version").use { c ->
            c.moveToFirst()
            assertEquals(2, c.getInt(0))
        }
    }

    /**
     * v2 → v3（P22 自选卡组）：`decks` 重建（补 createdAt/updatedAt、去掉 domainFilter）、
     * `deck_card` 换成 `deck_kp`。
     *
     * 两条要点：
     *  1. 旧 `decks` 里的行必须原样活下来（迁移不能为了换结构而清空用户数据——
     *     虽然本阶段之前没有任何写入点，但写法必须能扛住「真有数据」的场景）；
     *  2. `validate = true` 让 Room 把迁移结果与实体定义逐列比对，
     *     列名/类型/NOT NULL/主键错一个都会直接失败。
     */
    @Test
    fun migrate2To3_deckSchemaRebuiltAndDataKept() {
        // 1) 建 v2 库并塞一行卡组（v2 的 decks 有 domainFilter 列）
        helper.createDatabase(dbName, 2).use { db ->
            db.execSQL(
                "INSERT INTO decks (id, name, domainFilter) VALUES ('deck-1', '进程调度', 'D3')"
            )
        }

        // 2) 迁移到 v3 并校验 schema
        val db = helper.runMigrationsAndValidate(dbName, 3, true, MoyunDatabase.MIGRATION_2_3)

        // 3) 旧行还在，且新列有值（默认 0，不出现 NOT NULL 违约）
        db.query("SELECT name, createdAt, updatedAt FROM decks WHERE id = 'deck-1'").use { c ->
            assertTrue("旧卡组行丢失", c.moveToFirst())
            assertEquals("进程调度", c.getString(0))
            assertEquals(0L, c.getLong(1))
            assertEquals(0L, c.getLong(2))
        }

        // 4) 旧表已删除、新表与索引就位
        val tables = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
            while (c.moveToNext()) tables += c.getString(0)
        }
        assertTrue("deck_kp 未创建", tables.contains("deck_kp"))
        assertFalse("deck_card 应已删除", tables.contains("deck_card"))

        val indexes = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type='index'").use { c ->
            while (c.moveToNext()) indexes += c.getString(0)
        }
        assertTrue("缺少 index_deck_kp_kpId", indexes.contains("index_deck_kp_kpId"))

        // 5) 版本号推进
        db.query("PRAGMA user_version").use { c ->
            c.moveToFirst()
            assertEquals(3, c.getInt(0))
        }
    }

    /**
     * v3 → v4（P24 金叶子经济）：两条 `ADD COLUMN` + 一笔开服礼。
     *
     * 三条都得验，任何一条漏了都会在真机上出事：
     *  1. `player_state.lastCheckinDay` / `knowledge_points.leafMilestoneAwarded` 存在且默认 0
     *     （`ADD COLUMN ... NOT NULL` 必须带 DEFAULT，否则旧行直接违约）；
     *  2. `leaf = 0` 的存量账号被补到 10——不补的话，十连改收金叶子后存量用户当场失去十连能力；
     *  3. `leaf > 0` 的账号**不能**被覆盖成 10（有人可能已经通过备份恢复拿到叶子）。
     */
    @Test
    fun migrate3To4_leafColumnsAddedAndWelcomeGrantOnlyForZero() {
        helper.createDatabase(dbName, 3).use { db ->
            db.execSQL(
                "INSERT INTO player_state (userId, level, exp, gold, stamina, lastStaminaAt, settingsJson) " +
                    "VALUES ('default', 3, 120, 500, 18, 0, '{}')"
            )
            db.execSQL("INSERT INTO currency (userId, token, leaf) VALUES ('default', 300, 0)")
            db.execSQL("INSERT INTO currency (userId, token, leaf) VALUES ('other', 50, 7)")
            db.execSQL(
                "INSERT INTO knowledge_points (kpId, domainPath, title, statement, targetLevel, difficulty, mastery, currentLevel, sourceRef, sortOrder) " +
                    "VALUES ('D3.1.1.001', 'D3.1.1', '路径压缩', '', 1, 2, 0.55, 2, 'http://example.com', 0)"
            )
        }

        val db = helper.runMigrationsAndValidate(dbName, 4, true, MoyunDatabase.MIGRATION_3_4)

        // 1) 存量书院状态完好，新列默认 0
        db.query("SELECT level, exp, gold, stamina, lastCheckinDay FROM player_state WHERE userId = 'default'").use { c ->
            assertTrue("旧书院状态丢失", c.moveToFirst())
            assertEquals(3, c.getInt(0))
            assertEquals(120, c.getInt(1))
            assertEquals(500, c.getInt(2))
            assertEquals(18, c.getInt(3))
            assertEquals(0L, c.getLong(4))
        }

        // 2) leaf = 0 → 补到 10；leaf = 7 → 保持 7
        db.query("SELECT leaf FROM currency WHERE userId = 'default'").use { c ->
            c.moveToFirst()
            assertEquals(10, c.getInt(0))
        }
        db.query("SELECT leaf FROM currency WHERE userId = 'other'").use { c ->
            c.moveToFirst()
            assertEquals(7, c.getInt(0))
        }

        // 3) 知识点新列默认 0（未发放），掌握度不被迁移改动
        db.query("SELECT mastery, leafMilestoneAwarded FROM knowledge_points WHERE kpId = 'D3.1.1.001'").use { c ->
            assertTrue("旧知识点丢失", c.moveToFirst())
            assertEquals(0.55f, c.getFloat(0), 0.0001f)
            assertEquals(0, c.getInt(1))
        }

        db.query("PRAGMA user_version").use { c ->
            c.moveToFirst()
            assertEquals(4, c.getInt(0))
        }
    }

    /**
     * P30：v4 → v5 新增 `challenges` 表（周/月挑战）。
     * 纯新增表——旧数据不动；新表可写可读；版本号推进。
     */
    @Test
    fun migrate4To5_challengesTableAddedAndOldDataKept() {
        helper.createDatabase(dbName, 4).use { db ->
            db.execSQL(
                "INSERT INTO daily_quests (id, title, target, progress, rewardGold, rewardToken, questDate, claimed) " +
                    "VALUES ('q_review_123', '完成 5 张到期卡复习', 5, 0, 0, 50, 123, 0)"
            )
            db.execSQL("INSERT INTO currency (userId, token, leaf) VALUES ('default', 300, 10)")
        }

        val db = helper.runMigrationsAndValidate(dbName, 5, true, MoyunDatabase.MIGRATION_4_5)

        // 1) 新表可写可读（含 themeDomain 可空：月挑战为 NULL）
        db.execSQL(
            "INSERT INTO challenges (id, periodKey, periodType, title, description, themeDomain, target, progress, rewardToken, claimed, createdAt) " +
                "VALUES ('wch_2026W47_D2_correct', '2026W47', 0, '程序设计攻坚', '本周在程序设计领域答对 30 道题', 'D2', 30, 0, 60, 0, 1)"
        )
        db.execSQL(
            "INSERT INTO challenges (id, periodKey, periodType, title, description, themeDomain, target, progress, rewardToken, claimed, createdAt) " +
                "VALUES ('mch_2026-11_correct', '2026-11', 1, '月度攻坚', '本月累计答对 300 道题', NULL, 300, 0, 150, 0, 1)"
        )
        db.query("SELECT COUNT(*) FROM challenges").use { c ->
            c.moveToFirst()
            assertEquals(2, c.getInt(0))
        }
        db.query("SELECT themeDomain FROM challenges WHERE id = 'mch_2026-11_correct'").use { c ->
            c.moveToFirst()
            assertTrue(c.isNull(0))
        }

        // 2) 旧数据一动不动
        db.query("SELECT COUNT(*) FROM daily_quests").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }
        db.query("SELECT token, leaf FROM currency WHERE userId = 'default'").use { c ->
            c.moveToFirst()
            assertEquals(300, c.getInt(0))
            assertEquals(10, c.getInt(1))
        }

        // 3) 版本号推进
        db.query("PRAGMA user_version").use { c ->
            c.moveToFirst()
            assertEquals(5, c.getInt(0))
        }
    }

    /**
     * P31：v5 → v6 新增 `player_items` 表（经验书/玉樱道具持有）。
     * 纯新增表——旧数据不动；新表可写可读；版本号推进。
     */
    @Test
    fun migrate5To6_playerItemsTableAddedAndOldDataKept() {
        helper.createDatabase(dbName, 5).use { db ->
            db.execSQL("INSERT INTO currency (userId, token, leaf) VALUES ('default', 300, 5)")
            db.execSQL(
                "INSERT INTO challenges (id, periodKey, periodType, title, description, themeDomain, target, progress, rewardToken, claimed, createdAt) " +
                    "VALUES ('mch_2026-11_correct', '2026-11', 1, '月度攻坚', '本月累计答对 300 道题', NULL, 300, 0, 150, 0, 1)"
            )
        }

        val db = helper.runMigrationsAndValidate(dbName, 6, true, MoyunDatabase.MIGRATION_5_6)

        // 1) 新表可写可读
        db.execSQL("INSERT INTO player_items (itemId, count) VALUES ('book_s', 3)")
        db.execSQL("INSERT INTO player_items (itemId, count) VALUES ('jade_s', 1)")
        db.query("SELECT count FROM player_items WHERE itemId = 'book_s'").use { c ->
            c.moveToFirst()
            assertEquals(3, c.getInt(0))
        }

        // 2) 旧数据一动不动
        db.query("SELECT token, leaf FROM currency WHERE userId = 'default'").use { c ->
            c.moveToFirst()
            assertEquals(300, c.getInt(0))
            assertEquals(5, c.getInt(1))
        }
        db.query("SELECT COUNT(*) FROM challenges").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }

        // 3) 版本号推进
        db.query("PRAGMA user_version").use { c ->
            c.moveToFirst()
            assertEquals(6, c.getInt(0))
        }
    }

    /**
     * P33：v6 → v7 给 cards 加 promptVersion / generatedAt（设计 13.4 可追溯）。
     * 纯新增可空/默认值列——旧卡必须原样保留、新列默认 null/0、Room 校验通过。
     */
    @Test
    fun migrate6To7_generationTraceColumnsAddedAndOldCardsKept() {
        helper.createDatabase(dbName, 6).use { db ->
            db.execSQL(
                "INSERT INTO cards (cardId, kpId, type, question, answer, explanation, difficulty, extraJson, sourceRef, status, generatedBy, version, updatedAt) " +
                    "VALUES ('legacy','D3.1.1.001',0,'存储程序的核心思想是什么？','0','程序与数据统一存放于存储器。',2,'{}','http',1,'manual',1,0)"
            )
            db.execSQL("INSERT INTO currency (userId, token, leaf) VALUES ('default', 300, 5)")
        }

        val db = helper.runMigrationsAndValidate(dbName, 7, true, MoyunDatabase.MIGRATION_6_7)

        db.query("SELECT question, answer, generatedBy, promptVersion, generatedAt FROM cards WHERE cardId = 'legacy'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("存储程序的核心思想是什么？", c.getString(0))
            assertEquals("0", c.getString(1))
            assertEquals("manual", c.getString(2))
            assertTrue(c.isNull(3))
            assertEquals(0L, c.getLong(4))
        }
        db.query("SELECT token, leaf FROM currency WHERE userId = 'default'").use { c ->
            c.moveToFirst()
            assertEquals(300, c.getInt(0))
            assertEquals(5, c.getInt(1))
        }
        db.query("PRAGMA user_version").use { c ->
            c.moveToFirst()
            assertEquals(7, c.getInt(0))
        }
    }

    /**
     * P34：v7 → v8 给 scholar_progress 加 skillLevel（设计 9.1/17.3 技能等级）。
     * 旧档按同一派生公式回填 breakthrough+1，升级后不能出现「突破过但技能 Lv.1」的战力倒退。
     */
    @Test
    fun migrate7To8_skillLevelBackfilledAndProgressKept() {
        helper.createDatabase(dbName, 7).use { db ->
            db.execSQL(
                "INSERT INTO scholar_progress (scholarId, owned, level, rank, breakthrough, affinity, fragments, starLevel, exp, equippedCount) " +
                    "VALUES ('legacy', 1, 10, 1, 3, 20, 10, 2, 100, 0)"
            )
            db.execSQL(
                "INSERT INTO scholar_progress (scholarId, owned, level, rank, breakthrough, affinity, fragments, starLevel, exp, equippedCount) " +
                    "VALUES ('fresh', 1, 1, 0, 0, 0, 0, 1, 0, 0)"
            )
        }

        val db = helper.runMigrationsAndValidate(dbName, 8, true, MoyunDatabase.MIGRATION_7_8)

        db.query("SELECT skillLevel, level, rank, breakthrough, starLevel FROM scholar_progress WHERE scholarId = 'legacy'")
            .use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(4, c.getInt(0)) // breakthrough 3 → 技能 Lv.4
                assertEquals(10, c.getInt(1))
                assertEquals(1, c.getInt(2))
                assertEquals(3, c.getInt(3))
                assertEquals(2, c.getInt(4))
            }
        db.query("SELECT skillLevel FROM scholar_progress WHERE scholarId = 'fresh'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        db.query("PRAGMA user_version").use { c ->
            c.moveToFirst()
            assertEquals(8, c.getInt(0))
        }
    }
}
