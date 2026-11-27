package com.moyun.academy.core.domain

import kotlin.math.roundToInt

/**
 * P12：学者境界（玩家学衔）纯领域引擎。
 *
 * 把玩家的**真实学习成果**映射为国风学衔——这是核心学习循环的长期激励层：
 * 玩家每次答题/复习/闯关/达成成就，都在为「境界」积累进度，让散落的数值有一个可追逐的称号。
 *
 * 设计底线（与项目一贯原则一致）：
 *  - **纯派生，不入库**：境界由现有真实数据实时算出，不新增表、不写 SharedPreferences；
 *    备份恢复/清空进度后随数据源自动重算，不存在「境界与战绩不同步」；
 *  - **只读、不碰数值**：学力值绝不参与 SRS、伤害公式、抽卡、养成——它只是展示层的勋章；
 *  - **四维加权**：掌握度点亮为主，答对量/闯关星级/成就为辅，引导「学懂」而非「刷量」；
 *  - **纯函数、零 Android 依赖**：now 不参与（境界与时间无关），可单测、可复现。
 */

/** 境界计算输入：全部来自已有真实数据（由 GetRealmUseCase 从 Room/Store 汇总）。 */
data class RealmSnapshot(
    val masteredKps: Int = 0,      // 掌握度 ≥ 0.8 的知识点数（主维度）
    val totalKps: Int = 0,         // 总知识点数（仅用于进度展示，不影响学力值）
    val totalCorrect: Int = 0,     // 累计答对题数
    val wins: Int = 0,             // 累计胜场
    val questStars: Int = 0,       // 闯关累计星级（所有关卡最佳星级之和）
    val unlockedAchievements: Int = 0 // 已解锁成就数
)

/** 四维学力贡献（展示用，让玩家看清「差在哪」）。 */
data class RealmContribution(
    val mastery: Int,
    val answers: Int,
    val quests: Int,
    val achievements: Int
) {
    val total: Int get() = mastery + answers + quests + achievements
}

/** 单个学衔档位。 */
data class RealmTier(
    val index: Int,          // 0-based 档位序号
    val name: String,        // 学衔名（童生/秀才/…）
    val title: String,       // 雅称（副标题）
    val minPower: Int,       // 进入该档所需最低学力值
    val description: String  // 一句话释义
)

/** 境界计算结果。 */
data class RealmResult(
    val tier: RealmTier,
    val power: Int,                       // 当前学力值
    val contributions: RealmContribution, // 四维拆分
    val next: RealmTier?,                 // 下一档；已满级为 null
    val toNext: Int,                      // 距下一档还差多少学力值；已满级为 0
    val progress: Float                   // 本档内进度 [0,1]；已满级为 1
)

object RealmEngine {

    /**
     * 科举意象学衔阶梯（由低到高）。门槛为学力值累计阈值，随档位递增。
     * 学力值公式（四维加权， mastery 为主）：
     *   mastery   = 点亮 KP 数 × 12
     *   answers   = 累计答对 / 5（向下取整）
     *   quests    = 闯关星级 × 8
     *   achvs     = 成就数 × 10
     * 以 212 KP 满点亮 ≈ 2544 学力值封顶，配合阶梯门槛覆盖从零基础到全通关。
     */
    val TIERS: List<RealmTier> = listOf(
        RealmTier(0, "蒙学", "初入书塾", 0, "识字断句，始知学问之门。"),
        RealmTier(1, "童生", "诵诗习字", 60, "日课不辍，渐有根基。"),
        RealmTier(2, "秀才", "庠序有声", 180, "贯通一经，可授业解惑。"),
        RealmTier(3, "举人", "乡试成名", 420, "学识卓然，乡里称善。"),
        RealmTier(4, "贡士", "会试登榜", 780, "博采众长，入京对策。"),
        RealmTier(5, "进士", "殿试及第", 1260, "学养深厚，金榜题名。"),
        RealmTier(6, "翰林", "著作等身", 1900, "学贯古今，文章宗师。"),
        RealmTier(7, "大学士", "一代宗师", 2700, "集大成者，学界泰山。")
    )

    /** 四维学力贡献；输入先做非负归一，杜绝脏数据产生负学力值。 */
    fun contributions(s: RealmSnapshot): RealmContribution = RealmContribution(
        mastery = s.masteredKps.coerceAtLeast(0) * 12,
        answers = (s.totalCorrect.coerceAtLeast(0) / 5),
        quests = s.questStars.coerceAtLeast(0) * 8,
        achievements = s.unlockedAchievements.coerceAtLeast(0) * 10
    )

    /** 总学力值。wins 不单独计分（已隐含在 totalCorrect 里），避免重复加权。 */
    fun powerOf(s: RealmSnapshot): Int = contributions(s).total

    /**
     * 计算境界。纯函数：相同快照恒定返回相同结果。
     * 取「minPower ≤ power」的最高档；满级时 next=null、progress=1。
     */
    fun evaluate(s: RealmSnapshot): RealmResult {
        val c = contributions(s)
        val power = c.total
        var idx = 0
        for (i in TIERS.indices) {
            if (power >= TIERS[i].minPower) idx = i else break
        }
        val tier = TIERS[idx]
        val next = TIERS.getOrNull(idx + 1)
        val toNext = if (next != null) (next.minPower - power).coerceAtLeast(0) else 0
        val progress = if (next == null) 1f else {
            val span = (next.minPower - tier.minPower).coerceAtLeast(1)
            ((power - tier.minPower).toFloat() / span).coerceIn(0f, 1f)
        }
        return RealmResult(tier, power, c, next, toNext, progress)
    }

    /** 供 UI 显示「学力值百分比进度」用的整数百分比（0..100）。 */
    fun progressPercent(r: RealmResult): Int = (r.progress * 100).roundToInt().coerceIn(0, 100)
}
