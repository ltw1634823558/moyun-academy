package com.moyun.academy.ui.result

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 结算页的结论句必须如实：练习局不写排期，错题不会自动进错题本。 */
class ResultClosingLineTest {

    @Test
    fun `练习局不说错题已进错题本`() {
        assertThat(resultClosingLine(practice = true, accuracy = 0.2f)).doesNotContain("错题本")
        assertThat(resultClosingLine(practice = true, accuracy = 0.9f)).doesNotContain("错题本")
    }

    @Test
    fun `复习局答得差时错题确实会进错题本`() {
        assertThat(resultClosingLine(practice = false, accuracy = 0.2f)).contains("错题本")
        assertThat(resultClosingLine(practice = false, accuracy = 0.8f)).doesNotContain("错题本")
    }
}
