package com.moyun.academy.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.DiagnosisEngine
import com.moyun.academy.core.domain.ForecastResult
import com.moyun.academy.core.domain.HabitResult
import com.moyun.academy.core.domain.LearningCurveEngine
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.GetDiagnosisUseCase
import com.moyun.academy.core.usecase.GetForecastUseCase
import com.moyun.academy.core.usecase.GetHabitUseCase
import com.moyun.academy.core.usecase.GetLearningCurveUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import javax.inject.Inject

/** 掌握度分桶（G1）。 */
data class MasteryBucket(val label: String, val count: Int)

/** 领域掌握度（G1 分列）。 */
data class DomainMastery(val domain: Domain, val avgMastery: Float, val count: Int)

data class StatsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val sessionCount: Int = 0,
    val totalAnswered: Int = 0,
    val totalCorrect: Int = 0,
    val masteryBuckets: List<MasteryBucket> = emptyList(),
    val domainMastery: List<DomainMastery> = emptyList(),
    val forecast: ForecastResult? = null,
    val diagnosis: DiagnosisEngine.DiagnosisResult? = null,
    val habit: HabitResult? = null,
    val curve: LearningCurveEngine.Result? = null,
    // 学习热力图与连续打卡
    val heatmap: com.moyun.academy.core.domain.StudyHeatmap.HeatmapResult? = null,
    val dailyGoal: Int = 20,
    val todayAnswered: Int = 0
) {
    val accuracy: Float get() = if (totalAnswered == 0) 0f else totalCorrect.toFloat() / totalAnswered
}

/**
 * 统计页 ViewModel（G 模块全保留）。
 *
 * G1 掌握度分布 + 领域掌握度、G2 学习诊断、G3 研习台账、G4 学习曲线、G5 复习负荷预测。
 * 场次/总数改从 battle_answers 聚合（原 battle_logs 已删）。
 */
@HiltViewModel
class StatsViewModel @Inject constructor(
    private val gameDao: GameDao,
    private val learningDao: LearningDao,
    private val getForecast: GetForecastUseCase,
    private val getDiagnosis: GetDiagnosisUseCase,
    private val getHabit: GetHabitUseCase,
    private val getCurve: GetLearningCurveUseCase,
    private val refresh: DataRefreshSignal,
    /** 每日目标来自设置页；旧实现写死 20，导致设置页改了也不生效。 */
    private val prefsStore: com.moyun.academy.core.data.PrefsStore
) : ViewModel() {

    private val _ui = MutableStateFlow(StatsUiState())
    val ui: StateFlow<StatsUiState> = _ui.asStateFlow()

    private var loadingJob: kotlinx.coroutines.Job? = null

    init {
        load()
        viewModelScope.launch { refresh.events.collect { load() } }
        viewModelScope.launch {
            prefsStore.prefs.collect { p -> _ui.value = _ui.value.copy(dailyGoal = p.dailyGoal) }
        }
    }

    /** 手动刷新（统计页右上角的刷新按钮）。 */
    fun refresh() = load()

    fun load() {
        loadingJob?.cancel()
        loadingJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            try {
                val result = calculate()
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                _ui.value = result
            } catch (e: android.database.SQLException) {
                _ui.value = _ui.value.copy(loading = false, error = "统计读取失败 · ${e.message}")
            }
        }
    }

    private suspend fun calculate(): StatsUiState {
        val kps = learningDao.allKps()
        val answers = gameDao.history()
        val start = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

        // G1 掌握度分桶：0–20% / 20–40% / … / 80–100%
        val buckets = listOf(
            "0–20%" to (0f..0.2f),
            "20–40%" to (0.2f..0.4f),
            "40–60%" to (0.4f..0.6f),
            "60–80%" to (0.6f..0.8f),
            "80–100%" to (0.8f..1.0001f)
        ).map { (label, range) ->
            MasteryBucket(label, kps.count { it.mastery >= range.start && it.mastery < range.endInclusive })
        }

        // G1 领域掌握度
        val domainMastery = kps.groupBy { it.domainPath.take(2) }
            .toList()
            .sortedBy { (code, _) -> Domain.from(code).ordinal }
            .filter { it.second.isNotEmpty() }
            .map { (code, list) ->
                DomainMastery(
                    domain = Domain.from(code),
                    avgMastery = list.map { it.mastery }.average().toFloat(),
                    count = list.size
                )
            }

        return StatsUiState(
            loading = false,
            sessionCount = gameDao.sessionCount(),
            totalAnswered = answers.size,
            totalCorrect = answers.count { it.correct },
            masteryBuckets = buckets,
            domainMastery = domainMastery,
            forecast = getForecast(),
            diagnosis = getDiagnosis(answers, kps),
            habit = getHabit(history = answers),
            curve = getCurve(history = answers),
            heatmap = com.moyun.academy.core.domain.StudyHeatmap.compute(answers.map { it.answeredAt }),
            dailyGoal = prefsStore.prefs.value.dailyGoal,
            todayAnswered = answers.count { it.answeredAt >= start }
        )
    }
}
