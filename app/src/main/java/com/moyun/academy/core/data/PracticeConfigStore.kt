package com.moyun.academy.core.data

import javax.inject.Inject
import javax.inject.Singleton

/**
 * 练习/卡组的开局配置暂存（裁剪后版本）。
 *
 * 原版承载 5 种来源（弱项/题型/宿敌/闯关/卡组/检定）与检定规格；
 * 裁剪后只剩四种选卡策略 + 卡组知识点，因此结构大幅简化，仍保留「一次性消费」语义——
 * 页面 A 写入、答题页读取后立即清空，避免下次误用上一次的配置。
 */
@Singleton
class PracticeConfigStore @Inject constructor() {

    data class Config(
        val strategy: String,
        val limit: Int = 5,
        val deckKpIds: List<String> = emptyList(),
        /** 卡组的题目级成员（v10），与 deckKpIds 并存。 */
        val deckCardIds: List<String> = emptyList(),
        val practice: Boolean = true
    )

    @Volatile
    private var pending: Config? = null

    fun set(config: Config) {
        pending = config
    }

    /** 取走并清空（一次性消费）。 */
    fun consume(): Config? {
        val c = pending
        pending = null
        return c
    }

    fun peek(): Config? = pending
}
