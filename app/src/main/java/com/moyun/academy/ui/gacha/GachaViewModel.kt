package com.moyun.academy.ui.gacha

import com.moyun.academy.core.domain.GachaRules
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.room.dao.ScholarDao
import com.moyun.academy.core.data.toGachaPool
import com.moyun.academy.core.data.StaticContent
import com.moyun.academy.core.domain.GachaEngine
import com.moyun.academy.core.domain.LeafEconomy
import com.moyun.academy.core.model.*
import com.moyun.academy.core.usecase.AchievementService
import com.moyun.academy.core.usecase.DrawUseCase
import com.moyun.academy.core.usecase.LeafEconomyUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random
import javax.inject.Inject

/** 抽卡页状态（P1-11：全卡池 + 真实货币/保底；P24：双货币 + 签到）。 */
data class GachaUiState(
    val pools: List<GachaPool> = emptyList(),
    val selectedPoolId: String = "",
    val lastResult: DrawResult? = null,
    val message: String = "",
    val token: Int = 0,
    val leaf: Int = 0,
    val pitySinceSsr: Int = 0,
    val pityNewbiePulls: Int = 0,
    val pityNewbieSsr: Boolean = false,
    val pityNewbieUr: Boolean = false,
    val ownedCount: Int = 0,
    val drawing: Boolean = false,
    /** P24：签到状态（签到是金叶子的稳定产出点，直接做在抽卡页货币条下面）。 */
    val canCheckin: Boolean = false,
    val checkedInToday: Boolean = false,
    val reviewedToday: Boolean = false,
    val checkinBlocker: String? = null,
    val checkinReward: Int = 0,
    /** P32 / 设计 20.2A：规则公示从 BalanceConfig 现算，与真实抽取同源（禁止写死数字）。 */
    val rules: GachaRules.Ui = GachaRules.from(com.moyun.academy.core.domain.BalanceConfig.Default)
)

/**
 * 抽卡 ViewModel（P1 接真实数据）：
 *  - 卡池：Room gacha_pools + pool_scholar 装配，全部开放（无锁）
 *  - 货币/保底：Room currency / pity_counter（每池独立）
 *  - 抽卡：DrawUseCase 单事务「扣费 + 记录 + 保底 + 碎片」，余额不足整笔回滚
 */
@HiltViewModel
class GachaViewModel @Inject constructor(
    private val engine: GachaEngine,
    private val drawUseCase: DrawUseCase,
    private val scholarDao: ScholarDao,
    private val achievements: AchievementService,
    private val leafEconomy: LeafEconomyUseCase,
    private val configHolder: com.moyun.academy.core.data.BalanceConfigHolder
) : ViewModel() {

    private val _ui = MutableStateFlow(GachaUiState())
    val ui: StateFlow<GachaUiState> = _ui.asStateFlow()

    private val rng = Random(System.currentTimeMillis())

    init { refresh() }

    /** 从 Room 重新读取卡池/货币/保底/拥有数。 */
    fun refresh() {
        viewModelScope.launch {
            val pools = scholarDao.observePoolsOnce()
            val scholars = scholarDao.allScholarsOnce()
            val fullPools = pools.map { p ->
                toGachaPool(p, scholarDao.poolMembers(p.id), scholars)
            }
            val cur = scholarDao.currency() ?: com.moyun.academy.core.data.room.entity.CurrencyEntity()
            val selected = fullPools.firstOrNull { it.id == _ui.value.selectedPoolId } ?: fullPools.firstOrNull()
            val pid = selected?.id ?: ""
            val pity = scholarDao.pity(pid)
            val leaf = leafEconomy.snapshot()
            _ui.value = _ui.value.copy(
                pools = fullPools,
                selectedPoolId = pid,
                token = cur.token, leaf = cur.leaf,
                pitySinceSsr = pity?.sinceSsr ?: 0,
                pityNewbiePulls = pity?.newbiePulls ?: 0,
                pityNewbieSsr = pity?.newbieGotSsr ?: false,
                pityNewbieUr = pity?.newbieGotUr ?: false,
                ownedCount = scholarDao.ownedProgressOnce().size,
                canCheckin = leaf.canCheckin,
                checkedInToday = leaf.checkedInToday,
                reviewedToday = leaf.reviewedToday,
                checkinBlocker = leaf.blocker,
                checkinReward = leaf.checkinReward,
                rules = GachaRules.from(configHolder.current)
            )
        }
    }

    fun selectPool(poolId: String) {
        viewModelScope.launch {
            val pity = scholarDao.pity(poolId)
            _ui.value = _ui.value.copy(
                selectedPoolId = poolId,
                pitySinceSsr = pity?.sinceSsr ?: 0,
                pityNewbiePulls = pity?.newbiePulls ?: 0,
                pityNewbieSsr = pity?.newbieGotSsr ?: false,
                pityNewbieUr = pity?.newbieGotUr ?: false
            )
        }
    }

    fun draw(count: Int) {
        val pool = _ui.value.pools.firstOrNull { it.id == _ui.value.selectedPoolId } ?: return
        // P24：单抽花诏令、十连金叶子（设计方案 11A.4 / 20.2A）。
        val isTen = count >= LeafEconomy.TEN
        val tokenCost = if (isTen) 0 else count * StaticContent.TOKEN_PER_DRAW
        val leafCost = LeafEconomy.tenPullCost(count)
        viewModelScope.launch {
            if (_ui.value.drawing) return@launch
            _ui.value = _ui.value.copy(drawing = true, message = "")
            val result = drawUseCase(
                DrawUseCase.Params(
                    pool = pool, count = count,
                    tokenCost = tokenCost, leafCost = leafCost, rng = rng
                )
            )
            when (result) {
                is DrawUseCase.Result.InsufficientCurrency -> {
                    _ui.value = _ui.value.copy(
                        drawing = false,
                        message = if (result.kind == DrawUseCase.CurrencyKind.LEAF)
                            "金叶子不足，十连需 $leafCost 枚（战斗结算 +1 / 每日签到 +1 / 知识点首次达 80% +1）"
                        else "花诏令不足，需 $tokenCost（完成每日任务可得）"
                    )
                }
                is DrawUseCase.Result.Success -> {
                    val draw = result.draw
                    // P2-5：抽卡也会推进「广结名士」等成就
                    val unlocked = runCatching { achievements.refresh().newlyUnlocked.map { it.title } }
                        .getOrDefault(emptyList())
                    refresh()
                    val base = "获得 ${draw.items.count { it.isNew }} 名新名士，${draw.duplicates.size} 名重复转碎片"
                    _ui.value = _ui.value.copy(
                        drawing = false,
                        lastResult = draw,
                        message = if (unlocked.isEmpty()) base
                        else "$base；达成成就：${unlocked.joinToString("、")}（已发放花诏令）"
                    )
                }
            }
        }
    }

    fun dismissMessage() { _ui.value = _ui.value.copy(message = "") }

    /**
     * P24：每日签到（金叶子稳定产出点）。
     *
     * 条件不在 ViewModel 里判——`LeafEconomyUseCase` 会用同一份规则再判一遍，
     * 界面只负责把结果翻译成人话（这里绝不能「按钮灰了就直接给叶子」）。
     */
    fun checkIn() {
        viewModelScope.launch {
            val outcome = leafEconomy.checkIn()
            refresh()
            _ui.value = _ui.value.copy(
                message = when {
                    outcome.ok -> "签到成功：金叶子 +${outcome.granted}"
                    outcome.status is LeafEconomy.Checkin.AlreadyDone -> "今日已签到，明天复习后再来"
                    else -> "今天还没复习，先完成一次复习再来签到"
                }
            )
        }
    }
}
