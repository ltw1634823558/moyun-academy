package com.moyun.academy.core.domain

/**
 * P46：图谱章节的排序口径（纯 Kotlin，可单测）。
 *
 * 为什么需要它：章节编号 `D2.10` 用字符串序会排在 `D2.2` 前面——D2 有 19 章、D3 有 18 章、D6 有 31 章，
 * 全都跨两位数。此前的 `toSortedMap()` 就是字符串序，图谱里读到的顺序是
 * `D2.1 → D2.10 … D2.19 → D2.2 → …`，学习路径直接错乱。
 *
 * 口径：领域序号在前、章号数值在后；非法编号（缺段/非数字）排到最后，不抛异常。
 */
object ChapterOrdering {

    /** `D2.10` → (2, 10)；解析不出来的一律 (Int.MAX_VALUE, Int.MAX_VALUE)。 */
    fun key(chapter: String): Pair<Int, Int> {
        val parts = chapter.split('.')
        val domain = parts.getOrNull(0)?.removePrefix("D")?.toIntOrNull() ?: Int.MAX_VALUE
        val index = parts.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE
        return domain to index
    }

    /** 按 [key] 升序排列；同键时保留原始顺序（stable），保证同输入恒同输出。 */
    fun sorted(chapters: Collection<String>): List<String> =
        chapters.sortedWith(compareBy({ key(it).first }, { key(it).second }))
}
