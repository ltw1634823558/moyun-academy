package com.moyun.academy.core.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 「本地数据已整体变更」广播（P5）。
 *
 * 为什么需要：备份恢复、清空进度这类操作会一次性改写掌握度 / 排期 / 战斗记录，
 * 而主页、统计、图鉴这些页面各自持有一次性查询的结果——恢复完停留在旧页面上，
 * 看到的还是恢复前的数字（真机验证时统计页仍显示「总战斗 0」，实际已恢复 1 场）。
 *
 * 与其让每个页面都改成 Room Flow（改动面大），不如给「整体变更」发一个信号，
 * 由页面自己决定要不要重载——保持各页现有查询逻辑，只把刷新时机补齐。
 */
@Singleton
class DataRefreshSignal @Inject constructor() {

    private val _events = MutableSharedFlow<Unit>(replay = 0, extraBufferCapacity = 8)

    val events: SharedFlow<Unit> = _events

    /** 数据被整体改写后调用；订阅方各自重新加载。 */
    fun notifyChanged() {
        _events.tryEmit(Unit)
    }
}
