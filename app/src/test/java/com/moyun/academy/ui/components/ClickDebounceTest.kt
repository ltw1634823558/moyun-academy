package com.moyun.academy.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 可点卡片的点击防抖：300ms 内的重复点击不响应，隔开足够久的点击照常放行。 */
class ClickDebounceTest {

    @Test
    fun `窗口内的第二次点击被吞掉`() {
        val d = ClickDebounce()
        assertThat(d.accept(1_000L)).isTrue()
        assertThat(d.accept(1_100L)).isFalse()
        assertThat(d.accept(1_299L)).isFalse()
    }

    @Test
    fun `隔开一个窗口后恢复响应`() {
        // 窗口从「上一次放行的点击」算起
        val d = ClickDebounce()
        assertThat(d.accept(1_000L)).isTrue()
        assertThat(d.accept(1_300L)).isTrue()
        assertThat(d.accept(1_500L)).isFalse()
        assertThat(d.accept(1_600L)).isTrue()
    }

    @Test
    fun `被吞掉的点击不延长窗口`() {
        // 连点不止两下时，不能因为中间那几下一直把窗口往后推，导致想点也点不动
        val d = ClickDebounce()
        assertThat(d.accept(0L)).isTrue()
        assertThat(d.accept(100L)).isFalse()
        assertThat(d.accept(200L)).isFalse()
        assertThat(d.accept(300L)).isTrue()
    }

    @Test
    fun `时钟起点为零也能放行第一次`() {
        assertThat(ClickDebounce().accept(0L)).isTrue()
    }
}
