package com.moyun.academy.core.data

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.Domain
import com.moyun.academy.core.model.ExamSpec
import com.moyun.academy.core.usecase.StartBattleUseCase
import org.junit.Test

/**
 * 战斗「意图指纹」（P25）。
 *
 * 真机发现：从日常战斗退出后点「升级检定」，进去仍是上一场日常复习——因为恢复逻辑
 * 只看「有没有快照」，不看「这次想打什么」。指纹必须能区分入口，才能让新意图生效，
 * 同时保持「同一场战斗可以续」。
 */
class PracticeModeKeyTest {

    private fun practice() = PracticeConfigStore.Config(
        strategy = StartBattleUseCase.PickStrategy.WEAK_KP,
        source = PracticeConfigStore.Source.PRACTICE
    )

    private fun exam(kind: ExamSpec.Kind = ExamSpec.Kind.SCHOLAR_STAR, scholar: String = "s1") =
        PracticeConfigStore.Config(
            strategy = StartBattleUseCase.PickStrategy.EXAM,
            source = PracticeConfigStore.Source.EXAM,
            limit = 3,
            examKpIds = listOf("D3.1.1.001", "D3.1.2.001"),
            exam = ExamSpec(kind = kind, scholarId = scholar, title = "检定")
        )

    @Test
    fun `同参数同指纹可续打`() {
        assertThat(practice().modeKey()).isEqualTo(practice().modeKey())
    }

    @Test
    fun `不同入口指纹不同`() {
        assertThat(practice().modeKey()).isNotEqualTo(exam().modeKey())
    }

    @Test
    fun `检定目标不同指纹不同`() {
        assertThat(exam(scholar = "s1").modeKey()).isNotEqualTo(exam(scholar = "s2").modeKey())
        assertThat(exam(kind = ExamSpec.Kind.SCHOLAR_STAR).modeKey())
            .isNotEqualTo(exam(kind = ExamSpec.Kind.KP_LEVEL).modeKey())
    }

    @Test
    fun `知识点顺序不影响指纹`() {
        val a = exam().copy(examKpIds = listOf("k1", "k2"))
        val b = exam().copy(examKpIds = listOf("k2", "k1"))
        assertThat(a.modeKey()).isEqualTo(b.modeKey())
    }

    @Test
    fun `领域与题量变化会让指纹变化`() {
        val base = practice()
        assertThat(base.copy(domainFilter = Domain.D3).modeKey()).isNotEqualTo(base.modeKey())
        assertThat(base.copy(limit = 9).modeKey()).isNotEqualTo(base.modeKey())
    }
}
