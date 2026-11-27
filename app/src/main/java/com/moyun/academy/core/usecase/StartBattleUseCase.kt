package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.toCard
import com.moyun.academy.core.data.toScholar
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.domain.BattleEngine
import com.moyun.academy.core.domain.DeckRules
import com.moyun.academy.core.domain.DomainQuest
import com.moyun.academy.core.domain.ExamPlanner
import com.moyun.academy.core.domain.PromotionRules
import com.moyun.academy.core.domain.QuestionEngine
import com.moyun.academy.core.model.*
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * StartBattle（P1-8，P6 扩展）：从真实数据组一场战斗——
 *  - SRS_DUE（默认）：出题引擎取到期且解锁的卡 + 最久未复习补练（日常复习）；
 *  - WEAK_KP / BY_TYPE：专项练习选卡（弱项优先 / 题型专练），**不受到期限制**；
 *  - NEMESIS：宿敌卡清剿（lapses>0，错得最多的先练）。
 *
 * practice=true 时产出的战斗**不落库**（不计 SRS/战斗记录/掌握度/成就），
 * 由 BattleState.practice 标记随状态走（退出重进恢复后语义不丢）。
 */
class StartBattleUseCase(
    private val learningDao: LearningDao,
    private val scholarDao: ScholarDao,
    private val questionEngine: QuestionEngine,
    private val battleEngine: BattleEngine
) {
    /** 选卡策略：SRS_DUE=日常复习，WEAK_KP/BY_TYPE/NEMESIS=专项练习（P6），DOMAIN_QUEST=领域闯关（P8），DECK=自选卡组（P22），EXAM=升级检定（P25）。 */
    enum class PickStrategy { SRS_DUE, WEAK_KP, BY_TYPE, NEMESIS, DOMAIN_QUEST, DECK, EXAM }

    data class Params(
        val now: Long = System.currentTimeMillis(),
        val limit: Int = 5,
        val teamSlots: List<TeamSlot>? = null,   // 玩家当前编队（来自 TeamStore）；为空则按拥有顺序兜底
        val strategy: PickStrategy = PickStrategy.SRS_DUE,
        val domainFilter: Domain? = null,        // 专项练习的领域范围；null=全部
        val typeFilter: CardType? = null,        // BY_TYPE 策略必填
        /**
         * 练习模式：true 时产出的战斗**不落库**（不计 SRS/战斗记录/掌握度/成就）。
         * 弱项特训/题型专练传 true（自测）；宿敌卡重练传 false（定向复习要计分，答对才能修复排期）。
         */
        val practice: Boolean = false,
        /** 领域闯关（P8）：只取该章节的卡（kp_id 第 2 段）；DOMAIN_QUEST 策略必填。 */
        val chapterFilter: Int? = null,
        /** 领域闯关守关 BOSS 参数；非空时战斗按倍率放大敌值。 */
        val boss: com.moyun.academy.core.domain.DomainQuest.BossSpec? = null,
        /** 领域闯关关卡 id，写入 BattleState 供结算写星级。 */
        val questLevelId: String = "",
        /** 自选卡组（P22）：组成员知识点；DECK 策略必填。 */
        val deckKpIds: List<String> = emptyList(),
        /**
         * 升级检定（P25）：被检定的知识点范围。EXAM 策略必填——
         * 知识点升级传 1 个 KP，名士升星传其绑定的全部 KP（题量 2~3 道）。
         */
        val examKpIds: List<String> = emptyList(),
        /** 检定选题轮换量（通常传当前等级），保证每次检定换一批题而不是背同一组。 */
        val examRotation: Int = 0,
        /** P26：本次检定针对的能力等级（L1~L5）——只抽该级题，不足时补位。 */
        val examLevel: Int = 1,
        /** 检定规格；非空即检定战斗（不写 SRS/战绩，结算时按真实对错推进等级或星级）。 */
        val exam: ExamSpec? = null
    )

    suspend operator fun invoke(params: Params = Params()): Result<BattleState> = runCatching {
        val allKps = learningDao.allKps()
        val prereqMap = allKps.associate { kp ->
            kp.kpId to learningDao.prereqsOf(kp.kpId)
        }
        val masteryByKp = allKps.associate { it.kpId to it.mastery }
        val unlocked = allKps.filter { kp ->
            questionEngine.isUnlocked(prereqMap[kp.kpId].orEmpty(), masteryByKp)
        }.map { it.kpId }.toSet()

        val srsByCard = learningDao.allSrs().associate { it.cardId to it }
        fun srsOf(cardId: String): SrsState {
            val e = srsByCard[cardId]
            return if (e == null) SrsState(cardId, dueAt = 0L)
            else SrsState(e.cardId, e.repetitions, e.intervalDays, e.ease, e.lapses, e.dueDate)
        }

        // 修复（P2）：先按已解锁限定范围取卡，再排序选取（未解锁卡不挤占名额）。
        val picked: List<Card> = when (params.strategy) {
            PickStrategy.SRS_DUE -> {
                val scopeCards = learningDao.cardsInKps(unlocked.toList())
                val candidates = scopeCards.map { it.toCard(allKps) }
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                // 到期优先
                val duePicked = questionEngine.pickDueCards(candidates, srsMap, params.now, params.limit, unlocked)
                // 不足则用「最久未复习的已解锁卡」补练（不越解锁门槛，保证自用每日可玩）
                val topUp = questionEngine.pickTopUpCards(
                    candidates, srsMap, params.limit - duePicked.size, unlocked,
                    excludeCardIds = duePicked.map { it.cardId }.toSet()
                )
                duePicked + topUp
            }
            // 专项练习：同样只练已解锁范围（循序渐进的底线不变），但不看到期时间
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
            // 宿敌卡清剿：lapses>0 的卡必然答错过（必已解锁），DAO 直接按 lapses 排好序
            PickStrategy.NEMESIS -> {
                val scopeCards = learningDao.nemesisCards().filter { it.kpId in unlocked }
                val candidates = questionEngine.filterByDomain(scopeCards.map { it.toCard(allKps) }, params.domainFilter)
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                questionEngine.pickNemesisCards(candidates, srsMap, params.limit)
            }
            // 领域闯关（P8）：限定领域 + 章节，取该章节已解锁的卡。
            // 闯关是真实复习（practice=false）：照常排 SRS、记战斗、算掌握度。
            // 小章节（2~4 KP）题量不足时按实际卡数出战，不强行凑 5 题。
            PickStrategy.DOMAIN_QUEST -> {
                val chapter = requireNotNull(params.chapterFilter) { "领域闯关必须指定章节" }
                val domain = requireNotNull(params.domainFilter) { "领域闯关必须指定领域" }
                val scopeCards = learningDao.cardsInKps(unlocked.toList())
                val candidates = questionEngine.filterByDomain(scopeCards.map { it.toCard(allKps) }, domain)
                    .filter { DomainQuest.chapterOf(it.kpId) == chapter }
                // 章节内按掌握度升序取弱项优先（循序渐进），题量取 min(limit, 实际卡数)
                questionEngine.pickWeakCards(candidates, masteryByKp, params.limit)
            }
            // 自选卡组（P22）：只取组内知识点下的卡。**不过解锁闸门**——
            // 组是用户亲手点的，属于显式意图；再按解锁过滤会让「刚组的卡组开不了战」，
            // 而这正是他组它的原因（想提前啃）。到期优先、弱项补位由 DeckRules 决定。
            PickStrategy.DECK -> {
                val deckKps = params.deckKpIds.filter { it.isNotBlank() }.distinct()
                require(deckKps.isNotEmpty()) { "卡组里还没有知识点" }
                val candidates = learningDao.cardsInKps(deckKps).map { it.toCard(allKps) }
                val srsMap = candidates.associate { it.cardId to srsOf(it.cardId) }
                DeckRules.pickCards(candidates, srsMap, params.now, params.limit)
            }
            // 升级检定（P25）：从被检定的知识点里抽 2~3 道题，**不过解锁闸门**——
            // 检定考的是「你已经学过的内容」，不是「你还没解锁的内容」；而且条件已由
            // PromotionRules 卡在掌握度 ≥0.8 + 连续答对 3 次，能进来就说明学过了。
            PickStrategy.EXAM -> {
                val examKps = params.examKpIds.filter { it.isNotBlank() }.distinct()
                require(examKps.isNotEmpty()) { "检定范围为空" }
                val pool = learningDao.cardsInKps(examKps)
                // P26：优先抽「正好是该级」的题；该级题不足时由 planner 用最接近的题补位并计数。
                val selection = ExamPlanner.plan(
                    candidates = pool.map {
                        ExamPlanner.Candidate(
                            it.cardId, it.kpId,
                            CardType.entries.getOrNull(it.type) ?: CardType.SINGLE_CHOICE,
                            it.difficulty
                        )
                    },
                    limit = params.limit.coerceAtMost(PromotionRules.MAX_EXAM_QUESTIONS),
                    rotation = params.examRotation,
                    level = params.examLevel
                )
                require(selection.total >= PromotionRules.MIN_EXAM_QUESTIONS) {
                    "该知识点凑不出 ${PromotionRules.MIN_EXAM_QUESTIONS} 道检定题"
                }
                val byId = pool.associateBy { it.cardId }
                selection.cardIds.mapNotNull { byId[it]?.toCard(allKps) }
            }
        }
        require(picked.isNotEmpty()) {
            when (params.strategy) {
                PickStrategy.NEMESIS -> "错题本里还没有宿敌卡，先把日常复习打起来"
                PickStrategy.BY_TYPE -> "该题型暂无已解锁的题目"
                PickStrategy.WEAK_KP -> "当前范围内暂无可用题目"
                PickStrategy.DOMAIN_QUEST -> "该章节还没有已解锁的题目，先完成前面的章节再来挑战"
                PickStrategy.DECK -> "卡组里的知识点还没有可用题目，换几个再试"
                PickStrategy.EXAM -> "检定范围内暂时凑不出足够的题目"
                PickStrategy.SRS_DUE ->
                    if (unlocked.isEmpty()) "当前没有已解锁的知识点"
                    else "已解锁的知识点下暂无可用题目"
            }
        }

        // 名士与编队：优先用玩家保存的编队（TeamStore），否则按已拥有名士前3后3兜底。
        val scholars = scholarDao.allScholarsOnce()
        val progressList = scholarDao.ownedProgressOnce()
        val ownedIds = progressList.map { it.scholarId }.toSet()
        val progressById = progressList.associateBy { it.scholarId }
        // P23：把养成档位带进战斗（此前 level/rank/breakthrough 从未参与属性计算）。
        // P25：星级（掌握度进化）一并带入，否则「唯一真正提升战力的路径」在战斗里仍是空的。
        val map = scholars.associate { e ->
            val p = progressById[e.scholarId]
            e.scholarId to e.toScholar().copy(
                level = p?.level ?: 1,
                rank = p?.rank ?: 0,
                breakthrough = p?.breakthrough ?: 0,
                skillLevel = p?.skillLevel ?: 1,
                starLevel = p?.starLevel ?: 1
            )
        }
        val slots = params.teamSlots?.filter { it.scholarId in ownedIds }?.take(6)
            ?.ifEmpty { null }
            ?: ownedIds.take(6).mapIndexed { i, id ->
                TeamSlot(id, if (i < 3) Position.FRONT else Position.BACK)
            }
        require(slots.isNotEmpty()) { "没有已拥有的名士可上阵" }
        battleEngine.createInitialState(picked, slots, map, boss = params.boss)
            .copy(
                // 检定天然是「自测」：不写 SRS、不计战绩、不发经验金币/金叶子。
                practice = params.practice || params.exam != null,
                questLevelId = params.questLevelId,
                exam = params.exam
            )
    }
}
