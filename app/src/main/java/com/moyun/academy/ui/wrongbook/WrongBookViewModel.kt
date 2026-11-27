package com.moyun.academy.ui.wrongbook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moyun.academy.core.data.PracticeConfigStore
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.toCard
import com.moyun.academy.core.domain.AnswerEvaluator
import com.moyun.academy.core.model.Card
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 错题本条目（P6）。 */
data class NemesisItem(
    val cardId: String,
    val question: String,
    val lapses: Int,
    val domain: com.moyun.academy.core.model.Domain,
    val typeLabel: String,
    val kpTitle: String
)

data class WrongBookUiState(val cards: List<NemesisItem> = emptyList())

@HiltViewModel
class WrongBookViewModel @Inject constructor(
    private val learningDao: LearningDao,
    private val practiceStore: PracticeConfigStore
) : ViewModel() {

    private val _ui = MutableStateFlow(WrongBookUiState())
    val ui: StateFlow<WrongBookUiState> = _ui.asStateFlow()

    private var byId: Map<String, Card> = emptyMap()

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        val kps = learningDao.allKps()
        val kpTitle = kps.associate { it.kpId to it.title }
        val cards = learningDao.nemesisCards().map { it.toCard(kps) }
        byId = cards.associateBy { it.cardId }
        _ui.value = WrongBookUiState(
            cards = cards.map { c ->
                NemesisItem(
                    cardId = c.cardId,
                    question = c.question,
                    lapses = learningDao.srs(c.cardId)?.lapses ?: 0,
                    domain = c.domain,
                    typeLabel = AnswerEvaluator.typeLabel(c.type),
                    kpTitle = kpTitle[c.kpId] ?: c.kpId
                )
            }
        )
    }

    /** 发起宿敌卡重练：走真实复习结算（practice=false），答对可修复排期。 */
    fun startNemesis(): Boolean {
        if (byId.isEmpty()) return false
        practiceStore.set(
            PracticeConfigStore.Config(
                strategy = com.moyun.academy.core.usecase.StartBattleUseCase.PickStrategy.NEMESIS,
                practice = false,
                limit = 5,
                source = PracticeConfigStore.Source.WRONG_BOOK
            )
        )
        return true
    }
}
