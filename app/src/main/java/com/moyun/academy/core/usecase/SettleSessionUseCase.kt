package com.moyun.academy.core.usecase

import androidx.room.withTransaction
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.entity.BattleAnswerEntity
import com.moyun.academy.core.data.room.entity.SrsStateEntity
import com.moyun.academy.core.domain.AbilityLevelRules
import com.moyun.academy.core.domain.MasteryRules
import com.moyun.academy.core.domain.RemediationCandidate
import com.moyun.academy.core.domain.RemediationEngine
import com.moyun.academy.core.domain.RemediationResult
import com.moyun.academy.core.domain.RemediationWrong
import com.moyun.academy.core.domain.SrsScheduler
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.SrsState
import com.moyun.academy.core.model.StudySession
import com.moyun.academy.core.data.room.entity.SettledSessionEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 结算落库返回值。
 * @param sessionId  本场记录标识（写入 battle_answers.sessionId，用于统计聚合）
 * @param remediated 回炉补漏结果（空结果表示本场无需回炉）
 */
@kotlinx.serialization.Serializable
data class SettleOutcome(
    val sessionId: String,
    val remediated: RemediationResult = RemediationResult()
)

/**
 * SettleSession（重构：原 SettleBattleUseCase）。
 *
 * 只做学习闭环真正需要的四件事：
 *  ① 逐题明细落库（battle_answers + sessionId）；
 *  ② SRS 更新（按 grade 重排；答对拉长间隔，答错回到短间隔）；
 *  ③ 答对提升对应 KP 的 mastery（学习真进度，设计方案 8.1 底线）；
 *  ④ 回炉补漏：答错且前置 KP 掌握度低时，把前置卡 dueAt 提前。
 *
 * 已删除（随游戏层一起移除）：
 *  ⑤ 书院入账（player_state 经验/金币/体力）
 *  ⑥ 名士经验（scholar_progress）
 *  ⑦ 金叶子/道具（currency / player_items）
 *  ⑧ 好感（scholar_progress.affinity）
 *  战斗记录 summary（battle_logs）——统计改从 battle_answers 按 sessionId 聚合。
 *
 * 回炉只改 dueAt，绝不碰 repetitions/intervalDays/ease/lapses：
 * 排期可以提前，学习历史不伪造。
 *
 * 练习模式（practice=true）：**记录作答与掌握度**（做题就算学习），但不改 SRS 排期、
 * 不回炉——自测不干扰「明天该复习什么」的排期，只让进度与点亮动起来。
 */
class SettleSessionUseCase(
    private val gameDao: GameDao,
    private val learningDao: LearningDao,
    private val srsScheduler: SrsScheduler,
    /** 结算的四个写入必须是一个事务（全写或全不写）。 */
    private val database: MoyunDatabase
) {
    data class Params(
        val state: StudySession,
        val now: Long = System.currentTimeMillis()
    )

    suspend operator fun invoke(params: Params): SettleOutcome = database.withTransaction {
        val s = params.state
        require(s.isFinished) { "会话尚未提交" }
        val draft = gameDao.draft()
        check((draft?.generation ?: 0L) == s.generation) { "学习数据已变更，请重新开始" }
        gameDao.settlement(s.sessionId)?.let {
            return@withTransaction Json.decodeFromString<SettleOutcome>(it)
        }
        val result = if (s.practice) {
            settlePracticeLocked(s, s.sessionId, params.now)
            SettleOutcome(s.sessionId)
        } else {
            SettleOutcome(s.sessionId, settleLocked(s, s.sessionId, params.now))
        }
        gameDao.recordSettlement(SettledSessionEntity(s.sessionId, Json.encodeToString(result)))
        gameDao.putDraft(com.moyun.academy.core.data.room.entity.SessionDraftEntity(generation = s.generation))
        result
    }

    /** 结算的四个写入步骤：只在 [invoke] 的事务里调用，保证原子性。 */
    private suspend fun settleLocked(
        s: StudySession,
        sessionId: String,
        now: Long
    ): RemediationResult {
        // ① 逐题明细落库（同一 sessionId 聚合成本场记录）
        val answers = buildAnswers(s, sessionId, now)
        if (answers.isNotEmpty()) gameDao.saveAnswers(answers)

        // ② SRS 更新（每题按 grade 重排）
        s.logs.forEach { entry ->
            val current = learningDao.srs(entry.cardId)
                ?: SrsStateEntity(entry.cardId, 2.5f, 0, 0, 0L, 0)
            val domainState = SrsState(
                cardId = current.cardId,
                repetitions = current.repetitions,
                intervalDays = current.intervalDays,
                easeFactor = current.ease,
                lapses = current.lapses,
                dueAt = current.dueDate
            )
            val updated = srsScheduler.schedule(domainState, entry.grade, now)
            learningDao.upsertSrs(
                current.copy(
                    repetitions = updated.repetitions,
                    intervalDays = updated.intervalDays,
                    ease = updated.easeFactor,
                    lapses = updated.lapses,
                    dueDate = updated.dueAt
                )
            )
        }

        // ③ KP mastery 更新（与练习局共用同一套口径）
        applyMastery(s)

        // ④ 回炉补漏
        return remediate(s, now)
    }

    /** 练习局：只写作答明细 + 掌握度，不碰 SRS 排期，也不回炉。 */
    private suspend fun settlePracticeLocked(s: StudySession, sessionId: String, now: Long) {
        val answers = buildAnswers(s, sessionId, now)
        if (answers.isNotEmpty()) gameDao.saveAnswers(answers)
        applyMastery(s)
    }

    /** 同一场次逐题明细；复习与练习共用，避免两套字段映射漂移。 */
    private fun buildAnswers(s: StudySession, sessionId: String, now: Long): List<BattleAnswerEntity> =
        s.logs.mapIndexed { i, entry ->
            BattleAnswerEntity(
                id = 0,
                battleId = sessionId,
                cardId = entry.cardId,
                correct = entry.correct,
                costMs = entry.costMs,
                grade = entry.grade,
                answeredAt = entry.answeredAt.takeIf { it > 0 } ?: (now + i)
            )
        }

    /**
     * 答对提升对应 KP 掌握度：按题型权重 + 高等级加成；答错不降级（设计方案第 5 节），上限 1.0。
     * 复习与练习共用——「做题即学习」，只是练习不改排期。
     */
    private suspend fun applyMastery(s: StudySession) {
        val correctCardIds = s.logs.filter { it.correct }.map { it.cardId }.distinct()
        correctCardIds.forEach { cardId ->
            val card = learningDao.card(cardId) ?: return@forEach
            val kp = learningDao.kp(card.kpId) ?: return@forEach
            val cardType = CardType.entries.getOrNull(card.type) ?: CardType.SINGLE_CHOICE
            val gain = MasteryRules.gainByDifficulty(cardType, card.difficulty, kp.currentLevel)
            val after = (kp.mastery + gain).coerceAtMost(1f)
            // currentLevel 曾永远停在 1（升阶检定随重构删除后无人写它）；按掌握度推导后写回，
            // 否则图鉴/目录恒显示 L1，MasteryRules 的「高等级加成」也恒为真。
            val newLevel = maxOf(kp.currentLevel, AbilityLevelRules.levelOf(after, kp.targetLevel))
            learningDao.updateKpProgress(kp.kpId, after, newLevel)
        }
    }

    /**
     * 回炉选卡与排期提前。任何一步数据缺失都安全跳过（回炉是补漏，不该阻断结算）。
     */
    private suspend fun remediate(s: StudySession, now: Long): RemediationResult {
        val wrongEntries = s.logs.filter { !it.correct }
        if (wrongEntries.isEmpty()) return RemediationResult()

        val wrongCards = wrongEntries.mapNotNull { e ->
            learningDao.card(e.cardId)?.let { RemediationWrong(e.cardId, it.kpId) }
        }
        if (wrongCards.isEmpty()) return RemediationResult()

        // 薄弱前置 KP：答错卡的 KP 的前置，且掌握度 < 阈值
        val prereqsOf = HashMap<String, List<String>>()
        val masteryOf = HashMap<String, Float>()
        val kpTitles = HashMap<String, String>()
        wrongCards.forEach { w ->
            if (w.kpId !in prereqsOf) prereqsOf[w.kpId] = learningDao.prereqsOf(w.kpId)
        }
        prereqsOf.values.flatten().distinct().forEach { pre ->
            val kp = learningDao.kp(pre) ?: return@forEach
            masteryOf[pre] = kp.mastery
            kpTitles[pre] = kp.title
        }

        // 候选卡：各前置 KP 的卡 + 当前 dueAt
        val candidates = masteryOf.keys.flatMap { pre ->
            learningDao.cardsByKp(pre).mapNotNull { c ->
                learningDao.srs(c.cardId)?.let {
                    RemediationCandidate(cardId = c.cardId, kpId = pre, dueAt = it.dueDate)
                }
            }
        }
        if (candidates.isEmpty()) return RemediationResult()

        val plan = RemediationEngine.evaluate(
            wrongCards = wrongCards,
            prereqsOf = prereqsOf,
            masteryOf = masteryOf,
            kpTitles = kpTitles,
            candidates = candidates,
            answeredCardIds = s.logs.map { it.cardId }.toSet(),  // 本场作答过的卡刚被重排，不回炉
            now = now
        )

        // 只把选中卡的 dueAt 提前到现在；repetitions/intervalDays/ease/lapses 原样保留
        plan.groups.flatMap { it.cardIds }.forEach { cardId ->
            val cur = learningDao.srs(cardId) ?: return@forEach
            learningDao.upsertSrs(cur.copy(dueDate = minOf(cur.dueDate, now)))
        }
        return plan
    }
}
