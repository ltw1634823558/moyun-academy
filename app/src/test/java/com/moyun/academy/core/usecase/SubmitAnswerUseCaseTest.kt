package com.moyun.academy.core.usecase

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** SubmitAnswerUseCase：grade 映射（17.1）+ 引擎推进。纯 JVM。 */
class SubmitAnswerUseCaseTest {

    private val useCase = SubmitAnswerUseCase(com.moyun.academy.core.domain.BattleEngine())

    private fun answer(correct: Boolean, costMs: Long, selfReported: Boolean = false) =
        SubmitAnswerUseCase.Answer("c1", "s1", correct, costMs, selfReported)

    @Test
    fun `答对按耗时映射grade`() {
        assertThat(SubmitAnswerUseCase.gradeOf(answer(true, 1_000))).isEqualTo(5)
        assertThat(SubmitAnswerUseCase.gradeOf(answer(true, 3_000))).isEqualTo(4)
        assertThat(SubmitAnswerUseCase.gradeOf(answer(true, 8_000))).isEqualTo(4)
        assertThat(SubmitAnswerUseCase.gradeOf(answer(true, 8_001))).isEqualTo(3)
    }

    @Test
    fun `答错按自评映射grade`() {
        assertThat(SubmitAnswerUseCase.gradeOf(answer(false, 5_000, selfReported = true))).isEqualTo(2)
        assertThat(SubmitAnswerUseCase.gradeOf(answer(false, 5_000))).isEqualTo(1)
    }
}
