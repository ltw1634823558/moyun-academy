package com.moyun.academy.core.usecase

import com.moyun.academy.core.domain.ItemEconomy
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.domain.LeafEconomy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 金叶子的唯一写入入口（设计方案 11A.4）。
 *
 * 为什么要一个 UseCase：金叶子是**稀有货币**（十连一次要 10 枚），
 * 三个产出点（签到 / 战斗胜利 / 掌握度里程碑）都可能与抽卡扣款并发落到同一行 `currency`。
 * 这里用 [Mutex] 把「读状态 → 判条件 → 写余额 + 写标记」串成临界区，
 * 加余额的语句本身也是原子自增（[GameDao.addLeaf]），两道保险叠加不会重复发、也不会丢。
 *
 * 刻意不做的事：**不提供「花诏令兑金叶子」**。设计把两种货币的分工写得很清楚
 * （花诏令=单抽、金叶子=十连），一兑换就等于抹掉分工，还给了「刷花诏令 = 刷十连」的套利路径。
 * 老用户兜底放在迁移里（一次性补 10 叶），而不是开一个长期汇率。
 */
class LeafEconomyUseCase(private val gameDao: GameDao) {

    private val mutex = Mutex()

    /**
     * 抽卡页用的金叶子快照。
     * @param blocker 不能签到的原因（可直接展示）；可签时为 null
     */
    data class Snapshot(
        val leaf: Int,
        val checkedInToday: Boolean,
        val reviewedToday: Boolean,
        val canCheckin: Boolean,
        val checkinReward: Int,
        val blocker: String? = null
    )

    /** 签到结果；[granted] 为本次实际到手数量（0 表示没发）。 */
    data class CheckinOutcome(
        val granted: Int,
        val status: LeafEconomy.Checkin,
        val leaf: Int
    ) {
        val ok: Boolean get() = granted > 0
    }

    suspend fun snapshot(now: Long = System.currentTimeMillis()): Snapshot = mutex.withLock {
        snapshotLocked(now)
    }

    /**
     * 每日签到。
     *
     * 两个条件缺一不可：① 不是同一自然日的重复签到；② 今天真的复习过至少一张卡。
     * 第二条是设计要求（11A.4「货币产出速率绑定真实复习量」）——不做登录即领，
     * 否则「打开 App 就白拿叶子」，十连会和真实学习量脱钩。
     */
    suspend fun checkIn(now: Long = System.currentTimeMillis()): CheckinOutcome = mutex.withLock {
        val today = DailyQuestService.dayStart(now)
        val state = gameDao.playerState()
        val reviewed = gameDao.answersSince(today).isNotEmpty()
        val status = LeafEconomy.checkin(
            lastCheckinDay = state?.lastCheckinDay ?: 0L,
            today = today,
            reviewedToday = reviewed
        )
        if (status !is LeafEconomy.Checkin.Ok) {
            return@withLock CheckinOutcome(0, status, leafLocked())
        }
        // 先落签到日（幂等闸门），再发叶：即使发叶那一步崩了，也只是少一笔，
        // 绝不可能因为重试而一天签两次。反序则会出现「叶子到手、日期没写」的刷取漏洞。
        gameDao.setLastCheckinDay(today)
        gameDao.addLeaf(status.reward)
        // P31：签到随发银纹玉樱 ×1（设计 9.2「玉樱来源=任务、签到」；复用同一幂等闸门）
        runCatching { gameDao.grantItems(ItemEconomy.checkinDrop()) }
        CheckinOutcome(status.reward, status, leafLocked())
    }

    /**
     * 战斗结算发叶。
     *
     * 只认「计入复习的战斗」——练习/自测局根本不走 `SettleBattleUseCase`，
     * 所以这里不需要再区分模式。判定见 [LeafEconomy.battleReward]：
     * 胜利或答对 ≥3 题才发，「故意速死」拿不到。
     *
     * @return 本次发放数量
     */
    suspend fun awardBattle(win: Boolean, correctCount: Int): Int = mutex.withLock {
        val reward = LeafEconomy.battleReward(win, correctCount)
        if (reward <= 0) return@withLock 0
        gameDao.addLeaf(reward)
        reward
    }

    /**
     * 掌握度里程碑发叶。[count] 为本场首次达标的知识点个数，由调用方在标记完
     * `leafMilestoneAwarded` 之后传入（先标记后发钱，重复调用的代价最多是少发，不会多刷）。
     */
    suspend fun awardMilestones(count: Int): Int = mutex.withLock {
        if (count <= 0) return@withLock 0
        val granted = count * LeafEconomy.MILESTONE_REWARD
        gameDao.addLeaf(granted)
        granted
    }

    /** 当前余额（行长不存在按默认值算，与首次启动口径一致）。 */
    private suspend fun leafLocked(): Int = gameDao.currency()?.leaf ?: LeafEconomy.WELCOME_GRANT

    private suspend fun snapshotLocked(now: Long): Snapshot {
        val today = DailyQuestService.dayStart(now)
        val last = gameDao.playerState()?.lastCheckinDay ?: 0L
        val reviewed = gameDao.answersSince(today).isNotEmpty()
        val status = LeafEconomy.checkin(last, today, reviewed)
        return Snapshot(
            leaf = leafLocked(),
            checkedInToday = last >= today,
            reviewedToday = reviewed,
            canCheckin = status is LeafEconomy.Checkin.Ok,
            checkinReward = LeafEconomy.CHECKIN_REWARD,
            blocker = when (status) {
                is LeafEconomy.Checkin.AlreadyDone -> "今日已签到"
                is LeafEconomy.Checkin.NeedReview -> "今天还没复习，先完成一次复习再来"
                else -> null
            }
        )
    }
}
