package com.moyun.academy.core.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moyun.academy.core.domain.DomainQuest
import com.moyun.academy.core.model.Domain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P10 设备端补验（P8 遗留项）：用真实 Android Context 跑 DomainQuestStore 的
 * 「通关写星级 → 解锁下一关 → 只升不降 → 备份快照/恢复 → 清空」全链路。
 * 纯 JVM 无法实例化 SharedPreferences，故此链路只能在设备上验证。
 */
@RunWith(AndroidJUnit4::class)
class DomainQuestStoreInstrumentedTest {

    private lateinit var store: DomainQuestStore

    @Before
    fun setUp() {
        store = DomainQuestStore(ApplicationProvider.getApplicationContext())
        store.clear()
    }

    @After
    fun tearDown() { store.clear() }

    private fun testLevels() = listOf(
        DomainQuest.Level("D3-1", Domain.D3, 1, "第1关", "忘忧兽", 1, 5, 3),
        DomainQuest.Level("D3-2", Domain.D3, 2, "第2关", "迷障吏", 1, 5, 3),
        DomainQuest.Level("D3-3", Domain.D3, 3, "第3关", "错漏魇", 1, 5, 3)
    )

    @Test
    fun 首关开放其余锁定_通关首关后第二关解锁() {
        val levels = testLevels()
        assertTrue(DomainQuest.isUnlocked(levels[0], store.load(), levels))
        assertFalse(DomainQuest.isUnlocked(levels[1], store.load(), levels))

        // 模拟胜利结算写星级（BattleViewModel.settle 的实际调用）
        assertTrue(store.markCleared("D3-1", 3))
        assertEquals(3, store.bestStars("D3-1"))

        // 第 2 关因前一关通关而解锁；第 3 关仍锁定（第 2 关未通关）
        assertTrue(DomainQuest.isUnlocked(levels[1], store.load(), levels))
        assertFalse(DomainQuest.isUnlocked(levels[2], store.load(), levels))
    }

    @Test
    fun 星级只升不降且记录刷新状态正确() {
        assertTrue(store.markCleared("D3-1", 2))
        assertFalse(store.markCleared("D3-1", 1)) // 更低不覆盖
        assertEquals(2, store.bestStars("D3-1"))
        assertTrue(store.markCleared("D3-1", 3)) // 更高刷新
        assertEquals(3, store.bestStars("D3-1"))
        assertFalse(store.markCleared("D3-1", 3)) // 相同不算新纪录
        assertFalse(store.markCleared("D3-1", 0)) // 非法星级不写入
        assertFalse(store.markCleared("D3-1", 4))
    }

    @Test
    fun 备份快照与恢复完整往返() {
        store.markCleared("D3-1", 3)
        store.markCleared("D6-2", 2)
        val snapshot = store.snapshot()
        assertEquals(2, snapshot.size)
        assertTrue(snapshot.contains(DomainQuest.ClearRecord("D3-1", 3)))
        assertTrue(snapshot.contains(DomainQuest.ClearRecord("D6-2", 2)))

        store.clear()
        assertTrue(store.load().isEmpty())

        store.restore(snapshot)
        assertEquals(3, store.bestStars("D3-1"))
        assertEquals(2, store.bestStars("D6-2"))
    }

    @Test
    fun 清空进度后全部关卡重新锁定() {
        store.markCleared("D3-1", 3)
        store.clear()
        assertTrue(store.load().isEmpty())
        assertFalse(DomainQuest.isUnlocked(testLevels()[1], store.load(), testLevels()))
    }

    @Test
    fun 脏数据被读时过滤不污染进度() {
        // restore 内部按 id 合法性 + stars 范围双重过滤；BAD-ID 应被丢弃
        store.restore(listOf(
            DomainQuest.ClearRecord("D3-1", 3),
            DomainQuest.ClearRecord("BAD-ID", 3)
        ))
        val loaded = store.load()
        assertEquals(1, loaded.size)
        assertEquals(3, loaded["D3-1"])
    }
}
