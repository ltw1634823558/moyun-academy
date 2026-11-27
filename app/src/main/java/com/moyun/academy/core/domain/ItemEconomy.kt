package com.moyun.academy.core.domain

/**
 * 养成道具产出规则（设计 9.2 材料体系，P31）。纯函数，不碰数据库。
 *
 * 设计 9.2 来源表：经验书 ← 战斗结算、每日任务；玉樱 ← 任务、签到。
 * 反作弊口径与金叶子（P24）一致：**掉落入口必须经过真实答题**，
 * 不做纯登录/纯点击发放（签到沿用「当天必须复习过」的既有门槛）。
 */
object ItemEconomy {

    /** 周挑战 id 前缀（ChallengeCatalog.themedWeekly：`wch_{weekKey}_{domain}_{metric}`）。 */
    const val PREFIX_WEEKLY = "wch_"

    /** 月挑战「博闻之月」id 后缀。 */
    const val SUFFIX_BREADTH = "_breadth"

    /** 月挑战「月度攻坚」id 后缀。 */
    const val SUFFIX_MONTH_CORRECT = "_correct"

    /**
     * 战斗结算掉落：与金叶子同门槛——**胜利或答对 ≥3 题**才发礼记 ×1
     * （新手期打不空敌方血，「答对 ≥3 题」保证认真作答也能拿到产出）。
     */
    fun battleDrop(win: Boolean, correctCount: Int): Map<String, Int> =
        if (win || correctCount >= LeafEconomy.BATTLE_CORRECT_THRESHOLD) {
            mapOf(ItemCatalog.EXP_S to 1)
        } else emptyMap()

    /** 每日任务随奖：每条达标任务发礼记 ×1；「宿敌卡」任务额外银纹 ×1。 */
    fun questDrop(isNemesisQuest: Boolean): Map<String, Int> =
        if (isNemesisQuest) mapOf(ItemCatalog.EXP_S to 1, ItemCatalog.JADE_S to 1)
        else mapOf(ItemCatalog.EXP_S to 1)

    /** 签到掉落：银纹玉樱 ×1（签到门槛本身要求「当天必须复习过」，见 LeafEconomy.checkin）。 */
    fun checkinDrop(): Map<String, Int> = mapOf(ItemCatalog.JADE_S to 1)

    /**
     * 掉落表 → 展示文案（P41）：「礼记×1」「礼记×1 + 银纹玉樱×1」。
     * 供任务/挑战卡把「随发道具」显示在奖励行（P39 边界第 1 条收口：此前 UI 只显示
     * 花诏令，玩家不知道达标后还有什么道具）。只做展示，不参与任何数值判定。
     */
    fun dropsText(drops: Map<String, Int>): String = drops.entries
        .joinToString(" + ") { (id, n) -> "${ItemCatalog.nameOf(id)}×$n" }

    /**
     * 挑战领取掉落（P39）：中高阶经验书的稳定产出挂点。
     *
     * 口径说明：设计 413 经验书来源表写「战斗结算、每日任务」，但 P31 边界如实记录了
     * 「中阶/高阶书（诗经/乐府）暂无稳定产出」——每日任务只发礼记，挑战这个「任务」的
     * 周期化形态（设计 491 行把每日任务与挑战并列为同源产出）自 P30 起只发花诏令/金纹。
     * 本函数按周期节奏分配经验书层级：
     *  - 周挑战（主题攻坚/主题开卷）→ 诗经 ×1：5000 EXP，周节奏，两条各一本（每周至多 2 本）；
     *  - 月挑战「月度攻坚」（答对 300 题）→ 乐府 ×1：30000 EXP，月节奏 + 大目标匹配稀缺度；
     *  - 月挑战「博闻之月」→ 金纹玉樱 ×1（P31 口径不变：金纹仍是 UR 突破料唯一稳定出口）。
     *
     * 反作弊口径不变：挑战进度只认 `battle_answers` 真实答题（ChallengeEngine），领取必须达标。
     */
    fun challengeDrop(challengeId: String): Map<String, Int> = when {
        challengeId.startsWith(PREFIX_WEEKLY) -> mapOf(ItemCatalog.EXP_M to 1)
        challengeId.endsWith(SUFFIX_BREADTH) -> mapOf(ItemCatalog.JADE_L to 1)
        challengeId.endsWith(SUFFIX_MONTH_CORRECT) -> mapOf(ItemCatalog.EXP_L to 1)
        else -> emptyMap()
    }

    /**
     * 突破材料校验（设计 9.2：R/SR/SSR 用银纹、UR 用金纹；数量梯度 1+已突破次数）。
     * @return null 表示材料齐全；否则返回可直接展示的缺口说明。
     */
    fun breakthroughBlocker(
        rarity: com.moyun.academy.core.model.Rarity,
        breakthroughCount: Int,
        fragmentsOwned: Int,
        jadeOwned: Int,
        fragmentsNeeded: Int,
        jadeNeeded: Int
    ): String? {
        val jadeName = ItemCatalog.nameOf(ItemCatalog.jadeFor(rarity))
        return when {
            fragmentsOwned < fragmentsNeeded -> "碎片不足（$fragmentsOwned/$fragmentsNeeded）"
            jadeOwned < jadeNeeded -> "${jadeName}不足（$jadeOwned/$jadeNeeded）"
            else -> null
        }
    }
}
