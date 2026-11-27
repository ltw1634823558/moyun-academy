package com.moyun.academy.ui.practice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.PracticeConfigStore
import com.moyun.academy.core.data.toKp
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.StartBattleUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 专项练习配置页状态（P6）。 */
data class PracticeUiState(
    val strategy: StartBattleUseCase.PickStrategy = StartBattleUseCase.PickStrategy.WEAK_KP,
    val domain: Domain? = null,
    /** 实际有知识点的领域（P19-K）：UI 据此渲染「范围」筛选，不再硬编码 D3/D6。 */
    val availableDomains: List<Domain> = emptyList(),
    val type: CardType? = null,
    val limit: Int = 5
) {
    /** 题型专练必须选了题型才算就绪。 */
    val ready: Boolean get() = strategy != StartBattleUseCase.PickStrategy.BY_TYPE || type != null
    val readyHint: String get() = if (ready) "" else "请先选择要专练的题型"
}

@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val practiceStore: PracticeConfigStore,
    private val learningDao: com.moyun.academy.core.data.room.dao.LearningDao
) : ViewModel() {

    private val _ui = MutableStateFlow(
        // P14：诊断页一键专练会先写好 pending 配置，练习页进来时预填（用户仍可改）
        practiceStore.pending?.let { c ->
            PracticeUiState(
                strategy = c.strategy,
                domain = c.domainFilter,
                type = c.typeFilter,
                limit = c.limit
            )
        } ?: PracticeUiState()
    )
    val ui: StateFlow<PracticeUiState> = _ui.asStateFlow()

    init {
        // 从真实内容反推可用领域：新增领域（如 D2）无需改 UI 即自动出现
        viewModelScope.launch {
            val domains = runCatching {
                com.moyun.academy.core.domain.DomainGrouping.presentDomains(
                    learningDao.allKps().map { it.toKp() }
                )
            }.getOrDefault(emptyList())
            _ui.value = _ui.value.copy(availableDomains = domains)
        }
    }

    fun setStrategy(s: StartBattleUseCase.PickStrategy) { _ui.value = _ui.value.copy(strategy = s) }
    fun setDomain(d: Domain?) { _ui.value = _ui.value.copy(domain = d) }
    fun setType(t: CardType?) { _ui.value = _ui.value.copy(type = t) }
    fun setLimit(n: Int) { _ui.value = _ui.value.copy(limit = n) }

    /** 把配置写入 PracticeConfigStore；返回是否就绪。 */
    fun start(): Boolean {
        val ui = _ui.value
        if (!ui.ready) return false
        practiceStore.set(
            PracticeConfigStore.Config(
                strategy = ui.strategy,
                domainFilter = ui.domain,
                typeFilter = if (ui.strategy == StartBattleUseCase.PickStrategy.BY_TYPE) ui.type else null,
                practice = true,
                limit = ui.limit,
                source = PracticeConfigStore.Source.PRACTICE
            )
        )
        return true
    }
}
