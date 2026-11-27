package com.moyun.academy.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.toKp
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.data.BootstrapState
import com.moyun.academy.core.domain.RealmResult
import com.moyun.academy.core.domain.ItemEconomy
import com.moyun.academy.core.usecase.DailyQuestService
import com.moyun.academy.core.usecase.GetHabitUseCase
import com.moyun.academy.core.usecase.GetRealmUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

data class DomainProgress(val domain: Domain, val total: Int, val mastered: Int)
data class QuestUi(
    val id: String,
    val title: String,
    val target: Int,
    val progress: Int,
    val rewardToken: Int,
    val claimed: Boolean,
    /** P30 挑战的说明行（「本周在程序设计领域答对 30 道题」）；每日任务为空不显示。 */
    val desc: String = "",
    /** P41：随发道具奖励文案（如「礼记×1」）；由 id 经 ItemEconomy 纯函数派生，只做展示。 */
    val itemReward: String = ""
) {
    /** 达标且未领取 → 主页显示「领取」按钮（P3：显式领取，给用户可见反馈）。 */
    val claimable: Boolean get() = !claimed && progress >= target
}

data class HomeUiState(
    val dueCount: Int = 0,
    val ownedCount: Int = 0,
    val totalKps: Int = 0,
    val masteredKps: Int = 0,
    val domainProgress: List<DomainProgress> = emptyList(),
    val quests: List<QuestUi> = emptyList(),
    /** P30：周/月挑战（周主题补弱 + 月度博闻），复用任务卡片交互。 */
    val challenges: List<QuestUi> = emptyList(),
    val realm: RealmResult? = null,   // P12：学者境界（真实学习成果派生）
    val currentStreak: Int = 0,       // P16：当前连续复习天数（设计方案 20.1 主页门头承诺）
    val longestStreak: Int = 0,       // P16：历史最长连续复习天数
    /** P21：书院（玩家）状态——等级/经验/体力/金币（设计方案 9.3 + 20.1 门头）。 */
    val academy: com.moyun.academy.core.usecase.AcademyProgressUseCase.AcademySnapshot? = null,
    val loading: Boolean = true,
    val questTip: String = "",     // 领取反馈（领取成功/尚不可领取）
    /** P32 / 设计 20.1：到期 0 张时的「下一步学什么」——已 mastered KP 的直接后继。 */
    val nextRecommendations: List<String> = emptyList()
)

/** 主页真实数据（P1-14）：到期卡数 / 领域掌握度进度 / 每日任务。 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val gameDao: GameDao,
    private val scholarDao: com.moyun.academy.core.data.room.dao.ScholarDao,
    private val dailyQuests: DailyQuestService,
    private val challengeService: com.moyun.academy.core.usecase.ChallengeService,
    private val getRealm: GetRealmUseCase,
    private val getHabit: GetHabitUseCase,
    private val academyProgress: com.moyun.academy.core.usecase.AcademyProgressUseCase,
    private val bootstrapState: BootstrapState,
    private val refreshSignal: com.moyun.academy.core.data.DataRefreshSignal,
    private val questions: com.moyun.academy.core.domain.QuestionEngine
) : ViewModel() {

    private val _ui = MutableStateFlow(HomeUiState())
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    init {
        refresh()
        // 首次启动的内容导入晚于首屏渲染，导入完成后再刷一次，避免显示旧统计
        viewModelScope.launch {
            bootstrapState.ready.collect { if (it) refresh() }
        }
        // 备份恢复/清空进度会整体改写数据：收到信号就重载，避免停留在旧数字
        viewModelScope.launch {
            refreshSignal.events.collect { refresh() }
        }
        // P21：体力是「懒惰恢复」（只在读取时按经过时间结算），停在同一屏时数字也要自己往上走，
        // 所以每分钟重读一次书院状态。这里只读一行、只在真的涨点时写库。
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                refreshAcademy()
            }
        }
    }

    /** 领取任务奖励（幂等：未达标/已领取返回 0）。 */
    fun claimQuest(id: String) {
        viewModelScope.launch {
            val granted = dailyQuests.claim(id)
            _ui.value = _ui.value.copy(
                questTip = if (granted > 0) "已领取 $granted 花诏令" else "该任务尚不可领取或已领取"
            )
            refresh()
        }
    }

    /** P30：领取挑战奖励（同每日任务的显式领取语义，幂等）。 */
    fun claimChallenge(id: String) {
        viewModelScope.launch {
            val granted = challengeService.claim(id)
            _ui.value = _ui.value.copy(
                questTip = if (granted > 0) "已领取 $granted 花诏令" else "该挑战尚不可领取或已领取"
            )
            refresh()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val kps = learningDao.allKps().map { it.toKp() }
            val mastered = kps.count { it.mastery >= 0.8f }
            // 按「实际有内容的领域」动态生成（规则统一在 DomainGrouping，见 P19-L）。
            // 此前硬编码 D3/D6，新领域（如 D2）题库已导入却永远不显示在主页。
            val domains = com.moyun.academy.core.domain.DomainGrouping.mapByDomain(kps) { d, dk ->
                DomainProgress(d, dk.size, dk.count { it.mastery >= 0.8f })
            }
            val today = dayStart(now)
            // 每日任务：跨天自动补新、按真实答题回填进度、达标发奖（P2 修复）
            val quests = runCatching { dailyQuests.refresh(now).quests }
                .getOrElse { gameDao.questsOf(today) }
                .map {
                    QuestUi(
                        it.id, it.title, it.target, it.progress, it.rewardToken, it.claimed,
                        itemReward = ItemEconomy.dropsText(
                            ItemEconomy.questDrop(it.id.startsWith(DailyQuestService.PREFIX_ENEMY))
                        )
                    )
                }
            // P30：周/月挑战——建行（周主题冻结）+ 真实进度回填，失败不挡主页其余数据
            val challenges = runCatching { challengeService.refresh(now).challenges }
                .getOrDefault(emptyList())
                .sortedWith(compareBy({ it.periodType }, { it.id }))
                .map {
                    QuestUi(
                        it.id, it.title, it.target, it.progress, it.rewardToken, it.claimed,
                        it.description,
                        itemReward = ItemEconomy.dropsText(ItemEconomy.challengeDrop(it.id))
                    )
                }
            val habit = runCatching { getHabit(now) }.getOrNull()
            val academy = runCatching { academyProgress.snapshot(now) }.getOrNull() // P21：装配失败不挡主页其余数据
            val due = learningDao.dueCount(now)
            // P32 / 设计 17.4「recommendNext」+ 20.1「N=0 显示专项挑战入口」：
            // 只在真的无卡可打时才扫前置表算后继（1006 次单查，不放进每次常规刷新）。
            val recommendations = if (due == 0) {
                runCatching {
                    val prereqs = kps.associate { it.kpId to learningDao.prereqsOf(it.kpId) }
                    questions.recommendNext(kps.map { it.kpId }.toSet(), kps, prereqs)
                        .take(3).map { it.title }
                }.getOrDefault(emptyList())
            } else emptyList()
            _ui.value = HomeUiState(
                dueCount = due,
                nextRecommendations = recommendations,
                ownedCount = scholarDao.ownedProgressOnce().size,
                totalKps = kps.size,
                masteredKps = mastered,
                domainProgress = domains,
                quests = quests,
                challenges = challenges,
                realm = runCatching { getRealm() }.getOrNull(), // P12：境界装配失败不影响主页其余数据
                currentStreak = habit?.currentStreak ?: 0,     // P16：连续复习天数，装配失败显示 0
                longestStreak = habit?.longestStreak ?: 0,
                academy = academy,
                loading = false
            )
        }
    }

    /** 只刷新书院状态（体力的分钟级恢复），不动待复习数与领域统计，避免每分钟重扫全库。 */
    private fun refreshAcademy() {
        viewModelScope.launch {
            val snapshot = runCatching { academyProgress.snapshot() }.getOrNull() ?: return@launch
            _ui.value = _ui.value.copy(academy = snapshot)
        }
    }

    private fun dayStart(now: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }
}
