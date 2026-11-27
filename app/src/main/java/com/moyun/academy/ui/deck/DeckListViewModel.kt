package com.moyun.academy.ui.deck

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.DataRefreshSignal
import com.moyun.academy.core.domain.DeckRules
import com.moyun.academy.core.usecase.DeckUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 卡组列表页状态（P22）。 */
data class DeckListUiState(
    val items: List<DeckUseCase.DeckItem> = emptyList(),
    val loading: Boolean = true,
    val message: String = "",
    /** 达到数量上限后新建按钮置灰，并给出原因（不让用户点了才知道）。 */
    val canCreate: Boolean = true,
    val maxDecks: Int = DeckRules.MAX_DECKS
)

/**
 * 卡组列表（P22）。统计（到期/平均掌握度）全量重算——卡组最多 20 个、知识点 626 个，
 * 重算成本远低于维护缓存一致性。
 */
@HiltViewModel
class DeckListViewModel @Inject constructor(
    private val decks: DeckUseCase,
    private val refreshSignal: DataRefreshSignal
) : ViewModel() {

    private val _ui = MutableStateFlow(DeckListUiState())
    val ui: StateFlow<DeckListUiState> = _ui.asStateFlow()

    init {
        refresh()
        // 战斗结算 / 备份恢复会改写 SRS 与卡组：收到信号就重载，避免停留在旧数字
        viewModelScope.launch { refreshSignal.events.collect { refresh() } }
    }

    fun refresh() = viewModelScope.launch {
        val items = runCatching { decks.list() }.getOrDefault(emptyList())
        _ui.value = _ui.value.copy(
            items = items,
            loading = false,
            canCreate = items.size < DeckRules.MAX_DECKS
        )
    }

    /** 删除：调用方负责先弹确认（覆盖式操作不可逆）。 */
    fun delete(deckId: String) = viewModelScope.launch {
        val name = _ui.value.items.firstOrNull { it.id == deckId }?.name.orEmpty()
        runCatching { decks.delete(deckId) }
            .onSuccess {
                refresh()
                _ui.value = _ui.value.copy(message = "已删除卡组「$name」")
            }
            .onFailure { _ui.value = _ui.value.copy(message = "删除失败：${it.message}") }
    }

    /** 开始战斗：[onStarted] 在配置写好后回调，由调用方跳转战斗页。 */
    fun start(deckId: String, practice: Boolean, onStarted: () -> Unit) = viewModelScope.launch {
        val r = decks.start(deckId, limit = 5, practice = practice)
        r.fold(
            { onStarted() },
            { _ui.value = _ui.value.copy(message = "无法开始：${it.message}") }
        )
    }

    fun dismiss() { _ui.value = _ui.value.copy(message = "") }
}
