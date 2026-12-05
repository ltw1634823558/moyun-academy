package com.moyun.academy.ui.practice

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.domain.DiagnosisEngine
import com.moyun.academy.core.domain.DiagnosisEngine.Action
import com.moyun.academy.core.domain.DiagnosisEngine.Recommendation
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.usecase.StartSessionUseCase
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * 统计页诊断的「按此建议专练」要真的把建议带到练习页。
 * 以前这个按钮要么没反应、要么只打开一张空白表单，用户得自己照着诊断再选一遍。
 */
class PracticePresetTest {

    private fun rec(action: Action, domain: Domain? = null, type: CardType? = null) =
        Recommendation(action = action, domain = domain, type = type, reason = "")

    @Test
    fun `弱项特训建议带上薄弱领域`() {
        val p = PracticePreset.from(rec(Action.WEAK_KP, domain = Domain.D3))!!
        assertThat(p.strategyName).isEqualTo(StartSessionUseCase.PickStrategy.WEAK_KP.name)
        assertThat(p.domainName).isEqualTo(Domain.D3.name)
        assertThat(p.typeName).isNull()
        assertThat(p.limit).isEqualTo(PracticePreset.PRESET_LIMIT)
    }

    @Test
    fun `没指明领域的弱项建议按全部领域预填`() {
        val p = PracticePreset.from(rec(Action.WEAK_KP))!!
        assertThat(p.domainName).isNull()
    }

    @Test
    fun `题型专练建议带上题型 缺题型则不预填`() {
        val withType = PracticePreset.from(rec(Action.BY_TYPE, type = CardType.MATCHING))!!
        assertThat(withType.strategyName).isEqualTo(StartSessionUseCase.PickStrategy.BY_TYPE.name)
        assertThat(withType.typeName).isEqualTo(CardType.MATCHING.name)
        assertThat(withType.domainName).isNull()
        // 没有题型的「题型专练」开不了局，不如让用户自己选
        assertThat(PracticePreset.from(rec(Action.BY_TYPE))).isNull()
    }

    @Test
    fun `DAILY 不是专项练习 只打开练习页`() {
        assertThat(PracticePreset.from(rec(Action.DAILY))).isNull()
    }

    @Test
    fun `序列化后能原样还原 跨进程重建不丢`() {
        val p = PracticePreset.from(rec(Action.WEAK_KP, domain = Domain.D3))!!
        val json = Json { encodeDefaults = true }
        val text = json.encodeToString(PracticePreset.serializer(), p)
        val back = Json { ignoreUnknownKeys = true }.decodeFromString(PracticePreset.serializer(), text)
        assertThat(back).isEqualTo(p)
    }

    @Test
    fun `诊断引擎真的会给出能映射的建议`() {
        // 端到端：有薄弱领域时建议是「弱项特训 + 该领域」
        val answers = (1..4).map {
            DiagnosisEngine.AnswerFact("c$it", correct = false, domain = Domain.D3, type = CardType.SINGLE_CHOICE, answeredAt = it.toLong())
        }
        val result = DiagnosisEngine.evaluate(answers, kps = emptyList())
        val p = PracticePreset.from(result.recommendation!!)!!
        assertThat(p.strategyName).isEqualTo(StartSessionUseCase.PickStrategy.WEAK_KP.name)
        assertThat(p.domainName).isEqualTo(Domain.D3.name)
    }
}
