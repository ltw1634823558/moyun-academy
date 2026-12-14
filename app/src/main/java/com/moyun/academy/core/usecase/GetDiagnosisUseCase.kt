package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.toKp
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.DiagnosisEngine
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import javax.inject.Inject

/**
 * P14：学习诊断数据装配。
 *
 * 逐题答案（battle_answers）本身只有 cardId + 正误，领域/题型必须经 cards → kps 关联。
 * 关联不到的孤儿答案直接丢弃——宁可少算，也不把未知归属记到某个领域头上（数据诚实）。
 * 纯只读，不碰 SRS / 掌握度 / 战斗记录。
 */
class GetDiagnosisUseCase @Inject constructor(
    private val gameDao: GameDao,
    private val learningDao: LearningDao
) {
    suspend operator fun invoke(
        history: List<com.moyun.academy.core.data.room.entity.HistoryRow>? = null,
        points: List<com.moyun.academy.core.data.room.entity.KnowledgePointEntity>? = null
    ): DiagnosisEngine.DiagnosisResult {
        val answers = history ?: gameDao.history()
        val cards = learningDao.diagnosisCards().associateBy { it.cardId }
        val kpEntities = (points ?: learningDao.allKps()).associateBy { it.kpId }

        val facts = answers.mapNotNull { a ->
            val card = cards[a.cardId] ?: return@mapNotNull null
            val kp = kpEntities[card.kpId] ?: return@mapNotNull null
            DiagnosisEngine.AnswerFact(
                cardId = a.cardId,
                correct = a.correct,
                domain = Domain.from(kp.domainPath.take(2)),
                type = CardType.entries.getOrNull(card.type) ?: CardType.SINGLE_CHOICE,
                answeredAt = a.answeredAt
            )
        }

        val kpFacts = kpEntities.values.map { e ->
            val kp = e.toKp()
            DiagnosisEngine.KpFact(kp.kpId, kp.domain, kp.mastery, kp.title)
        }
        return DiagnosisEngine.evaluate(facts, kpFacts)
    }
}
