package com.moyun.academy.core.data.room

import android.content.Context
import androidx.room.Database
import com.moyun.academy.core.data.room.entity.SessionDraftEntity
import com.moyun.academy.core.data.room.entity.SettledSessionEntity
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.moyun.academy.core.data.room.dao.DeckDao
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.BattleAnswerEntity
import com.moyun.academy.core.data.room.entity.CardEntity
import com.moyun.academy.core.data.room.entity.ContentPackageEntity
import com.moyun.academy.core.data.room.entity.DeckCardEntity
import com.moyun.academy.core.data.room.entity.DeckEntity
import com.moyun.academy.core.data.room.entity.DeckKpEntity
import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.data.room.entity.KpPrereqEntity
import com.moyun.academy.core.data.room.entity.ManualWrongEntity
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import com.moyun.academy.core.data.room.entity.UserProfileEntity

/**
 * 墨韵学习本地数据库（裁剪重构后）。
 *
 * 26 张表 → 9 张：只保留学习闭环、题库、复习排期、卡组与内容包。
 * 游戏层（名士/抽卡/养成/成就/挑战/道具/货币/书院/编队）与 AI 配置的表全部移除。
 *
 * 版本 v8 → v9：纯删除表，不新增列。升级时把这 16 张游戏表 DROP 掉，
 * 学习数据（知识点掌握度、卡、SRS 排期、卡组、作答记录）完整保留。
 */
const val DATABASE_VERSION = 11

@Database(
    entities = [
        KnowledgePointEntity::class, KpPrereqEntity::class, CardEntity::class,
        SrsStateEntity::class, DeckEntity::class, DeckKpEntity::class, DeckCardEntity::class,
        ManualWrongEntity::class,
        BattleAnswerEntity::class, SessionDraftEntity::class, SettledSessionEntity::class,
        ContentPackageEntity::class,
        UserProfileEntity::class
    ],
    version = DATABASE_VERSION,
    exportSchema = true
)
abstract class MoyunDatabase : RoomDatabase() {
    abstract fun learningDao(): LearningDao
    abstract fun gameDao(): GameDao
    abstract fun deckDao(): DeckDao

    companion object {
        const val DB_NAME = "moyun.db"

        @Volatile
        private var INSTANCE: MoyunDatabase? = null

        fun get(context: Context): MoyunDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MoyunDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    // 不启用破坏性重建：任何 schema 变更必须提供显式 Migration（16.4 / 第 29 节）。
                    .build()
                    .also { INSTANCE = it }
            }

        /** v2（P2-13 性能）：出题按「已解锁 KP 集合」取卡、每日任务按作答时间聚合，各补一条索引。 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cards_status_kpId` ON `cards` (`status`, `kpId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_battle_answers_answeredAt` ON `battle_answers` (`answeredAt`)")
            }
        }

        /**
         * v3（P22 自选卡组）：`decks` 补创建/更新时间、删掉从未写入过的 `domainFilter`
         * （范围可从成员知识点反推，存一份就是双份真相）；`deck_card` 换成 `deck_kp`。
         *
         * 重建而非 `ALTER TABLE ... DROP COLUMN`：后者要 SQLite ≥ 3.35（Android 12+），
         * 本项目 minSdk 更低；且 `deck_card` 自建表起没有任何写入点，删除不会丢数据，
         * 迁移仍按「建新表 → 搬数据 → 删旧表 → 改名」的稳妥写法做。
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `decks_new` (" +
                        "`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "INSERT INTO `decks_new` (`id`, `name`, `createdAt`, `updatedAt`) " +
                        "SELECT `id`, `name`, 0, 0 FROM `decks`"
                )
                db.execSQL("DROP TABLE IF EXISTS `decks`")
                db.execSQL("ALTER TABLE `decks_new` RENAME TO `decks`")

                // 从未写入过（无 DAO），直接删除；换成知识点级关联
                db.execSQL("DROP TABLE IF EXISTS `deck_card`")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `deck_kp` (" +
                        "`deckId` TEXT NOT NULL, `kpId` TEXT NOT NULL, " +
                        "PRIMARY KEY(`deckId`, `kpId`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_deck_kp_kpId` ON `deck_kp` (`kpId`)")
            }
        }

        /**
         * v4（P24 金叶子经济）：两条 `ALTER TABLE ADD COLUMN` + 一笔开服礼。
         *
         *  - `player_state.lastCheckinDay`：签到按自然日幂等，需要记住上次签到是哪天；
         *  - `knowledge_points.leafMilestoneAwarded`：掌握度里程碑「每点只发一次」的标记；
         *  - `currency.leaf`：存量账号一律是 0（P23 之前零写入），十连改收金叶子后
         *    他们会立刻失去十连能力，因此给 `leaf = 0` 的账号补 10 叶，
         *    与新建库的默认值 `LeafEconomy.WELCOME_GRANT` 对齐。已有叶子的账号不动。
         *
         * 只加不改删，不需要重建表；`ADD COLUMN` 在 SQLite 3.0 起就支持，minSdk 无压力。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `player_state` ADD COLUMN `lastCheckinDay` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `knowledge_points` ADD COLUMN `leafMilestoneAwarded` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `currency` SET `leaf` = 10 WHERE `leaf` = 0")
            }
        }

        /**
         * v5（P30 周/月挑战）：新增 `challenges` 表（主题化周期目标，id 带周期键、旧周期保留为历史）。
         * 纯新增表，不动既有数据；挑战进度不进备份（与 daily_quests/achievements 同口径：
         * 周期进度属本机临时态，跨机恢复由「答题重新积累」保证反作弊底线）。
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `challenges` (" +
                        "`id` TEXT NOT NULL, " +
                        "`periodKey` TEXT NOT NULL, " +
                        "`periodType` INTEGER NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`description` TEXT NOT NULL, " +
                        "`themeDomain` TEXT, " +
                        "`target` INTEGER NOT NULL, " +
                        "`progress` INTEGER NOT NULL, " +
                        "`rewardToken` INTEGER NOT NULL, " +
                        "`claimed` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        /**
         * v6（P31 养成道具）：新增 `player_items` 表（经验书/玉樱持有，设计 9.2 材料体系）。
         * 纯新增表；道具随备份走 `BackupPayload.items`（与 currency 同级），重置一并清零。
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `player_items` (" +
                        "`itemId` TEXT NOT NULL, " +
                        "`count` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`itemId`))"
                )
            }
        }

        /**
         * v7（P33 AI 出题可追溯）：`cards` 增两列——`promptVersion` 记录提示词版本、
         * `generatedAt` 记录生成时刻（设计 13.4「每题记录 generated_by / prompt_version /
         * generated_at」）。纯新增可空/默认值列，旧卡一律 null/0，不碰题库与学习进度。
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `promptVersion` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `generatedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** P34：技能等级随突破提升（设计 9.1/17.3）。旧档按同一派生公式回填，避免升级后战力倒退。 */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `scholar_progress` ADD COLUMN `skillLevel` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("UPDATE `scholar_progress` SET `skillLevel` = `breakthrough` + 1")
            }
        }

        /**
         * v9（裁剪重构）：删除 16 张游戏层 / AI 层表，只留学习闭环所需。
         *
         * 纯 DROP，不改任何保留表的结构——掌握度、SRS 排期、卡组、作答记录原样保留。
         * `knowledge_points.leafMilestoneAwarded` 列保留（重建表代价高、且它是无害的空列）。
         *
         * `battle_answers.battleId` 列语义升级为 sessionId（本场会话标识）：
         * 统计页按它 GROUP BY 聚合出「场次」，取代原 battle_logs 提供的场次信息。
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 名士 / 抽卡 / 养成
                db.execSQL("DROP TABLE IF EXISTS `scholars`")
                db.execSQL("DROP TABLE IF EXISTS `scholar_kp`")
                db.execSQL("DROP TABLE IF EXISTS `scholar_progress`")
                db.execSQL("DROP TABLE IF EXISTS `gacha_pools`")
                db.execSQL("DROP TABLE IF EXISTS `pool_scholar`")
                db.execSQL("DROP TABLE IF EXISTS `draw_records`")
                db.execSQL("DROP TABLE IF EXISTS `currency`")
                db.execSQL("DROP TABLE IF EXISTS `pity_counter`")
                db.execSQL("DROP TABLE IF EXISTS `team_members`")
                // 任务 / 成就 / 挑战 / 道具 / 书院 / 场次汇总
                db.execSQL("DROP TABLE IF EXISTS `battle_logs`")
                db.execSQL("DROP TABLE IF EXISTS `player_state`")
                db.execSQL("DROP TABLE IF EXISTS `achievements`")
                db.execSQL("DROP TABLE IF EXISTS `daily_quests`")
                db.execSQL("DROP TABLE IF EXISTS `challenges`")
                db.execSQL("DROP TABLE IF EXISTS `player_items`")
                // AI 配置
                db.execSQL("DROP TABLE IF EXISTS `ai_model_config`")
            }
        }

        /**
         * v10：错题本手动化 + 卡组题目级成员。
         *
         * 两张纯新增表，不改既有表结构：
         *  - `manual_wrong`：用户手动钉进错题本的卡。自动收集仍走 `srs_states.lapses>0`，
         *    两者取并集显示；手动项可删，自动项不能删（保护 SRS 口径）。
         *  - `deck_card`：卡组的题目级成员，与 `deck_kp` 并存。旧卡组没有这张表的行，
         *    开战时按知识点展开的行为完全不变——升级后老用户的卡组不会少题。
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `manual_wrong` (" +
                        "`cardId` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`cardId`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `deck_card` (" +
                        "`deckId` TEXT NOT NULL, `cardId` TEXT NOT NULL, " +
                        "PRIMARY KEY(`deckId`, `cardId`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_deck_card_cardId` ON `deck_card` (`cardId`)")
            }
        }

        /**
         * 迁移框架：每个 schema 变更必须追加一条显式 Migration + 迁移测试。
         * 禁止破坏性重建（除非提供数据导出）。
         * 注意：声明顺序必须在各 Migration 之后，否则对象初始化时会拿到 null。
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE content_packages ADD COLUMN contentVersion INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE settled_sessions (sessionId TEXT NOT NULL PRIMARY KEY, outcome TEXT NOT NULL)")
                db.execSQL("CREATE TABLE session_draft (id INTEGER NOT NULL PRIMARY KEY, generation INTEGER NOT NULL, snapshot TEXT)")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
            MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11
        )
    }
}
