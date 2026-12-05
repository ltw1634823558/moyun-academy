package com.moyun.academy.core.data

import com.moyun.academy.core.data.room.entity.KnowledgePointEntity
import com.moyun.academy.core.data.room.entity.KpPrereqEntity
import com.moyun.academy.core.domain.QuestionConfig
import com.moyun.academy.core.domain.QuestionEngine

/**
 * 已解锁知识点集合，与 [QuestionEngine.isUnlocked] 同一口径：所有前置的掌握度 ≥ 阈值。
 *
 * 首页待复习数、负荷预测、一键分摊、开局出题都从这里取范围。
 * 「解锁」散落在各处各算一遍，迟早出现首页说有几百张卡要复习、进答题页却一张也取不到。
 * 前置关系一次取回后在内存里分组，不再逐个知识点查库（全库 1246 次查询）。
 */
object UnlockScope {
    private val engine = QuestionEngine()

    /** kpId → 前置 kpId 列表。整张 `kp_prereq` 表读一次即可。 */
    fun prereqsByKp(prereqs: List<KpPrereqEntity>): Map<String, List<String>> =
        prereqs.groupBy({ it.kpId }, { it.prereqId })

    fun unlockedKpIds(
        kps: List<KnowledgePointEntity>,
        prereqs: Map<String, List<String>>,
        threshold: Float = QuestionConfig.Default.unlockMasteryThreshold
    ): Set<String> {
        val mastery = kps.associate { it.kpId to it.mastery }
        return kps.asSequence()
            .filter { kp -> engine.isUnlocked(prereqs[kp.kpId].orEmpty(), mastery, threshold) }
            .map { it.kpId }
            .toSet()
    }
}
