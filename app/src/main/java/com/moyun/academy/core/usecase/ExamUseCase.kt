package com.moyun.academy.core.usecase

import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.domain.AbilityLevelRules
import com.moyun.academy.core.domain.ExamPlanner
import com.moyun.academy.core.domain.GrowthEngine
import com.moyun.academy.core.domain.PromotionRules
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.ExamSpec

/**
 * 升级检定（P25）。
 *
 * 设计方案第 5 节：升级要「连续 N 次答对该级题 + 掌握度达阈值 + 通过一次升级检定（抽 2–3 题全对）」；
 * 9.1 又把「掌握度进化」定为**唯一真正提升战力的路径**，同样要求检定通过。
 *
 * P1~P24 的实际情况：
 *  - `LevelUpKpUseCase` 由 Hilt 提供却**没有任何调用点**，`currentLevel` 恒为 1；
 *  - 名士详情的「掌握度进化」按钮把 `examAllCorrect = true` 硬编码进用例，
 *    点一下就升星——所谓检定从未发生。
 *
 * 本用例把「准备检定战斗」与「结算检定结果」两件事收在一处：
 *  - [prepareStarExam] / [prepareKpExam] 负责条件校验、挑题、生成战斗规格；
 *  - [finish] 只按**真实作答**判定，通过才推进等级/星级，失败不降级。
 */
class ExamUseCase(
    private val learningDao: LearningDao,
    private val scholarDao: ScholarDao,
    private val growthEngine: GrowthEngine,
    private val grow: GrowScholarUseCase,
    private val levelUpKp: LevelUpKpUseCase
) {

    /** 检定战斗配置：规格 + 出题范围（交给 StartBattle 的 EXAM 策略）。 */
    data class Plan(
        val spec: ExamSpec,
        val kpIds: List<String>,
        val rotation: Int,
        /** P26：本次检定针对的能力等级，StartBattle 据此只抽该级题。 */
        val level: Int = spec.level,
        val limit: Int = PromotionRules.MAX_EXAM_QUESTIONS
    )

    /** 检定结算结果：给结算页展示「通过/未通过 + 前后等级」。 */
    data class Outcome(
        val kind: ExamSpec.Kind,
        val title: String,
        val passed: Boolean,
        val levelBefore: Int,
        val levelAfter: Int,
        val detail: String
    )

    // ---------------- 准备 ----------------

    /**
     * 名士星级检定：绑定 KP 平均掌握度 ≥ 阈值、未满 5 星、题量足够。
     * 失败时返回人话原因（UI 直接显示），不弹笼统的「无法检定」。
     */
    suspend fun prepareStarExam(scholarId: String): Result<Plan> = runCatching {
        val p = scholarDao.progress(scholarId) ?: error("名士进度不存在")
        val maxStar = growthEngine.config.maxStarBonus
        require(p.starLevel < maxStar) { "已达 $maxStar 星，无需再检定" }
        val kpIds = scholarDao.scholarKpIds(scholarId)
        require(kpIds.isNotEmpty()) { "该名士尚未绑定知识点" }
        val kps = kpIds.mapNotNull { learningDao.kp(it) }
        require(kps.isNotEmpty()) { "该名士绑定的知识点尚未导入题库" }
        val avg = kps.map { it.mastery }.average().toFloat()
        val threshold = growthEngine.config.evolveMasteryThreshold
        require(avg >= threshold) {
            "擅长知识点平均掌握度 ${(avg * 100).toInt()}%，需 ≥ ${(threshold * 100).toInt()}%"
        }
        val cards = learningDao.cardsInKps(kpIds)
        require(cards.size >= PromotionRules.MIN_EXAM_QUESTIONS) {
            "题库里凑不出 ${PromotionRules.MIN_EXAM_QUESTIONS} 道检定题"
        }
        // P26：名士检定考的是「他所擅长的这些知识点到了哪一级」——取平均等级（四舍五入）。
        // 用一个整数代表一组 KP 是刻意的：名士检定不该因为某个 KP 等级低而整体降级考太浅。
        val level = levelOf(kps.map { it.currentLevel })
        val selection = select(kpIds, level, p.starLevel)
        val name = scholarDao.scholar(scholarId)?.name ?: scholarId
        Plan(
            spec = ExamSpec(
                kind = ExamSpec.Kind.SCHOLAR_STAR,
                scholarId = scholarId,
                title = "名士检定 · $name",
                levelBefore = p.starLevel,
                level = level,
                exactCount = selection.exactCount,
                fillerCount = selection.fillerCount
            ),
            kpIds = kpIds,
            rotation = p.starLevel,
            level = level
        )
    }

    /** 知识点升级检定：读真实连对与掌握度，条件不满足时给出具体差多少。 */
    suspend fun prepareKpExam(kpId: String): Result<Plan> = runCatching {
        val kp = learningDao.kp(kpId) ?: error("知识点不存在")
        val readiness = readinessOf(kp.kpId, kp.currentLevel, kp.targetLevel, kp.mastery)
        require(readiness.canExam) { readiness.hint() }
        val selection = select(listOf(kpId), kp.currentLevel, kp.currentLevel)
        Plan(
            spec = ExamSpec(
                kind = ExamSpec.Kind.KP_LEVEL,
                kpId = kpId,
                title = "升级检定 · ${kp.title}",
                levelBefore = kp.currentLevel,
                level = kp.currentLevel,
                exactCount = selection.exactCount,
                fillerCount = selection.fillerCount
            ),
            kpIds = listOf(kpId),
            rotation = kp.currentLevel,
            level = kp.currentLevel
        )
    }

    /**
     * P26：把「一组 KP 的当前等级」折成一个检定等级。
     * 四舍五入而不是取最大：取最大会让名士检定变成「只考最强那个知识点」，与「擅长领域的整体水平」不符。
     */
    private fun levelOf(levels: List<Int>): Int {
        if (levels.isEmpty()) return 1
        val avg = levels.average()
        return Math.round(avg).toInt().coerceIn(1, 5)
    }

    /** 与 StartBattle 的 EXAM 分支同一口径（纯函数，同输入同结果）。 */
    private suspend fun select(kpIds: List<String>, level: Int, rotation: Int): ExamPlanner.Selection {
        val pool = learningDao.cardsInKps(kpIds)
        return ExamPlanner.plan(
            candidates = pool.map {
                ExamPlanner.Candidate(it.cardId, it.kpId, cardTypeOf(it.type), it.difficulty)
            },
            limit = PromotionRules.MAX_EXAM_QUESTIONS,
            rotation = rotation,
            level = level
        )
    }

    private fun cardTypeOf(type: Int): CardType =
        CardType.entries.getOrNull(type) ?: CardType.SINGLE_CHOICE

    // ---------------- 结算 ----------------

    /**
     * 按真实作答结算检定。**只有全对（且 ≥2 题）才推进**；失败不降级、不扣任何东西。
     * 拒绝使用任何外部传入的「是否通过」布尔值——这正是 P24 及以前被硬编码 true 的那个洞。
     */
    suspend fun finish(spec: ExamSpec, correct: Int, total: Int): Outcome {
        val passed = PromotionRules.passed(correct, total)
        return when (spec.kind) {
            ExamSpec.Kind.SCHOLAR_STAR -> {
                val r = grow.evolveStar(spec.scholarId, examAllCorrect = passed)
                when (r) {
                    is GrowScholarUseCase.Result.Ok -> Outcome(
                        kind = spec.kind,
                        title = spec.title,
                        passed = true,
                        levelBefore = spec.levelBefore,
                        levelAfter = r.growth.starLevel,
                        detail = "星级进化至 L${r.growth.starLevel}（属性永久提升）· ${breakdown(spec)}"
                    )
                    is GrowScholarUseCase.Result.Fail -> Outcome(
                        kind = spec.kind,
                        title = spec.title,
                        passed = false,
                        levelBefore = spec.levelBefore,
                        levelAfter = r.growth.starLevel,
                        detail = if (passed) "条件已变化：${r.reason}" else "检定未全对，星级不变（不降级）"
                    )
                }
            }
            ExamSpec.Kind.KP_LEVEL -> {
                val kp = learningDao.kp(spec.kpId)
                if (kp == null) {
                    return Outcome(
                        spec.kind, spec.title, false, spec.levelBefore, spec.levelBefore,
                        "知识点已不存在"
                    )
                }
                val streak = PromotionRules.trailingStreak(
                    learningDao.recentCorrectByKp(kp.kpId, PromotionRules.REQUIRED_STREAK)
                )
                val ok = levelUpKp(
                    LevelUpKpUseCase.Params(
                        kpId = kp.kpId,
                        consecutiveCorrect = streak,
                        examAllCorrect = passed,
                        masteryThreshold = PromotionRules.MASTERY_THRESHOLD,
                        requiredStreak = PromotionRules.REQUIRED_STREAK
                    )
                )
                val after = learningDao.kp(kp.kpId)?.currentLevel ?: kp.currentLevel
                Outcome(
                    kind = spec.kind,
                    title = spec.title,
                    passed = ok,
                    levelBefore = kp.currentLevel,
                    levelAfter = after,
                    detail = when {
                        ok -> "等级提升至 L$after（能力等级是战力与解锁的依据）· ${breakdown(spec)}"
                        !passed -> "检定未全对，等级不变（不降级）"
                        else -> "条件已变化：连对 $streak/${PromotionRules.REQUIRED_STREAK}，等级不变"
                    }
                )
            }
        }
    }

    /** P26：结算页用一句话说清「这场检定到底考了什么」。 */
    private fun breakdown(spec: ExamSpec): String =
        if (spec.fillerCount > 0) {
            "L${spec.level} 题 ${spec.exactCount} 道 + 补位 ${spec.fillerCount} 道"
        } else if (spec.exactCount > 0) {
            "全为 L${spec.level} 题"
        } else {
            "L${spec.level} 检定"
        }

    // ---------------- 只读查询（图鉴/名士页） ----------------

    /**
     * 全库检定就绪度（图鉴页一次算完）。
     *
     * 626 个知识点逐个查库会是 1262 次 IO，因此用两条批量查询（发布卡的题型+难度 + 最近作答）
     * 在内存里聚合。作答记录按时间倒序取回，`groupBy` 保持组内顺序，末尾连续判定才成立。
     */
    suspend fun readinessAll(): Map<String, PromotionRules.Readiness> {
        val kps = learningDao.allKps()
        val kinds = learningDao.publishedCardKinds().groupBy { it.kpId }
        val byKp = learningDao.recentAnswersWithKp().groupBy({ it.kpId }, { it.correct })
        return kps.associate { kp ->
            val cards = kinds[kp.kpId].orEmpty()
            kp.kpId to PromotionRules.readiness(
                level = kp.currentLevel,
                targetLevel = kp.targetLevel,
                mastery = kp.mastery,
                streak = PromotionRules.trailingStreak(byKp[kp.kpId] ?: emptyList()),
                questionCount = cards.size,
                sameLevelCount = cards.count {
                    AbilityLevelRules.cardLevel(cardTypeOf(it.type), it.difficulty) == kp.currentLevel
                }
            )
        }
    }

    suspend fun readinessOf(kp: com.moyun.academy.core.data.room.entity.KnowledgePointEntity): PromotionRules.Readiness =
        readinessOf(kp.kpId, kp.currentLevel, kp.targetLevel, kp.mastery)

    private suspend fun readinessOf(
        kpId: String,
        currentLevel: Int,
        targetLevel: Int,
        mastery: Float
    ): PromotionRules.Readiness {
        val streak = PromotionRules.trailingStreak(
            learningDao.recentCorrectByKp(kpId, PromotionRules.REQUIRED_STREAK)
        )
        val cards = learningDao.cardsByKp(kpId)
        return PromotionRules.readiness(
            level = currentLevel,
            targetLevel = targetLevel,
            mastery = mastery,
            streak = streak,
            questionCount = cards.size,
            sameLevelCount = cards.count {
                AbilityLevelRules.cardLevel(cardTypeOf(it.type), it.difficulty) == currentLevel
            }
        )
    }
}
