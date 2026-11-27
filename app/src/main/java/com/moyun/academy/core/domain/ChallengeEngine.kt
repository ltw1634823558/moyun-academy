package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Challenge
import com.moyun.academy.core.model.Domain

/**
 * 周/月挑战（设计 11 节「每周主题（如"算法周"），完成专项卡组有奖励 | 定向补齐薄弱领域」，P30）。
 *
 * 全部纯函数：不访问数据库、不取系统时间（now 由调用方注入），便于单测与复现。
 *
 * 反作弊底线（设计 11 节）：**奖励入口必须经过答题**——
 * 进度只认 `battle_answers` 真实答题记录（与每日任务/「连对」同口径；
 * 专项练习/自测/检定不留 battle_answers，不计入挑战进度，见 README 已知限制）。
 */

/** 挑战定义（生成期模板；落库后成为 Challenge 行）。 */
data class ChallengeDef(
    val id: String,
    val periodKey: String,
    val periodType: Int,
    val title: String,
    val description: String,
    val themeDomain: String? = null,
    val target: Int,
    val rewardToken: Int
)

/**
 * 周主题选取（「定向补齐薄弱领域」）：
 * 取**平均掌握度最低**的领域为本周主题；并列时按周键哈希确定性破平
 * （同一周键 + 同一掌握度分布永远得到同一主题，可复现、可测试）。
 */
object ChallengeThemeEngine {

    /**
     * @param domainMastery 各领域平均掌握度（0..1）；缺项视为 0（空领域最弱，优先补白）。
     */
    fun pickTheme(weekKey: String, domainMastery: Map<Domain, Float>): Domain {
        val scored = Domain.entries.map { d -> d to (domainMastery[d] ?: 0f) }
        val min = scored.minOf { it.second }
        val tied = scored.filter { it.second == min }.map { it.first }
            .sortedBy { it.code } // 固定顺序，保证破平结果确定
        return tied[Math.floorMod(weekKey.hashCode(), tied.size)]
    }
}

/** 主题周挑战 + 月挑战的定义目录。 */
object ChallengeCatalog {

    /**
     * 主题周挑战 2 条：
     *  - 「{主题}攻坚」本周在主题领域答对 30 题（对应设计「完成专项卡组」的答题核）；
     *  - 「{主题}开卷」本周完成 2 场以主题领域为主的战斗（战斗中≥半数作答卡属主题域）。
     */
    fun themedWeekly(weekKey: String, theme: Domain): List<ChallengeDef> {
        val label = theme.label
        return listOf(
            ChallengeDef(
                id = "wch_${weekKey}_${theme.code}_correct",
                periodKey = weekKey, periodType = Challenge.TYPE_WEEK,
                title = "${label}攻坚",
                description = "本周在${label}领域答对 30 道题",
                themeDomain = theme.code, target = 30, rewardToken = 60
            ),
            ChallengeDef(
                id = "wch_${weekKey}_${theme.code}_battles",
                periodKey = weekKey, periodType = Challenge.TYPE_WEEK,
                title = "${label}开卷",
                description = "本周完成 2 场以${label}为主的战斗",
                themeDomain = theme.code, target = 2, rewardToken = 40
            )
        )
    }

    /** 月挑战 2 条（月键 yyyy-MM）：总量 + 广度（博闻，映射知识面）。 */
    fun monthly(monthKey: String): List<ChallengeDef> = listOf(
        ChallengeDef(
            id = "mch_${monthKey}_correct",
            periodKey = monthKey, periodType = Challenge.TYPE_MONTH,
            title = "月度攻坚", description = "本月累计答对 300 道题",
            target = 300, rewardToken = 150
        ),
        ChallengeDef(
            id = "mch_${monthKey}_breadth",
            periodKey = monthKey, periodType = Challenge.TYPE_MONTH,
            title = "博闻之月", description = "本月在 4 个领域各答对至少 15 道题",
            target = 4, rewardToken = 120
        )
    )
}

/**
 * 挑战进度指标（纯函数，从真实答题记录聚合）。
 *
 * @param cardDomain 卡片 id → 所属领域 code（"D2"…），由服务层从 cards/kpId 前缀构建。
 */
object ChallengeMetrics {

    /** 答题记录投影（battle_answers 的最小视图）。 */
    data class Answer(val battleId: String, val cardId: String, val correct: Boolean)

    /** 主题领域答对题数。 */
    fun themeCorrect(
        answers: List<Answer>,
        cardDomain: Map<String, String>,
        themeCode: String
    ): Int = answers.count { it.correct && cardDomain[it.cardId] == themeCode }

    /** 以主题领域为主的战斗场数（该场≥半数作答卡属主题域）。 */
    fun themeBattles(
        answers: List<Answer>,
        cardDomain: Map<String, String>,
        themeCode: String
    ): Int = answers.groupBy { it.battleId }.count { (_, rows) ->
        rows.isNotEmpty() &&
            rows.count { cardDomain[it.cardId] == themeCode } * 2 >= rows.size
    }

    /** 月度答对题数。 */
    fun monthCorrect(answers: List<Answer>): Int = answers.count { it.correct }

    /** 月度「博闻」：答对 ≥threshold 题的领域个数。 */
    fun monthDomains(
        answers: List<Answer>,
        cardDomain: Map<String, String>,
        threshold: Int = 15
    ): Int {
        val perDomain = mutableMapOf<String, Int>()
        answers.forEach { a ->
            if (a.correct) {
                val d = cardDomain[a.cardId] ?: return@forEach
                perDomain[d] = (perDomain[d] ?: 0) + 1
            }
        }
        return perDomain.values.count { it >= threshold }
    }
}

/** 挑战行更新（纯函数）：进度封顶、claimed 幂等、旧周期行不由本函数触碰（历史保留）。 */
object ChallengeEngine {

    /**
     * @param metrics 定义 id → 当前实际进度（由 [ChallengeMetrics] 聚合）。
     * @param existing 已存在的行（按 id 匹配；claimed/createdAt 从旧行继承）。
     */
    fun evaluate(
        defs: List<ChallengeDef>,
        metrics: Map<String, Int>,
        existing: List<Challenge>,
        now: Long
    ): List<Challenge> {
        val byId = existing.associateBy { it.id }
        return defs.map { def ->
            val prev = byId[def.id]
            val raw = (metrics[def.id] ?: 0).coerceAtLeast(0)
            Challenge(
                id = def.id,
                periodKey = def.periodKey,
                periodType = def.periodType,
                title = def.title,
                description = def.description,
                themeDomain = def.themeDomain,
                target = def.target,
                progress = raw.coerceAtMost(def.target),
                rewardToken = def.rewardToken,
                claimed = prev?.claimed ?: false,
                createdAt = prev?.createdAt ?: now
            )
        }
    }
}
