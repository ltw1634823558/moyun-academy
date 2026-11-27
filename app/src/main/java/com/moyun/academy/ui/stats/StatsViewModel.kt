package com.moyun.academy.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.PracticeConfigStore
import com.moyun.academy.core.data.toKp
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.domain.DiagnosisEngine
import com.moyun.academy.core.domain.ForecastResult
import com.moyun.academy.core.domain.HabitResult
import com.moyun.academy.core.domain.LearningCurveEngine
import com.moyun.academy.core.domain.RealmResult
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.AchievementService
import com.moyun.academy.core.usecase.GetDiagnosisUseCase
import com.moyun.academy.core.usecase.GetForecastUseCase
import com.moyun.academy.core.usecase.GetHabitUseCase
import com.moyun.academy.core.usecase.GetLearningCurveUseCase
import com.moyun.academy.core.usecase.GetRealmUseCase
import com.moyun.academy.core.usecase.StartBattleUseCase
import com.moyun.academy.core.usecase.Week
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BattleRecordUi(
    val id: String, val win: Boolean, val correct: Int, val total: Int,
    val maxCombo: Int, val accuracy: Float, val endedAt: Long
)

/** 成就展示模型（P2-5）。 */
data class AchievementUi(
    val id: String, val title: String, val description: String,
    val progress: Int, val target: Int, val unlocked: Boolean, val weekly: Boolean
)

data class StatsUiState(
    val recent: List<BattleRecordUi> = emptyList(),
    val totalBattles: Int = 0,
    val totalWins: Int = 0,
    val avgAccuracy: Float = 0f,
    val masteryBuckets: List<Pair<String, Int>> = emptyList(),
    val domainMastery: List<Triple<String, Float, Int>> = emptyList(),
    val weeklyAchievements: List<AchievementUi> = emptyList(),
    val permanentAchievements: List<AchievementUi> = emptyList(),
    val unlockedCount: Int = 0,
    val realm: RealmResult? = null,   // P12：学者境界
    val forecast: ForecastResult? = null,  // P13：复习负荷预测（只读投影）
    val diagnosis: DiagnosisEngine.DiagnosisResult? = null,  // P14：学习诊断（真实逐题正确率）
    val habit: HabitResult? = null,  // P15：研习台账（真实作答聚合成的连续天数与热力图）
    val curve: LearningCurveEngine.Result? = null  // P37：按周正确率学习曲线（设计 19 ④）
)

/** 统计页（P1-14）+ 成就/周挑战（P2-5）。 */
@HiltViewModel
class StatsViewModel @Inject constructor(
    private val gameDao: GameDao,
    private val learningDao: LearningDao,
    private val achievements: AchievementService,
    private val getRealm: GetRealmUseCase,
    private val getForecast: GetForecastUseCase,
    private val getDiagnosis: GetDiagnosisUseCase,
    private val getHabit: GetHabitUseCase,
    private val getLearningCurve: GetLearningCurveUseCase,
    private val practiceStore: PracticeConfigStore,
    private val refreshSignal: com.moyun.academy.core.data.DataRefreshSignal
) : ViewModel() {
    private val _ui = MutableStateFlow(StatsUiState())
    val ui: StateFlow<StatsUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            gameDao.observeAchievements().collect { list ->
                val weekKey = Week.key(System.currentTimeMillis())
                val mapped = list.map {
                    AchievementUi(
                        id = it.id, title = it.title, description = it.description,
                        progress = it.progress, target = it.target, unlocked = it.unlocked,
                        weekly = it.id.startsWith("week_")
                    )
                }
                _ui.value = _ui.value.copy(
                    // 周挑战只展示本周（历史周记录保留在库里但不干扰阅读）
                    weeklyAchievements = mapped.filter { it.weekly && it.id.startsWith("week_${weekKey}_") },
                    permanentAchievements = mapped.filter { !it.weekly },
                    unlockedCount = mapped.count { it.unlocked }
                )
            }
        }
        refresh()
        // 备份恢复/清空进度后重算统计：否则页面还停留在恢复前的「总战斗 0」
        viewModelScope.launch {
            refreshSignal.events.collect { refresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            // 先刷新成就（进度依赖最新战斗/抽卡/掌握度数据），再算统计
            runCatching { achievements.refresh() }
            val logs = gameDao.observeBattleLogsOnce()
            val records = logs.map {
                BattleRecordUi(
                    id = it.id, win = it.result == 1, correct = it.correctCount, total = it.cardCount,
                    maxCombo = it.maxCombo,
                    accuracy = if (it.cardCount == 0) 0f else it.correctCount.toFloat() / it.cardCount,
                    endedAt = it.endedAt
                )
            }
            val kps = learningDao.allKps().map { it.toKp() }
            val buckets = listOf(
                "未学 (0)" to kps.count { it.mastery == 0f },
                "入门 (<0.4)" to kps.count { it.mastery in 0.01f..<0.4f },
                "熟练 (<0.8)" to kps.count { it.mastery in 0.4f..<0.8f },
                "点亮 (≥0.8)" to kps.count { it.mastery >= 0.8f }
            )
            // 按实际有内容的领域动态统计（规则统一在 DomainGrouping，见 P19-L）。
            // 此前硬编码 D3/D6：页面显示总计 626 KP，但拆分只有 224+235=459，两处数字自相矛盾。
            val domain = com.moyun.academy.core.domain.DomainGrouping.mapByDomain(kps) { d, dk ->
                Triple(d.label, if (dk.isEmpty()) 0f else dk.map { it.mastery }.average().toFloat(), dk.size)
            }
            _ui.value = _ui.value.copy(
                recent = records.take(20),
                totalBattles = logs.size,
                totalWins = logs.count { it.result == 1 },
                avgAccuracy = if (records.isEmpty()) 0f else records.map { it.accuracy }.average().toFloat(),
                masteryBuckets = buckets,
                domainMastery = domain,
                // P12：成就已在前面 refresh 过，此处读到的成就数为最新；境界装配失败不影响统计其余项
                realm = runCatching { getRealm() }.getOrNull(),
                // P13：SRS 排期投影；装配失败不影响统计其余项
                forecast = runCatching { getForecast() }.getOrNull(),
                // P14：逐题真实正确率诊断；装配失败不影响统计其余项
                diagnosis = runCatching { getDiagnosis() }.getOrNull(),
                // P15：真实作答聚合成的连续天数与热力图；装配失败不影响统计其余项
                habit = runCatching { getHabit() }.getOrNull(),
                // P37：按周正确率曲线；装配失败不影响统计其余项
                curve = runCatching { getLearningCurve() }.getOrNull()
            )
        }
    }

    /**
     * P14：把诊断建议预填进专项练习配置，再由调用方导航到练习页。
     * 只写内存配置（与 P6 同机制），不改任何持久化数据。
     */
    fun applyRecommendation(): Boolean {
        val rec = _ui.value.diagnosis?.recommendation ?: return false
        val strategy = when (rec.action) {
            com.moyun.academy.core.domain.DiagnosisEngine.Action.WEAK_KP ->
                StartBattleUseCase.PickStrategy.WEAK_KP
            com.moyun.academy.core.domain.DiagnosisEngine.Action.BY_TYPE ->
                StartBattleUseCase.PickStrategy.BY_TYPE
            com.moyun.academy.core.domain.DiagnosisEngine.Action.DAILY ->
                StartBattleUseCase.PickStrategy.WEAK_KP
        }
        practiceStore.set(
            PracticeConfigStore.Config(
                strategy = strategy,
                domainFilter = rec.domain,
                typeFilter = rec.type,
                practice = true,
                limit = 5,
                source = PracticeConfigStore.Source.PRACTICE
            )
        )
        return true
    }
}
