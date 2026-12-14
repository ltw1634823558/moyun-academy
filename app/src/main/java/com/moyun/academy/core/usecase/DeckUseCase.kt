package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.PracticeConfigStore
import com.moyun.academy.core.data.room.dao.DeckDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.DeckCardEntity
import com.moyun.academy.core.data.room.entity.DeckEntity
import com.moyun.academy.core.data.room.entity.DeckKpEntity
import com.moyun.academy.core.data.toCards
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
        /** 题目级成员张数（v10）：界面上与「按知识点展开的卡数」分开显示。 */
        val cardIdCount: Int = 0,
        val updatedAt: Long
    ) {
        val startable: Boolean get() = cardCount > 0
    }

    /** 组内知识点（编辑器回填用，按 kpId 升序）。 */
    suspend fun kpIdsOf(deckId: String): List<String> = deckDao.kpIdsOf(deckId)

    /** 组内题目级成员（v10）。 */
    suspend fun cardIdsOf(deckId: String): List<String> = deckDao.cardIdsOf(deckId)

    suspend fun deck(deckId: String): DeckEntity? = deckDao.deck(deckId)

    /** 列表页数据：一次算完全部卡组，避免每个卡组单独查库（N+1）。 */
    suspend fun list(now: Long = System.currentTimeMillis()): List<DeckItem> {
        val decks = deckDao.decksOnce()
        if (decks.isEmpty()) return emptyList()
        val members = deckDao.allMembers().groupBy { it.deckId }
        val cardMembers = deckDao.allCardMembers().groupBy { it.deckId }
        val allKps = learningDao.allKps()
        val mastery = allKps.associate { it.kpId to it.mastery }
        val cards = learningDao.allCards().toCards(allKps)
        val srs = learningDao.allSrs().associate {
            it.cardId to SrsState(it.cardId, it.repetitions, it.intervalDays, it.ease, it.lapses, it.dueDate)
        }
        return decks.map { d ->
            val kpIds = members[d.id].orEmpty().map { it.kpId }
            val cardIds = cardMembers[d.id].orEmpty().map { it.cardId }
            val s = DeckRules.summarize(kpIds, cards, srs, mastery, now, cardIds)
            DeckItem(
                id = d.id,
                name = d.name,
                kpCount = s.kpCount,
                liveKpCount = s.liveKpCount,
                cardCount = s.cardCount,
                dueCount = s.dueCount,
                avgMastery = s.avgMastery,
                missingKps = s.missingKps,
                cardIdCount = cardIds.size,
                updatedAt = d.updatedAt
            )
        }
    }

    /** 新建卡组；返回新 id。上限/重名/空名都会被拒（原因可直接展示）。 */
    suspend fun create(
        rawName: String,
        kpIds: Collection<String>,
        cardIds: Collection<String> = emptyList(),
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
            val cleanCards = cleanCardIds(cardIds)
            // 成员为空判定要看两类之和：只勾了题目、没勾知识点的卡组是合法的
            if (clean.isEmpty() && cleanCards.isEmpty()) error("至少选 1 个知识点或 1 道题")
            val id = "deck-${now}-${UUID.randomUUID().toString().take(6)}"
            deckDao.save(DeckEntity(id, name, createdAt = now, updatedAt = now), clean, cleanCards)
            id
        }
    }

    /** 保存（改名 + 改成员）。名称与成员一起提交，避免出现「只改了一半」。 */
    suspend fun save(
        deckId: String,
        rawName: String,
        kpIds: Collection<String>,
        cardIds: Collection<String> = emptyList(),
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
            val cleanCards = cleanCardIds(cardIds)
            if (clean.isEmpty() && cleanCards.isEmpty()) error("至少选 1 个知识点或 1 道题")
            deckDao.save(
                existing.copy(name = name, updatedAt = now),
                clean,
                cleanCards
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
        val cardIds = deckDao.cardIdsOf(deckId)
        practiceStore.set(
            PracticeConfigStore.Config(
                strategy = "DECK",
                practice = practice,
                limit = limit.coerceIn(1, 20),
                deckKpIds = kpIds,
                deckCardIds = cardIds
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
        val kpIds: List<String>,
        /** v10：题目级成员。旧备份无此字段 → 空列表，恢复后行为与旧版一致。 */
        val cardIds: List<String> = emptyList()
    )

    suspend fun snapshot(): List<DeckSnapshot> {
        val members = deckDao.allMembers().groupBy { it.deckId }
        val cardMembers = deckDao.allCardMembers().groupBy { it.deckId }
        return deckDao.decksOnce().map { d ->
            DeckSnapshot(
                d.id, d.name, d.createdAt, d.updatedAt,
                members[d.id].orEmpty().map { it.kpId },
                cardMembers[d.id].orEmpty().map { it.cardId }
            )
        }
    }

    /**
     * 恢复备份：整体替换本地卡组。
     *
     * 两道清洗：①卡组数超上限截断（备份可能来自旧版本或手改文件）；
     * ②丢掉内容包里已不存在的知识点——否则列表页会显示一个永远开不了战的空组。
     * 返回实际写入的卡组数，供结算提示。
     */
    // 所有多表操作均先取得卡组写锁，再进入 Room 事务，保持一致的加锁顺序。
    internal suspend fun <T> exclusive(block: suspend () -> T): T = writeLock.withLock { block() }

    internal suspend fun restoreLocked(snapshots: List<DeckSnapshot>): Int {
        if (snapshots.isEmpty()) return 0
        val existingKps = learningDao.allKps().map { it.kpId }.toSet()
        val existingCards = snapshots.flatMap { it.cardIds }.distinct().filter { learningDao.card(it) != null }.toSet()
        val kept = snapshots
            .sortedByDescending { it.updatedAt }
            .take(DeckRules.MAX_DECKS)
            .map { s ->
                val cards = s.cardIds.filter { it in existingCards }.distinct().take(DeckRules.MAX_CARDS)
                DeckEntity(
                    id = s.id.ifBlank { "deck-${s.updatedAt}-${UUID.randomUUID().toString().take(6)}" },
                    name = s.name.trim().ifEmpty { "未命名卡组" },
                    createdAt = s.createdAt,
                    updatedAt = s.updatedAt
                ) to (s.kpIds.filter { it in existingKps }.distinct().take(DeckRules.MAX_KPS) to cards)
            }
            // 两类成员都空的组开不了战，恢复时丢掉
            .filter { (_, members) -> members.first.isNotEmpty() || members.second.isNotEmpty() }
        deckDao.replaceAll(
            kept.map { it.first },
            kept.flatMap { (d, m) -> m.first.map { DeckKpEntity(d.id, it) } },
            kept.flatMap { (d, m) -> m.second.map { DeckCardEntity(d.id, it) } }
        )
        return kept.size
    }

    /** 重置进度：卡组是用户策展的「学习计划」，跟着进度一起清掉。 */
    internal suspend fun clearAllLocked() {
        deckDao.clearAllMembers()
        deckDao.clearAllCardMembers()
        deckDao.clearAllDecks()
    }

    /** 成员清洗：去重、去空白、截断到上限（顺序保留，方便编辑器回填时顺序稳定）。 */
    private fun cleanKpIds(kpIds: Collection<String>): List<String> =
        kpIds.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .take(DeckRules.MAX_KPS).toList()

    /** 题目级成员清洗：只接受非空 cardId，超上限截断。 */
    private fun cleanCardIds(cardIds: Collection<String>): List<String> =
        cardIds.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .take(DeckRules.MAX_CARDS).toList()
}
