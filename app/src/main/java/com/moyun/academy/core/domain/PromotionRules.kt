package com.moyun.academy.core.domain

/**
 * 升级检定规则（P25，设计方案 第 5 节「升级判定」+ 9.1「掌握度进化需通过升级检定」）。
 *
 * 背景：P1~P24 的「检定」是**不存在的**——
 *  - 图鉴页写着「等级 1/4」，但 `knowledge_points.current_level` 除重置外从未被写过；
 *  - `LevelUpKpUseCase` 自 P1 起由 Hilt 提供却**没有任何调用点**（死代码）；
 *  - 名士详情页的「掌握度进化（检定全对，星级 +1）」按钮，实际把
 *    `examAllCorrect = true` 硬编码进用例——所谓检定只是点一下按钮。
 *
 * 本对象把「什么条件算可以检定」与「什么算通过」变成可测的纯函数，供图鉴页、名士页与
 * 结算链路共用同一口径，避免 UI 与引擎各说一套。
 */
object PromotionRules {

    /** 连续答对该级题目的次数门槛（设计方案第 5 节建议 N=3）。 */
    const val REQUIRED_STREAK = 3

    /** 掌握度阈值（设计方案建议 0.8）。 */
    const val MASTERY_THRESHOLD = 0.8f

    /** 检定题量（设计方案第 5 节「抽 2–3 道该级题，全对」）。 */
    const val MIN_EXAM_QUESTIONS = 2
    const val MAX_EXAM_QUESTIONS = 3

    /**
     * 末尾连续答对数。入参必须**按时间倒序**（最新在前），遇到第一道错题即停。
     * 用「末尾连续」而不是「总正确率」：设计要的是「连续 N 次答对该级题」，
     * 断续的零散答对不该凑成一串。
     */
    fun trailingStreak(newestFirst: List<Boolean>): Int {
        var n = 0
        for (ok in newestFirst) {
            if (!ok) break
            n++
        }
        return n
    }

    /** 阻断原因：UI 直接展示，顺序即判定顺序（先看是否已满级，再看学习条件）。 */
    enum class Blocker { MAX_LEVEL, MASTERY, STREAK, NO_QUESTIONS }

    data class Readiness(
        val canExam: Boolean,
        val blocker: Blocker?,
        val level: Int,
        val targetLevel: Int,
        val mastery: Float,
        val streak: Int,
        val questionCount: Int,
        /** P26：其中「正好是当前等级」的题数；不足 2 道时检定要靠补位凑题。 */
        val sameLevelCount: Int = 0
    ) {
        /** 一句话说明「为什么现在不能检定 / 已经可以了」。 */
        fun hint(): String = when (blocker) {
            null -> if (sameLevelCount >= MIN_EXAM_QUESTIONS) {
                "可以开始：抽 $MIN_EXAM_QUESTIONS~$MAX_EXAM_QUESTIONS 道 L$level 题，全对即升一级"
            } else {
                "可以开始：L$level 本级题仅 $sameLevelCount 道，将用最接近等级的题补位"
            }
            Blocker.MAX_LEVEL -> "已达目标等级 L$targetLevel，无需再检定"
            Blocker.MASTERY ->
                "掌握度 ${(mastery * 100).toInt()}%，需 ≥ ${(MASTERY_THRESHOLD * 100).toInt()}%"
            Blocker.STREAK -> "最近连续答对 $streak/$REQUIRED_STREAK 题"
            Blocker.NO_QUESTIONS -> "该知识点凑不出 $MIN_EXAM_QUESTIONS 道检定题"
        }
    }

    /**
     * 判定某知识点此刻能否检定。
     *
     * @param questionCount 该知识点可用的已发布卡数——不足 2 张时抽不出 2 道题，
     *   与其让玩家点进战斗再被踢出来，不如在入口就说清楚。
     */
    fun readiness(
        level: Int,
        targetLevel: Int,
        mastery: Float,
        streak: Int,
        questionCount: Int,
        sameLevelCount: Int = 0
    ): Readiness {
        val blocker = when {
            level >= targetLevel -> Blocker.MAX_LEVEL
            mastery < MASTERY_THRESHOLD -> Blocker.MASTERY
            streak < REQUIRED_STREAK -> Blocker.STREAK
            questionCount < MIN_EXAM_QUESTIONS -> Blocker.NO_QUESTIONS
            else -> null
        }
        return Readiness(
            canExam = blocker == null,
            blocker = blocker,
            level = level,
            targetLevel = targetLevel,
            mastery = mastery,
            streak = streak,
            questionCount = questionCount,
            sameLevelCount = sameLevelCount
        )
    }

    /**
     * 检定通过判定：题量至少 [MIN_EXAM_QUESTIONS]，且全对。
     *
     * 检定战斗在 `BattleEngine.checkEnd` 里走独立分支——**出完所有题才结算**，
     * 不会因敌方血条被打空而提前结束（否则高练度名士 2 题就打空 3 题血条，
     * 会出现「3 题里答对 2 题」的假失败）。这里用 `correct >= total` 而非 `==`，
     * 只是为将来「中途退出 / 题量被裁剪」留一层防御。
     */
    fun passed(correct: Int, total: Int): Boolean =
        total >= MIN_EXAM_QUESTIONS && correct >= total
}

/**
 * 好感产出规则（P25）。
 *
 * 设计方案 9.1：好感靠「完成该名士擅长领域的题目」提升；第 11 节把底线写死：
 * **所有奖励的获取入口都必须经过答题，不存在纯点击领奖路径**。
 * 而在 P24 及以前，名士详情页有一个「好感 +10」按钮——点 10 次就能解锁知识点传记
 * （TC-P2-08 的解锁条件），与设计底线直接冲突。本对象把好感改成答题的副产物。
 */
object AffinityRules {

    /** 每答对一道「该名士主领域」的题，好感 +2。 */
    const val PER_CORRECT = 2

    /** 单场单名士好感上限：防止靠一场超长战斗刷穿传记门槛（100 点）。 */
    const val PER_BATTLE_CAP = 10

    /**
     * 按「主领域」统计好感增量。
     *
     * 口径说明：设计写的是「该名士擅长领域的题目」。本作没有「每张卡绑定某位名士」的
     * 持久关系（战斗里由当前存活名士出招），所以按领域匹配是最不容易出错的口径：
     * 答对的卡属于 D3，则所有主领域为 D3 的出战名士各得 +2。
     *
     * @param deployed 出战名士：scholarId → 主领域代码（如 "D3"）
     * @param answers  逐题作答：(卡所属领域代码, 是否答对)
     * @return scholarId → 好感增量（只含 >0，已按单场上限钳制）
     */
    fun gains(
        deployed: Map<String, String>,
        answers: List<Pair<String, Boolean>>
    ): Map<String, Int> {
        if (deployed.isEmpty()) return emptyMap()
        val raw = LinkedHashMap<String, Int>()
        answers.forEach { (domain, correct) ->
            if (!correct || domain.isBlank()) return@forEach
            deployed.forEach { (scholarId, mainDomain) ->
                if (mainDomain == domain) raw[scholarId] = (raw[scholarId] ?: 0) + PER_CORRECT
            }
        }
        return raw.mapValues { (_, v) -> v.coerceAtMost(PER_BATTLE_CAP) }
            .filterValues { it > 0 }
    }
}
