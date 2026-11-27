package com.moyun.academy.ui.quest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DomainQuestStore
import com.moyun.academy.core.data.PracticeConfigStore
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.toCard
import com.moyun.academy.core.data.toKp
import com.moyun.academy.core.domain.AcademyEngine
import com.moyun.academy.core.domain.DomainQuest
import com.moyun.academy.core.domain.DomainQuest.Level
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.AcademyProgressUseCase
import com.moyun.academy.core.usecase.StartBattleUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 关卡列表项（含进度与解锁态）。 */
data class QuestLevelUi(
    val level: Level,
    val stars: Int,
    val unlocked: Boolean
)

data class QuestUiState(
    val domain: Domain = Domain.D3,
    /** 实际有章节的领域（P19-E）：UI 据此渲染领域切换，不再硬编码 D3/D6。 */
    val availableDomains: List<Domain> = emptyList(),
    val levels: List<QuestLevelUi> = emptyList(),
    val totalCleared: Int = 0,
    val totalStars: Int = 0,
    /** P21：书院体力（闯关是「额外挑战」，每关固定消耗，到期复习不消耗）。 */
    val stamina: Int = 0,
    val staminaMax: Int = 20,
    val staminaCost: Int = 0,
    val gold: Int = 0,
    /** 体力不足时的弹窗数据；null = 不弹。 */
    val shortfall: StaminaShortfallUi? = null,
    /** 补体力等操作的结果反馈。 */
    val message: String = "",
    val loading: Boolean = true
) {
    /** 当前领域关卡的最近解锁关（第一个未通关且已解锁），供「继续闯关」定位。 */
    val nextLevel: QuestLevelUi?
        get() = levels.firstOrNull { it.unlocked && it.stars == 0 }
}

/** 体力不足弹窗：给出「还差多少、多久恢复、能否用金币补」三件确定信息。 */
data class StaminaShortfallUi(
    val cost: Int,
    val stamina: Int,
    val staminaMax: Int,
    val nextPointInSeconds: Long,
    val gold: Int,
    val goldCost: Int
) {
    val nextPointMinutes: Int get() = ((nextPointInSeconds + 59) / 60).toInt()
    val canRefill: Boolean get() = gold >= goldCost
}

/**
 * 领域闯关（P8）：按 KP 的领域 + 章节实时聚合关卡，读闯关星级决定解锁链。
 * 关卡本身不落库——新的内容包导入后章节自动出现，无需迁移。
 */
@HiltViewModel
class DomainQuestViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val questStore: DomainQuestStore,
    private val practiceStore: PracticeConfigStore,
    private val academyProgress: AcademyProgressUseCase,
    private val academyEngine: AcademyEngine
) : ViewModel() {

    private val _ui = MutableStateFlow(QuestUiState())
    val ui: StateFlow<QuestUiState> = _ui.asStateFlow()

    private var allLevels: List<Level> = emptyList()

    init { refresh() }

    fun setDomain(domain: Domain) {
        _ui.value = _ui.value.copy(domain = domain)
        renderLocked()
    }

    /** 数据量小（212 KP），每次进页面全量重算即可，避免缓存与恢复后的进度不同步。 */
    fun refresh() = viewModelScope.launch {
        val kpEntities = learningDao.allKps()
        val kps = kpEntities.map { it.toKp() }
        val cards = learningDao.allCards().map { it.toCard(kpEntities) }
        allLevels = DomainQuest.buildLevels(kps, cards)
        // 从完整关卡表反推「有内容的领域」，供 UI 渲染切换按钮
        val available = allLevels.map { it.domain }.distinct().sortedBy { it.ordinal }
        _ui.value = _ui.value.copy(availableDomains = available)
        renderLocked()
        // P21：进页面即按时间结算体力（懒惰恢复），并把余额显示在进度概览里
        val academy = runCatching { academyProgress.snapshot() }.getOrNull()
        _ui.value = _ui.value.copy(
            loading = false,
            stamina = academy?.stamina ?: _ui.value.stamina,
            staminaMax = academy?.staminaMax ?: _ui.value.staminaMax,
            staminaCost = academyEngine.questStaminaCost,
            gold = academy?.gold ?: _ui.value.gold
        )
    }

    /** 用当前 store 星级重算解锁链与统计（不改变领域选择）。 */
    private fun renderLocked() {
        val cleared = questStore.load()
        val domain = _ui.value.domain
        val scoped = allLevels.filter { it.domain == domain }
        _ui.value = _ui.value.copy(
            levels = scoped.map { level ->
                QuestLevelUi(
                    level = level,
                    stars = cleared[level.id] ?: 0,
                    unlocked = DomainQuest.isUnlocked(level, cleared, scoped)
                )
            },
            totalCleared = cleared.count { DomainQuest.parseLevelId(it.key)?.first == domain },
            totalStars = cleared.filterKeys { DomainQuest.parseLevelId(it)?.first == domain }.values.sum(),
            loading = false
        )
    }

    /**
     * 发起一关：先扣体力（P21），再写入 BOSS 参数与章节，战斗页消费。
     *
     * 为什么在「开始」而不是「结算」扣：体力是准入门槛，先扣才能真的限制「单次游戏时长」；
     * 中途退出也不退（否则退出重进即可无限刷）。**到期复习、专项练习、错题本不经过这里**，
     * 与设计方案 9.3「到期复习不消耗体力」一致——体力只卡「额外挑战关卡」。
     *
     * @param onReady 扣体力成功后由 UI 跳转战斗页
     */
    fun startLevel(levelId: String, onReady: () -> Unit = {}) {
        val level = allLevels.firstOrNull { it.id == levelId } ?: return
        val cleared = questStore.load()
        if (!DomainQuest.isUnlocked(level, cleared, allLevels.filter { it.domain == level.domain })) return
        if (level.cardCount == 0) return
        val cost = academyEngine.questStaminaCost
        viewModelScope.launch {
            val spend = runCatching { academyProgress.spendStamina(cost) }.getOrNull()
            if (spend == null) {
                // 体力系统异常不该挡住闯关（读不到状态就当免费），但要不沉默
                openLevel(level)
                _ui.value = _ui.value.copy(message = "体力状态读取失败，本关不扣体力")
                onReady()
                return@launch
            }
            if (!spend.ok) {
                _ui.value = _ui.value.copy(
                    stamina = spend.snapshot.stamina,
                    staminaMax = spend.snapshot.staminaMax,
                    gold = spend.snapshot.gold,
                    shortfall = StaminaShortfallUi(
                        cost = cost,
                        stamina = spend.snapshot.stamina,
                        staminaMax = spend.snapshot.staminaMax,
                        nextPointInSeconds = spend.snapshot.secondsToNextPoint,
                        gold = spend.snapshot.gold,
                        goldCost = spend.snapshot.refillGoldCost
                    )
                )
                return@launch
            }
            openLevel(level)
            _ui.value = _ui.value.copy(
                stamina = spend.snapshot.stamina,
                staminaMax = spend.snapshot.staminaMax,
                gold = spend.snapshot.gold,
                shortfall = null
            )
            onReady()
        }
    }

    /** 关闭体力不足弹窗（用户选择先去复习）。 */
    fun dismissShortfall() {
        _ui.value = _ui.value.copy(shortfall = null, message = "")
    }

    /** 以金币补 1 点体力（金币目前唯一消耗点），成功后仍需用户再点一次「出战」。 */
    fun refillStamina() = viewModelScope.launch {
        val r = runCatching { academyProgress.refillWithGold() }.getOrNull()
        if (r == null) {
            _ui.value = _ui.value.copy(message = "补体力失败，请稍后再试")
            return@launch
        }
        val pending = _ui.value.shortfall
        _ui.value = _ui.value.copy(
            stamina = r.snapshot.stamina,
            gold = r.snapshot.gold,
            message = r.message,
            // 补完仍不够就继续留在弹窗（数值刷新，用户可再补或先去复习）
            shortfall = pending?.copy(
                stamina = r.snapshot.stamina,
                gold = r.snapshot.gold,
                nextPointInSeconds = r.snapshot.secondsToNextPoint
            )?.takeIf { r.snapshot.stamina < pending.cost }
        )
    }

    /** 写入闯关配置，交给战斗页消费（与 P6 的练习配置同一通道）。 */
    private fun openLevel(level: Level) {
        practiceStore.set(
            PracticeConfigStore.Config(
                strategy = StartBattleUseCase.PickStrategy.DOMAIN_QUEST,
                domainFilter = level.domain,
                practice = false,
                limit = 5,
                source = PracticeConfigStore.Source.QUEST,
                boss = DomainQuest.bossSpec(level),
                questLevelId = level.id
            )
        )
    }
}
