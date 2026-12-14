package com.moyun.academy.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 启动引导完成信号（P2 修复）。
 *
 * 首次启动要导入内容包，耗时可达数百毫秒；主页若在导入前刷新，会显示旧的 KP 总数
 * （真机实测：内容扩到 110 后仍显示 0/20、0/24）。这里用单向信号让页面在引导完成后自动再刷一次。
 */
@Singleton
class BootstrapState @Inject constructor() {

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _failures = MutableStateFlow<List<String>>(emptyList())
    val failures = _failures.asStateFlow()

    fun markReady(errors: List<String> = emptyList()) {
        _failures.value = errors.toList()
        _ready.value = true
    }
}
