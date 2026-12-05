package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.UnlockScope
import com.moyun.academy.core.data.toCards
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.DeckRules
import com.moyun.academy.core.domain.QuestionEngine
import com.moyun.academy.core.domain.SessionEngine
import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.SrsState
import com.moyun.academy.core.model.StudySession

/**
 * StartSession（重构：原 StartBattleUseCase）：
 * 从真实数据组一场答题会话。
 *
 * 选卡策略保留学习闭环需要的四种：
 *  - SRS_DUE（默认）：到期复习卡 + 按节奏放行的新卡 + 补练（日常复习）；可用 domainFilter 限定领域；
 *  - WEAK_KP：弱项特训（掌握度最低优先，不看到期）；
 *  - BY_TYPE：题型专练；
 *  - NEMESIS：宿敌卡清剿（lapses>0，错得最多的先练）；
 *  - DECK：自选卡组（P22，不过解锁闸门）。
 *
 * 练习类策略内部按「最久没练的先出」轮换：练习局不改排期与掌握度（只对答对加分），
 * 固定按 cardId 取前 N 道会让每次练习都是同一批题。
 *
 * 已移除：DOMAIN_QUEST（领域闯关，E4 裁除）、EXAM（升级检定，A8 裁除）。
 */
class StartSessionUseCase(
    private val learningDao: LearningDao,
    private val gameDao: GameDao,
    private val questionEngine: QuestionEngine,
    private val sessionEngine: SessionEngine
) {
    enum class PickStrategy { SRS_DUE, WEAK_KP, BY_TYPE, NEMESIS, DECK }

    data class Params(
        val now: Long = System.currentTimeMillis(),
        val limit: Int = 5,
        val strategy: PickStrategy = PickStrategy.SRS_DUE,
        /** 出题的领域范围；null=全部。SRS_DUE / WEAK_KP / BY_TYPE / NEMESIS 都生效。 */
        val domainFilter: Domain? = null,
        /** BY_TYPE 策略必填。 */
        val typeFilter: CardType? = null,
        /** 练习模式：true 时不写 SRS 排期、不回炉（作答与掌握度照常记录）。 */
        val practice: Boolean = false,
        /** 自选卡组：组成员知识点；DECK 策略必填（可只给 deckCardIds）。 */
        val deckKpIds: List<String> = emptyList(),
        /** 卡组的题目级成员（v10）：钉死具体卡，与 deckKpIds 取并集。 */
        val deckCardIds: List<String> = emptyList()
    )

    /**
     * SQLite 在 Android 11 及以下的 `IN (...)` 最多 999 个绑定参数。
     * 已解锁知识点接近全量（1246 个）时会超限并抛 too many SQL variables，按批取再合并。
     */
    private val inClauseBatch = 500

    suspend operator fun invoke(params: Params = Params()): Result<StudySession> = runCatching {
        // 解锁范围：前置关系一次取回，在内存里判定（旧实现对每个知识点各查一次库）
        val allKps = learningDao.allKps()
        val prereqMap = UnlockScope.prereqsByKp(learningDao.allPrereqs())
        val masteryByKp = allKps.associate { it.kpId to it.mastery }
        val unlocked = UnlockScope.unlockedKpIds(allKps, prereqMap)
        val kpById = allKps.associateBy { it.kpId }

        val srsByCard = learningDao.allSrs().associate { it.cardId to it }
        fun srsOf(cardId: String): SrsState {
            val e = srsByCard[cardId] ?: return SrsState(cardId, dueAt = 0L)
            return SrsState(e.cardId, e.repetitions, e.intervalDays, e.ease, e.lapses, e.dueDate)
        }

        // 每张卡最近一次作答时刻（练习局也写 battle_answers），练习轮换的排序依据
        val lastAnswered = gameDao.lastAnsweredByCard().associate { it.cardId to it.lastAt }

        suspend fun cardsInKps(kpIds: Collection<String>): List<Card> =
            kpIds.toList().chunked(inClauseBatch)
                .flatMap { learningDao.cardsInKps(it) }
                .toCards(kpById)

        val picked: List<Card> = when (params.strategy) {
            PickStrategy.SRS_DUE -> {
                // 领域限定必须在这里生效：主页「点领域卡片直接开练」走的就是这条分支
                val candidates = questionEngine.filterByDomain(cardsInKps(unlocked), params.domainFilter)
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                // ① 先清到期的复习卡（学过的）
                val dueReviews = questionEngine.pickDueCards(
                    candidates, srsMap, params.now, params.limit, unlocked, includeNew = false
                )
                val reviewIds = dueReviews.map { it.cardId }.toSet()
                // ② 再按节奏放新卡：每局有上限，复习任务多时新卡自动让位
                val newCards = questionEngine.pickNewCards(
                    candidates, srsMap, params.now,
                    minOf(questionEngine.newCardsPerSession, params.limit - dueReviews.size),
                    unlocked, excludeCardIds = reviewIds
                )
                // ③ 还没凑满：用最久没复习的已学卡补，保证每天都能开一局
                val takenIds = reviewIds + newCards.map { it.cardId }
                val topUp = questionEngine.pickTopUpCards(
                    candidates.filter { questionEngine.isSeen(srsMap[it.cardId]) },
                    srsMap, params.limit - takenIds.size, unlocked, excludeCardIds = takenIds
                )
                dueReviews + newCards + topUp
            }

            PickStrategy.WEAK_KP -> {
                val candidates = questionEngine.filterByDomain(cardsInKps(unlocked), params.domainFilter)
                questionEngine.pickWeakCards(candidates, masteryByKp, params.limit, lastAnswered)
            }

            PickStrategy.BY_TYPE -> {
                val type = requireNotNull(params.typeFilter) { "题型专练必须指定题型" }
                val candidates = questionEngine.filterByDomain(cardsInKps(unlocked), params.domainFilter)
                questionEngine.pickByType(candidates, type, params.limit, masteryByKp, lastAnswered)
            }

            PickStrategy.NEMESIS -> {
                val candidates = questionEngine.filterByDomain(
                    learningDao.nemesisCards().filter { it.kpId in unlocked }.toCards(kpById),
                    params.domainFilter
                )
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                questionEngine.pickNemesisCards(candidates, srsMap, params.limit, lastAnswered)
            }

            // 自选卡组：组是用户亲手点的，属于显式意图，不再按解锁闸门过滤
            // （否则「刚组的卡组开不了战」，而这正是他组它的原因）。
            PickStrategy.DECK -> {
                val deckKps = params.deckKpIds.filter { it.isNotBlank() }.distinct()
                val pinned = params.deckCardIds.filter { it.isNotBlank() }.distinct()
                require(deckKps.isNotEmpty() || pinned.isNotEmpty()) { "卡组里还没有知识点或题目" }
                // 两类成员取并集：按 KP 展开的卡 ∪ 钉死的题。
                // 钉死的题即使其 KP 不在组里也要出现——用户点名的是这道题本身。
                val rows = if (deckKps.isEmpty()) emptyList() else learningDao.cardsInKps(deckKps)
                val pinnedRows = if (pinned.isEmpty()) emptyList() else learningDao.cardsByIds(pinned)
                val candidates = (rows + pinnedRows)
                    .distinctBy { it.cardId }
                    .toCards(kpById)
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                DeckRules.pickCards(candidates, srsMap, params.now, params.limit, lastAnswered)
            }
        }

        if (picked.isEmpty()) {
            error(emptyMessage(params, unlocked.isNotEmpty()))
        }

        // 选项顺序按「这一局」乱序：题库里四选一的答案 82% 落在 A/B，固定顺序等于送分。
        // 种子随会话一起持久化在快照里，退出重进 / 进程重建后顺序不变。
        sessionEngine.start(picked, params.practice, params.now, optionSeed = params.now)
    }

    /** 开不出局时给用户看的原因。 */
    private fun emptyMessage(params: Params, hasUnlockedKp: Boolean): String = when (params.strategy) {
        PickStrategy.NEMESIS -> "错题本里还没有宿敌卡，先把日常复习打起来"
        PickStrategy.BY_TYPE -> {
            val scope = params.domainFilter?.let { "「${it.label}」" }.orEmpty()
            val typeLabel = params.typeFilter?.let { com.moyun.academy.core.domain.AnswerEvaluator.typeLabel(it) } ?: "该"
            "${scope}暂无已解锁的「$typeLabel」题，换一个题型或领域再试"
        }
        PickStrategy.WEAK_KP ->
            params.domainFilter?.let { "「${it.label}」下暂无已解锁的题目" } ?: "当前范围内暂无可用题目"
        PickStrategy.DECK -> "卡组里的知识点还没有可用题目，换几个再试"
        PickStrategy.SRS_DUE -> when {
            !hasUnlockedKp -> "当前没有已解锁的知识点"
            params.domainFilter != null ->
                "「${params.domainFilter.label}」下还没有已解锁的题目，可先在目录里打开该领域的知识点讲解并测验"
            else -> "已解锁的知识点下暂无可用题目"
        }
    }
}
