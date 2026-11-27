package com.moyun.academy.core.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * CareerPath 核心逻辑测试（不依赖 Android Context）。
 */
class CareerPathTest {

    @Test
    fun `chaptersIn 过滤不存在的章`() {
        val path = CareerPath(
            id = "test",
            label = "测试路径",
            description = "",
            chapters = listOf("D1.1", "D1.2", "D9.9")
        )
        val valid = setOf("D1.1", "D1.2", "D2.1")
        val result = CareerPathRepository.chaptersIn(path, valid)
        assertThat(result).containsExactly("D1.1", "D1.2")
    }

    @Test
    fun `chaptersIn 空集合返回空`() {
        val path = CareerPath("t", "T", "", listOf("D1.1"))
        assertThat(CareerPathRepository.chaptersIn(path, emptySet())).isEmpty()
    }

    @Test
    fun `chaptersIn 保持原始顺序`() {
        val path = CareerPath("t", "T", "", listOf("D3.1", "D1.1", "D2.1"))
        val valid = setOf("D1.1", "D2.1", "D3.1")
        val result = CareerPathRepository.chaptersIn(path, valid)
        assertThat(result).containsExactly("D3.1", "D1.1", "D2.1").inOrder()
    }
}
