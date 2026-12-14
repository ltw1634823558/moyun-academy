package com.moyun.academy.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.QuestionConfig
import com.moyun.academy.core.model.Domain
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import javax.inject.Inject

/** 领域进度（主页八领域一览）。 */
data class DomainProgress(
    val domain: Domain,
    val total: Int,
    val mastered: Int
) {
    val ratio: Float get() = if (total == 0) 0f else mastered.toFloat() / total
}

data class HomeUiState(
    val loading: Boolean = true,
    val dueCount: Int = 0,
    val totalKp: Int = 0,
    val masteredKp: Int = 0,
    val totalCards: Int = 0,
    val todayAnswered: Int = 0,
    val todayCorrect: Int = 0,
    val domains: List<DomainProgress> = emptyList()
)

/**
 * 主页 ViewModel（替代原 HomeViewModel）。
 *
 * 保留：到期卡数、八领域进度、今日作答。
 * 移除：书院等级/体力/金币、连续天数徽标、学者境界、任务/挑战卡。
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val gameDao: GameDao,
    private val refresh: DataRefreshSignal,
    private val bootstrapState: com.moyun.academy.core.data.BootstrapState
) : ViewModel() {

    private val _ui = MutableStateFlow(HomeUiState())
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    private var loadingJob: kotlinx.coroutines.Job? = null

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
        // 首启内容导入是异步的：ViewModel 可能在导入完成前就把 0/0 缓存下来了。
        // 订阅「内容已就绪」信号后再重载一次，否则首页会长期显示导入前的旧数字。
        viewModelScope.launch {
            bootstrapState.ready.collect { ready -> if (ready) load() }
        }
    }

    /** 本地自然日 00:00 的时间戳（今日作答从此刻算起）。 */
    private fun localDayStart(now: Long): Long {
        val zone = java.time.ZoneId.systemDefault()
        val date = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return date.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun load() {
        loadingJob?.cancel()
        loadingJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val kps = learningDao.allKps()
            // 与负荷预测、每日提醒同口径：学过且所属知识点已解锁的到期卡（新卡不算逾期）
            val due = runCatching {
                learningDao.reviewDueCount(now, QuestionConfig.Default.unlockMasteryThreshold)
            }.getOrDefault(0)
            val cardTotal = runCatching { learningDao.cardCount() }.getOrDefault(0)
            // 有真实作答即点亮；掌握度单独展示。
            val answered = runCatching { learningDao.answeredKpIds() }.getOrDefault(emptyList()).toSet()

            // 今日作答：本地日 00:00 起
            val dayStart = localDayStart(now)
            val today = runCatching { gameDao.answersSince(dayStart) }.getOrDefault(emptyList())

            // 八领域进度：只统计真实有内容的领域，按 Domain.ordinal 升序（与统计页同口径）。
            val domains = kps.groupBy { it.domainPath.take(2) }
                .toList()
                .sortedBy { (code, _) -> Domain.from(code).ordinal }
                .filter { it.second.isNotEmpty() }
                .map { (code, list) ->
                    DomainProgress(
                        domain = Domain.from(code),
                        total = list.size,
                        mastered = list.count {
                            it.kpId in answered || it.mastery >= com.moyun.academy.core.domain.KnowledgeGraphEngine.LIT_THRESHOLD
                        }
                    )
                }

            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            _ui.value = HomeUiState(
                loading = false,
                dueCount = due,
                totalKp = kps.size,
                masteredKp = kps.count {
                    it.kpId in answered || it.mastery >= com.moyun.academy.core.domain.KnowledgeGraphEngine.LIT_THRESHOLD
                },
                totalCards = cardTotal,
                todayAnswered = today.size,
                todayCorrect = today.count { it.correct },
                domains = domains
            )
        }
    }
}
