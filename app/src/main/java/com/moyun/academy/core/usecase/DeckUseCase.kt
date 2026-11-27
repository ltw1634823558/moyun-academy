package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.PracticeConfigStore
import com.moyun.academy.core.data.room.dao.DeckDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.DeckEntity
import com.moyun.academy.core.data.room.entity.DeckKpEntity
import com.moyun.academy.core.data.toCard
import com.moyun.academy.core.domain.DeckRules
import com.moyun.academy.core.model.SrsState
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 自选卡组用例（P22）：建组 / 改组 / 删组 / 统计 / 发起一场卡组战斗 / 备份恢复。
 *
 * 三处设计取舍：
 *  1. **成员按知识点而非卡片**：内容包会持续补卡，卡级集合会把同一知识点后续新增的卡
 *     漏在组外；用户心智里的「进程调度」本来也是知识点。开战时才把 KP 展开成卡。
 *  2. **统计在这里算，不写 SQL**：口径（到期/平均掌握度/失联 KP）是产品语义，
 *     写进 SQL 后每次调整都要迁移；数据量（数百 KP、数百卡）全量算一遍毫秒级。
 *  3. **串行化写入**：建组有数量上限，并发点两次「新建」可能同时通过校验，
 *     用 [Mutex] 把「读现有 → 校验 → 写」圈成临界区（与 P21 体力同一类问题）。
 */
@Singleton
class DeckUseCase @Inject constructor(
    private val deckDao: DeckDao,
    private val learningDao: LearningDao,
    private val practiceStore: PracticeConfigStore
) {
    private val writeLock = Mutex()

    /** 列表页每行一项：元信息 + 统计。 */
    data class DeckItem(
        val id: String,
        val name: String,
        val kpCount: Int,
        val liveKpCount: Int,
        val cardCount: Int,
        val dueCount: Int,
        val avgMastery: Float,
        val missingKps: List<String>,
        val updatedAt: Long
    ) {
        val startable: Boolean get() = cardCount > 0
    }

    /** 组内知识点（编辑器回填用，按 kpId 升序）。 */
    suspend fun kpIdsOf(deckId: String): List<String> = deckDao.kpIdsOf(deckId)

    suspend fun deck(deckId: String): DeckEntity? = deckDao.deck(deckId)

    /** 列表页数据：一次算完全部卡组，避免每个卡组单独查库（N+1）。 */
    suspend fun list(now: Long = System.currentTimeMillis()): List<DeckItem> {
        val decks = deckDao.decksOnce()
        if (decks.isEmpty()) return emptyList()
        val members = deckDao.allMembers().groupBy { it.deckId }
        val allKps = learningDao.allKps()
        val mastery = allKps.associate { it.kpId to it.mastery }
        val cards = learningDao.allCards().map { it.toCard(allKps) }
        val srs = learningDao.allSrs().associate {
            it.cardId to SrsState(it.cardId, it.repetitions, it.intervalDays, it.ease, it.lapses, it.dueDate)
        }
        return decks.map { d ->
            val kpIds = members[d.id].orEmpty().map { it.kpId }
            val s = DeckRules.summarize(kpIds, cards, srs, mastery, now)
            DeckItem(
                id = d.id,
                name = d.name,
                kpCount = s.kpCount,
                liveKpCount = s.liveKpCount,
                cardCount = s.cardCount,
                dueCount = s.dueCount,
                avgMastery = s.avgMastery,
                missingKps = s.missingKps,
                updatedAt = d.updatedAt
            )
        }
    }

    /** 新建卡组；返回新 id。上限/重名/空名都会被拒（原因可直接展示）。 */
    suspend fun create(
        rawName: String,
        kpIds: Collection<String>,
        now: Long = System.currentTimeMillis()
    ): Result<String> = runCatching {
        writeLock.withLock {
            val decks = deckDao.decksOnce()
            if (decks.size >= DeckRules.MAX_DECKS) {
                error("最多 ${DeckRules.MAX_DECKS} 个卡组，先删一个不用的")
            }
            val name = when (val check = DeckRules.validateName(rawName, decks.map { it.name })) {
                is DeckRules.NameCheck.Invalid -> error(check.reason)
                is DeckRules.NameCheck.Ok -> check.name
            }
            val clean = cleanKpIds(kpIds)
            if (clean.isEmpty()) error("至少选 1 个知识点")
            val id = "deck-${now}-${UUID.randomUUID().toString().take(6)}"
            deckDao.save(DeckEntity(id, name, createdAt = now, updatedAt = now), clean)
            id
        }
    }

    /** 保存（改名 + 改成员）。名称与成员一起提交，避免出现「只改了一半」。 */
    suspend fun save(
        deckId: String,
        rawName: String,
        kpIds: Collection<String>,
        now: Long = System.currentTimeMillis()
    ): Result<Unit> = runCatching {
        writeLock.withLock {
            val existing = deckDao.deck(deckId) ?: error("卡组不存在（可能已被删除）")
            val others = deckDao.decksOnce().filter { it.id != deckId }.map { it.name }
            val name = when (val check = DeckRules.validateName(rawName, others)) {
                is DeckRules.NameCheck.Invalid -> error(check.reason)
                is DeckRules.NameCheck.Ok -> check.name
            }
            val clean = cleanKpIds(kpIds)
            if (clean.isEmpty()) error("至少选 1 个知识点")
            deckDao.save(
                existing.copy(name = name, updatedAt = now),
                clean
            )
        }
    }

    suspend fun delete(deckId: String) {
        writeLock.withLock { deckDao.deleteWithMembers(deckId) }
    }

    /**
     * 发起一场卡组战斗：把成员知识点写进练习配置，由战斗页消费。
     *
     * [practice] = true 时不计 SRS / 掌握度（自测）；false 时走完整结算。
     * 默认由界面显式传入——提前复习会把 SM-2 间隔推远，这该是用户的选择而非默认行为。
     */
    suspend fun start(
        deckId: String,
        limit: Int = 5,
        practice: Boolean = true,
        now: Long = System.currentTimeMillis()
    ): Result<Unit> = runCatching {
        val item = list(now).firstOrNull { it.id == deckId } ?: error("卡组不存在（可能已被删除）")
        if (!item.startable) error("这个卡组还没有可出的题，先在编辑器里补几个知识点")
        val kpIds = deckDao.kpIdsOf(deckId)
        practiceStore.set(
            PracticeConfigStore.Config(
                strategy = "DECK",
                practice = practice,
                limit = limit.coerceIn(1, 20),
                deckKpIds = kpIds
            )
        )
    }

    // ---------------- 备份 / 重置 ----------------

    /** 备份快照：只带用户策展结果（id/名字/时间/知识点），不带任何统计（统计是派生值）。 */
    @kotlinx.serialization.Serializable
    data class DeckSnapshot(
        val id: String,
        val name: String,
        val createdAt: Long,
        val updatedAt: Long,
        val kpIds: List<String>
    )

    suspend fun snapshot(): List<DeckSnapshot> {
        val members = deckDao.allMembers().groupBy { it.deckId }
        return deckDao.decksOnce().map { d ->
            DeckSnapshot(d.id, d.name, d.createdAt, d.updatedAt, members[d.id].orEmpty().map { it.kpId })
        }
    }

    /**
     * 恢复备份：整体替换本地卡组。
     *
     * 两道清洗：①卡组数超上限截断（备份可能来自旧版本或手改文件）；
     * ②丢掉内容包里已不存在的知识点——否则列表页会显示一个永远开不了战的空组。
     * 返回实际写入的卡组数，供结算提示。
     */
    suspend fun restore(snapshots: List<DeckSnapshot>): Int = writeLock.withLock {
        if (snapshots.isEmpty()) return@withLock 0
        val existingKps = learningDao.allKps().map { it.kpId }.toSet()
        val kept = snapshots
            .sortedByDescending { it.updatedAt }
            .take(DeckRules.MAX_DECKS)
            .map { s ->
                DeckEntity(
                    id = s.id.ifBlank { "deck-${s.updatedAt}-${UUID.randomUUID().toString().take(6)}" },
                    name = s.name.trim().ifEmpty { "未命名卡组" },
                    createdAt = s.createdAt,
                    updatedAt = s.updatedAt
                ) to s.kpIds.filter { it in existingKps }.distinct().take(DeckRules.MAX_KPS)
            }
            .filter { (_, kps) -> kps.isNotEmpty() }
        deckDao.replaceAll(kept.map { it.first }, kept.flatMap { (d, kps) -> kps.map { DeckKpEntity(d.id, it) } })
        kept.size
    }

    /** 重置进度：卡组是用户策展的「学习计划」，跟着进度一起清掉。 */
    suspend fun clearAll() = writeLock.withLock {
        deckDao.clearAllMembers()
        deckDao.clearAllDecks()
    }

    /** 成员清洗：去重、去空白、截断到上限（顺序保留，方便编辑器回填时顺序稳定）。 */
    private fun cleanKpIds(kpIds: Collection<String>): List<String> =
        kpIds.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .take(DeckRules.MAX_KPS).toList()
}
