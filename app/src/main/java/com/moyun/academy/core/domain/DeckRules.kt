package com.moyun.academy.core.domain

import com.moyun.academy.core.model.Card
import com.moyun.academy.core.model.SrsState

/**
 * 自选卡组规则（P22，设计方案 2.2「专项突破：自选卡组」、19 节 DeckEditorScreen）。
 *
 * 纯函数，无 Android 依赖，可 JVM 单测。放在 domain 而不是塞进 ViewModel 的理由：
 * 这些规则（能建几个组、一个组能选几个知识点、开战时先出哪张卡）会被
 * 列表页 / 编辑器 / 开战用例三处共用，写在界面里必然三份实现各自漂移。
 */
object DeckRules {

    /** 上限：够用且能拦住「把整个题库塞进一个组」（那样等于没有卡组）。 */
    const val MAX_DECKS = 20
    const val MAX_KPS = 60

    /** 题目级成员上限（v10）：一次专项练最多盯这么多道题，再多就不叫专项了。 */
    const val MAX_CARDS = 60

    /** 名称长度上限：门头/列表单行显示，超了必然截断，不如在入口就拒绝。 */
    const val NAME_MAX = 16

    /** 建组/改名时的校验结果。失败带可直接展示给用户的中文原因。 */
    sealed interface NameCheck {
        data class Ok(val name: String) : NameCheck
        data class Invalid(val reason: String) : NameCheck
    }

    /**
     * 校验并规范化卡组名：去首尾空白、把连续空白压成一个空格。
     *
     * @param existingNames 现有卡组名（用于重名检查）
     * @param ignoreName    改自己名字时跳过与自身的比较
     */
    fun validateName(
        raw: String,
        existingNames: List<String> = emptyList(),
        ignoreName: String? = null
    ): NameCheck {
        val name = raw.trim().replace(Regex("\\s+"), " ")
        if (name.isEmpty()) return NameCheck.Invalid("卡组名不能为空")
        if (name.length > NAME_MAX) return NameCheck.Invalid("卡组名最多 $NAME_MAX 个字")
        val clash = existingNames.any { it != ignoreName && it.equals(name, ignoreCase = true) }
        if (clash) return NameCheck.Invalid("已有同名卡组，换一个名字")
        return NameCheck.Ok(name)
    }

    /** 选中一个知识点后的结果：要么进了集合，要么因为超上限被拒（界面要给出提示）。 */
    data class ToggleResult(val selected: Set<String>, val rejected: Boolean)

    /** 勾选/取消勾选一个知识点。超上限时不改变集合，只置 [ToggleResult.rejected]。 */
    fun toggle(selected: Set<String>, kpId: String): ToggleResult = when {
        kpId in selected -> ToggleResult(selected - kpId, false)
        selected.size >= MAX_KPS -> ToggleResult(selected, true)
        else -> ToggleResult(selected + kpId, false)
    }

    /**
     * 开战时从卡组里取卡：**到期优先**，不足则用「掌握度最低」补，
     * 再不足按 cardId 兜底，保证选卡结果稳定（同样输入必得同样顺序，便于排查与复现）。
     *
     * 到期判断用 `dueAt <= now`；从没复习过的卡 dueAt=0 天然排在到期组最前。
     *
     * @param lastAnswered 卡 → 最近一次作答时刻。卡组默认是练习局（不写排期），
     *   只按到期时间和 cardId 排的话每次都是同一批题；同组内改成「没练过的先出、
     *   最久没练的其次」，同样输入 + 同样的作答历史才得到同样顺序。
     */
    fun pickCards(
        cards: List<Card>,
        srs: Map<String, SrsState>,
        now: Long,
        limit: Int,
        lastAnswered: Map<String, Long> = emptyMap()
    ): List<Card> {
        if (limit <= 0 || cards.isEmpty()) return emptyList()
        fun dueAt(c: Card) = srs[c.cardId]?.dueAt ?: 0L
        fun lastAt(c: Card) = lastAnswered[c.cardId] ?: 0L
        val due = cards.filter { dueAt(it) <= now }
            .sortedWith(compareBy({ lastAt(it) }, { dueAt(it) }, { it.cardId }))
        val rest = cards.filterNot { dueAt(it) <= now }
            .sortedWith(compareBy({ it.mastery }, { lastAt(it) }, { dueAt(it) }, { it.cardId }))
        return (due + rest).take(limit)
    }

    /** 卡组统计，列表页每行显示一组。 */
    data class Summary(
        /** 组成员知识点数（含内容包里已不存在的，那部分单独计数） */
        val kpCount: Int,
        /** 组成员里当前内容包里还能找到的知识点数 */
        val liveKpCount: Int,
        val cardCount: Int,
        val dueCount: Int,
        /** 平均掌握度（0..1）；没有可用知识点时为 0 */
        val avgMastery: Float,
        /** 组成员中内容包里已不存在的 KP（内容包换版/删点时会遇到），界面要提示重建 */
        val missingKps: List<String>
    ) {
        /** 空组无法开战：要么没选知识点，要么选中的知识点在库里都没有卡。 */
        val startable: Boolean get() = cardCount > 0
    }

    /**
     * 汇总卡组：只依赖「组成员 + 全库卡 + SRS + 掌握度表」，所以能在用例层直接算，
     * 不需要为统计再写 SQL（统计口径一旦写进 SQL，改口径就要写迁移）。
     */
    fun summarize(
        kpIds: Collection<String>,
        cards: List<Card>,
        srs: Map<String, SrsState>,
        masteryByKp: Map<String, Float>,
        now: Long,
        /** 题目级成员（v10）：这些卡无论其 KP 是否在组里都算组成员。 */
        cardIds: Collection<String> = emptyList()
    ): Summary {
        val set = kpIds.toSet()
        val pinned = cardIds.toSet()
        // 成员卡 = 知识点展开的卡 ∪ 钉死的题（去重：钉死的题若正好落在某个成员 KP 下，只算一次）
        val inDeck = cards.filter { it.kpId in set || it.cardId in pinned }
        val present = set.filter { masteryByKp.containsKey(it) }
        val missing = (set - present.toSet()).sorted()
        val tracked = (present + inDeck.map { it.kpId }).distinct().mapNotNull(masteryByKp::get)
        val avg = if (tracked.isEmpty()) 0f else tracked.average().toFloat()
        val due = inDeck.count { (srs[it.cardId]?.dueAt ?: 0L) <= now }
        return Summary(
            kpCount = set.size,
            liveKpCount = present.size,
            cardCount = inDeck.size,
            dueCount = due,
            avgMastery = avg.coerceIn(0f, 1f),
            missingKps = missing
        )
    }
}
