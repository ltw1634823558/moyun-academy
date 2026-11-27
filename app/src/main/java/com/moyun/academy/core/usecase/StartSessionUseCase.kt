package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.toCard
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
 *  - SRS_DUE（默认）：到期且已解锁的卡 + 最久未复习补练（日常复习）；
 *  - WEAK_KP：弱项特训（掌握度最低优先，不看到期）；
 *  - BY_TYPE：题型专练；
 *  - NEMESIS：宿敌卡清剿（lapses>0，错得最多的先练）；
 *  - DECK：自选卡组（P22，不过解锁闸门）。
 *
 * 已移除：DOMAIN_QUEST（领域闯关，E4 裁除）、EXAM（升级检定，A8 裁除）。
 */
class StartSessionUseCase(
    private val learningDao: LearningDao,
    private val questionEngine: QuestionEngine,
    private val sessionEngine: SessionEngine
) {
    enum class PickStrategy { SRS_DUE, WEAK_KP, BY_TYPE, NEMESIS, DECK }

    data class Params(
        val now: Long = System.currentTimeMillis(),
        val limit: Int = 5,
        val strategy: PickStrategy = PickStrategy.SRS_DUE,
        /** 专项练习的领域范围；null=全部。 */
        val domainFilter: Domain? = null,
        /** BY_TYPE 策略必填。 */
        val typeFilter: CardType? = null,
        /** 练习模式：true 时不写 SRS / 战绩 / 掌握度。 */
        val practice: Boolean = false,
        /** 自选卡组：组成员知识点；DECK 策略必填（可只给 deckCardIds）。 */
        val deckKpIds: List<String> = emptyList(),
        /** 卡组的题目级成员（v10）：钉死具体卡，与 deckKpIds 取并集。 */
        val deckCardIds: List<String> = emptyList()
    )

    suspend operator fun invoke(params: Params = Params()): Result<StudySession> = runCatching {
        val allKps = learningDao.allKps()
        val prereqMap = allKps.associate { kp -> kp.kpId to learningDao.prereqsOf(kp.kpId) }
        val masteryByKp = allKps.associate { it.kpId to it.mastery }
        val unlocked = allKps
            .filter { kp -> questionEngine.isUnlocked(prereqMap[kp.kpId].orEmpty(), masteryByKp) }
            .map { it.kpId }
            .toSet()

        val srsByCard = learningDao.allSrs().associate { it.cardId to it }
        fun srsOf(cardId: String): SrsState {
            val e = srsByCard[cardId] ?: return SrsState(cardId, dueAt = 0L)
            return SrsState(e.cardId, e.repetitions, e.intervalDays, e.ease, e.lapses, e.dueDate)
        }

        val picked: List<Card> = when (params.strategy) {
            PickStrategy.SRS_DUE -> {
                val scopeCards = learningDao.cardsInKps(unlocked.toList())
                val candidates = scopeCards.map { it.toCard(allKps) }
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                val duePicked = questionEngine.pickDueCards(candidates, srsMap, params.now, params.limit, unlocked)
                // 到期卡不足时补「最久未复习的已解锁卡」，保证每日可学（不越解锁门槛）。
                val topUp = questionEngine.pickTopUpCards(
                    candidates, srsMap, params.limit - duePicked.size, unlocked,
                    excludeCardIds = duePicked.map { it.cardId }.toSet()
                )
                duePicked + topUp
            }

            PickStrategy.WEAK_KP -> {
                val scopeCards = learningDao.cardsInKps(unlocked.toList())
                val candidates = questionEngine.filterByDomain(scopeCards.map { it.toCard(allKps) }, params.domainFilter)
                questionEngine.pickWeakCards(candidates, masteryByKp, params.limit)
            }

            PickStrategy.BY_TYPE -> {
                val type = requireNotNull(params.typeFilter) { "题型专练必须指定题型" }
                val scopeCards = learningDao.cardsInKps(unlocked.toList())
                val candidates = questionEngine.filterByDomain(scopeCards.map { it.toCard(allKps) }, params.domainFilter)
                questionEngine.pickByType(candidates, type, params.limit)
            }

            PickStrategy.NEMESIS -> {
                val scopeCards = learningDao.nemesisCards().filter { it.kpId in unlocked }
                val candidates = questionEngine.filterByDomain(scopeCards.map { it.toCard(allKps) }, params.domainFilter)
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                questionEngine.pickNemesisCards(candidates, srsMap, params.limit)
            }

            // 自选卡组：组是用户亲手点的，属于显式意图，不再按解锁闸门过滤
            // （否则「刚组的卡组开不了战」，而这正是他组它的原因）。
            PickStrategy.DECK -> {
                val deckKps = params.deckKpIds.filter { it.isNotBlank() }.distinct()
                val pinned = params.deckCardIds.filter { it.isNotBlank() }.distinct()
                require(deckKps.isNotEmpty() || pinned.isNotEmpty()) { "卡组里还没有知识点或题目" }
                // 两类成员取并集：按 KP 展开的卡 ∪ 钉死的题。
                // 钉死的题即使其 KP 不在组里也要出现——用户点名的是这道题本身。
                val fromKps = if (deckKps.isEmpty()) emptyList() else learningDao.cardsInKps(deckKps)
                val fromCards = if (pinned.isEmpty()) emptyList() else learningDao.cardsByIds(pinned)
                val candidates = (fromKps + fromCards)
                    .distinctBy { it.cardId }
                    .map { it.toCard(allKps) }
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                DeckRules.pickCards(candidates, srsMap, params.now, params.limit)
            }
        }

        require(picked.isNotEmpty()) {
            when (params.strategy) {
                PickStrategy.NEMESIS -> "错题本里还没有宿敌卡，先把日常复习打起来"
                PickStrategy.BY_TYPE -> "该题型暂无已解锁的题目"
                PickStrategy.WEAK_KP -> "当前范围内暂无可用题目"
                PickStrategy.DECK -> "卡组里的知识点还没有可用题目，换几个再试"
                PickStrategy.SRS_DUE ->
                    if (unlocked.isEmpty()) "当前没有已解锁的知识点"
                    else "已解锁的知识点下暂无可用题目"
            }
        }

        sessionEngine.start(picked, params.practice, params.now)
    }
}
