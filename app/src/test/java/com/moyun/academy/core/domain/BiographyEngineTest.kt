package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * P19 知识点传记引擎单测。
 * 覆盖：未达标不外泄内容、达标全量返回、边界（恰好等于阈值）、空绑定、进度/剩余计算、
 * 不可变与可复现。
 */
class BiographyEngineTest {

    private val engine = BiographyEngine()

    private fun entry(id: String, title: String = "KP-$id") =
        KpBiography(kpId = id, title = title, statement = "能说明 $title", insight = "$title 的要点")

    @Test
    fun `好感未达阈值时不返回任何传记正文`() {
        val r = engine.evaluate(
            affinity = 90,
            threshold = 100,
            entries = listOf(entry("a"), entry("b"))
        )
        assertThat(r.thresholdMet).isFalse()
        assertThat(r.unlocked).isEmpty()
        assertThat(r.lockedCount).isEqualTo(2)
        assertThat(r.remaining).isEqualTo(10)
    }

    @Test
    fun `好感恰好等于阈值即解锁（含边界）`() {
        val r = engine.evaluate(100, 100, listOf(entry("a"), entry("b"), entry("c")))
        assertThat(r.thresholdMet).isTrue()
        assertThat(r.unlocked).hasSize(3)
        assertThat(r.lockedCount).isEqualTo(0)
        assertThat(r.remaining).isEqualTo(0)
    }

    @Test
    fun `好感超过阈值仍全量解锁且进度封顶为1`() {
        val r = engine.evaluate(500, 100, listOf(entry("a")))
        assertThat(r.unlocked).hasSize(1)
        assertThat(r.progress).isEqualTo(1f)
        assertThat(r.remaining).isEqualTo(0)
    }

    @Test
    fun `好感为零时进度为零且全部锁定`() {
        val r = engine.evaluate(0, 100, listOf(entry("a"), entry("b")))
        assertThat(r.progress).isEqualTo(0f)
        assertThat(r.lockedCount).isEqualTo(2)
        assertThat(r.unlocked).isEmpty()
    }

    @Test
    fun `名士未绑定知识点时达标也不谎报有内容`() {
        val r = engine.evaluate(200, 100, emptyList())
        assertThat(r.thresholdMet).isTrue()
        assertThat(r.unlocked).isEmpty()
        assertThat(r.lockedCount).isEqualTo(0)
    }

    @Test
    fun `未达标时即使绑定很多也只报条数不泄露内容`() {
        val entries = (1..10).map { entry("kp$it") }
        val r = engine.evaluate(99, 100, entries)
        assertThat(r.lockedCount).isEqualTo(10)
        // 关键：正文一律为空，避免「没解锁却能看到内容」
        assertThat(r.unlocked).isEmpty()
    }

    @Test
    fun `解锁后顺序与传入一致且可复现`() {
        val entries = listOf(entry("z"), entry("a"), entry("m"))
        val r1 = engine.evaluate(100, 100, entries)
        val r2 = engine.evaluate(100, 100, entries)
        assertThat(r1.unlocked.map { it.kpId }).containsExactly("z", "a", "m").inOrder()
        assertThat(r1).isEqualTo(r2)
    }

    @Test
    fun `进度按好感比阈值计算并夹在0到1之间`() {
        assertThat(engine.evaluate(50, 100, emptyList()).progress).isEqualTo(0.5f)
        assertThat(engine.evaluate(150, 100, emptyList()).progress).isEqualTo(1f)
    }

    @Test
    fun `阈值非法为零时不除零`() {
        val r = engine.evaluate(0, 0, listOf(entry("a")))
        assertThat(r.progress).isEqualTo(1f)
        assertThat(r.thresholdMet).isTrue()
    }
}