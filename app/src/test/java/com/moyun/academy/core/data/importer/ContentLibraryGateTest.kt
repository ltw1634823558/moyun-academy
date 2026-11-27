package com.moyun.academy.core.data.importer

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.CardType
import com.moyun.academy.core.model.Domain
import org.junit.Test
import java.io.File

/**
 * 全库内容质量闸门（P19-C）。
 *
 * 为什么单独写一个类：`ShippedContentTest` 里的逐包断言是靠**手写包清单**维护的，
 * 每加一个包都要手改 KP/卡片计数与领域分布。这几天连续扩量时我反复手工核对这些数字，
 * 已经出现过漏改、算错的情况。本类改成**自动发现** `assets/content` 下的全部包，
 * 因此新增内容包无需修改本文件即可被覆盖。
 *
 * 覆盖的规则都是这几轮实际踩过或手工核对过的：
 *  1. 所有 JSON 包都能通过 ContentValidator（schema + DAG 无环）
 *  2. 没有两包声明同一个 package_id（导入器按 package_id 去重，重复会导致后者被静默跳过）
 *  3. kp_id 在全库唯一
 *  4. 题面在全库唯一
 *  5. 单选题恰好 1 个正确项且 4 个选项文本互不相同
 *  6. 多选题至少 1 个正确项
 *  7. 判断题恰好 2 个选项、1 个正确项
 *  8. 匹配题 pairs 非空、左右项均不重复、且都指向真实选项
 *  9. 排序题 correct_order 是全部选项的一个完整排列
 * 10. 文本类（填空/代码填空/代码输出/情景/代码实现）必须有非空参考答案，
 *     且每个可接受写法归一化后都不能为空（空串会让该题永远判错）
 * 11. 每个包至少有一个根节点（无前置），保证导入后立刻有点可练
 */
class ContentLibraryGateTest {

    private val validator = ContentValidator()

    /** 直接从 assets 目录发现全部内容包 —— 新增包无需改这个测试。 */
    private fun discoverPackages(): List<File> {
        val dir = listOf(
            File("src/main/assets/content"),
            File("app/src/main/assets/content")
        ).firstOrNull { it.isDirectory }
            ?: error("找不到 assets/content 目录（当前目录 ${File(".").absolutePath}）")
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }!!.sortedBy { it.name }
    }

    private val packages by lazy {
        discoverPackages().map { file ->
            val raw = file.readText()
            val result = validator.validate(raw)
            check(result is ContentValidator.ValidationResult.Ok) {
                "内容包 ${file.name} 校验失败：${(result as ContentValidator.ValidationResult.Error).reason}"
            }
            file.name to (result as ContentValidator.ValidationResult.Ok).pkg
        }
    }

    /** 全库卡片 = 新增 KP 自带卡 + 补卡（P27 起补卡也必须进质量闸门视野）。 */
    private fun allCards(pkg: ContentValidator.ValidatedPackage): List<com.moyun.academy.core.model.Card> =
        pkg.cards + pkg.supplementCards

    @Test
    fun `所有内容包都能通过校验且数量大于零`() {
        assertThat(packages).isNotEmpty()
        // 打印规模，便于人工核对扩量进度
        val kpTotal = packages.sumOf { it.second.kps.size }
        val cardTotal = packages.sumOf { allCards(it.second).size }
        println("内容库规模：${packages.size} 包 / $kpTotal KP / $cardTotal 卡")
        assertThat(kpTotal).isGreaterThan(0)
        assertThat(cardTotal).isGreaterThan(0)
    }

    @Test
    fun `没有重复的 package_id`() {
        // 导入器按 package_id 判断「已导入则跳过」，重复会让其中一个静默不生效
        val ids = packages.map { it.second.packageId }
        assertThat(ids).containsNoDuplicates()
    }

    @Test
    fun `kp_id 在全库唯一`() {
        val all = packages.flatMap { it.second.kps }.map { it.kpId }
        assertThat(all).containsNoDuplicates()
    }

    @Test
    fun `题面在全库唯一`() {
        val questions = packages.flatMap { allCards(it.second) }.map { it.question }
        assertThat(questions).containsNoDuplicates()
    }

    @Test
    fun `每个包至少有一个根节点`() {
        packages.forEach { (name, pkg) ->
            // 补卡包（P27）不定义 KP，不适用「导入后有点可练」的根节点规则
            if (pkg.kps.isEmpty()) return@forEach
            val roots = pkg.kps.filter { pkg.prereqMap[it.kpId].orEmpty().isEmpty() }
            assertThat(roots).isNotEmpty()
            // 顺带确认没有悬空前置（校验器已查，这里再兜一次，失败时能直接看到包名）
            val known = pkg.kps.map { it.kpId }.toSet()
            pkg.prereqMap.forEach { (kp, pres) ->
                pres.forEach { p ->
                    check(p in known) { "$name 的 $kp 引用了不存在的前置 $p" }
                }
            }
        }
    }

    @Test
    fun `选择题与判断题的选项结构合法`() {
        packages.forEach { (name, pkg) ->
            allCards(pkg).forEach { card ->
                when (card.type) {
                    CardType.SINGLE_CHOICE -> {
                        check(card.options.size == 4) { "$name ${card.cardId} 单选应有 4 个选项" }
                        check(card.correctOptionIndexes.size == 1) { "$name ${card.cardId} 单选应恰好 1 个正确项" }
                        check(card.options.toSet().size == 4) { "$name ${card.cardId} 单选选项文本重复" }
                    }
                    CardType.MULTIPLE_CHOICE -> {
                        check(card.options.size >= 2) { "$name ${card.cardId} 多选选项过少" }
                        check(card.correctOptionIndexes.isNotEmpty()) { "$name ${card.cardId} 多选至少 1 个正确项" }
                        check(card.options.toSet().size == card.options.size) { "$name ${card.cardId} 多选选项文本重复" }
                    }
                    CardType.TRUE_FALSE -> {
                        check(card.options.size == 2) { "$name ${card.cardId} 判断题应有 2 个选项" }
                        check(card.correctOptionIndexes.size == 1) { "$name ${card.cardId} 判断题应恰好 1 个正确项" }
                    }
                    else -> Unit
                }
            }
        }
    }

    @Test
    fun `匹配题左右项均唯一且指向真实选项`() {
        // 这个检查此前只对 d3-pairs-v1 单独做过，其余含匹配题的包没有覆盖
        var checked = 0
        packages.forEach { (name, pkg) ->
            allCards(pkg).filter { it.type == CardType.MATCHING }.forEach { card ->
                checked++
                check(card.matchPairs.isNotEmpty()) { "$name ${card.cardId} 匹配题缺少 pairs" }
                val lefts = card.matchPairs.map { it[0] }
                val rights = card.matchPairs.map { it[1] }
                check(lefts.toSet().size == lefts.size) { "$name ${card.cardId} 左项被重复配对" }
                check(rights.toSet().size == rights.size) { "$name ${card.cardId} 右项被重复配对" }
                (lefts + rights).forEach { idx ->
                    check(idx in card.options.indices) { "$name ${card.cardId} 配对下标 $idx 越界" }
                }
            }
        }
        assertThat(checked).isGreaterThan(0)
    }

    @Test
    fun `排序题正确答案是全部选项的一个完整排列`() {
        // 同上：此前只有 d3-pairs-v1 检查过，d2-order / d6-order 等没有
        var checked = 0
        packages.forEach { (name, pkg) ->
            allCards(pkg).filter { it.type == CardType.ORDERING }.forEach { card ->
                checked++
                check(card.correctOrder.size == card.options.size) {
                    "$name ${card.cardId} 排序答案长度与选项数不一致"
                }
                check(card.correctOrder.toSet() == card.options.indices.toSet()) {
                    "$name ${card.cardId} 排序答案不是全部选项的排列"
                }
            }
        }
        assertThat(checked).isGreaterThan(0)
    }

    @Test
    fun `文本类题目的参考答案归一化后都不为空`() {
        // 关键陷阱：normalizeText 会剥掉全部标点，`===` 这类纯符号答案会变成空串，
        // 而判分要求 normalized.isNotEmpty()，于是该题永远判错。
        var checked = 0
        packages.forEach { (name, pkg) ->
            allCards(pkg).filter { com.moyun.academy.core.domain.AnswerEvaluator.storesAnswerAsText(it.type) }
                .forEach { card ->
                    checked++
                    val reference = card.options.firstOrNull().orEmpty()
                    check(reference.isNotBlank()) { "$name ${card.cardId} 文本题参考答案为空" }
                    reference.split("/", "、").forEach { accepted ->
                        val n = com.moyun.academy.core.domain.AnswerEvaluator.normalizeText(accepted)
                        check(n.isNotEmpty()) {
                            "$name ${card.cardId} 的参考写法「$accepted」归一化后为空，会导致该题永远判错"
                        }
                    }
                }
        }
        assertThat(checked).isGreaterThan(0)
    }

    @Test
    fun `领域分布与题型分布可打印核对`() {
        val kps = packages.flatMap { it.second.kps }
        val cards = packages.flatMap { allCards(it.second) }
        Domain.entries.forEach { d ->
            val kpCount = kps.count { it.domain == d }
            val cardCount = cards.count { c -> kps.any { it.kpId == c.kpId && it.domain == d } }
            if (kpCount > 0) println("领域 ${d.code}: $kpCount KP / $cardCount 卡")
        }
        CardType.entries.forEach { t ->
            val n = cards.count { it.type == t }
            if (n > 0) println("题型 ${t.name}: $n")
        }
        assertThat(kps).isNotEmpty()
    }

    @Test
    fun `补卡只引用已定义的知识点`() {
        // 补卡包不定义 KP 元数据，目标 KP 必须由某个包的 knowledge_points 定义，
        // 否则导入器会因找不到 KP 行拒绝整包（半导入比不导入更糟）。
        val defined = packages.flatMap { it.second.kps }.map { it.kpId }.toSet()
        var suppCount = 0
        packages.forEach { (name, pkg) ->
            pkg.supplementCards.forEach { card ->
                suppCount++
                check(card.kpId in defined) { "$name 的补卡 ${card.cardId} 指向未定义的 KP ${card.kpId}" }
            }
        }
        println("补卡总数：$suppCount")
        assertThat(suppCount).isGreaterThan(0)
    }

    @Test
    fun `每个知识点至少有两张已发布卡`() {
        // P27 核心不变量：检定（2~3 题）要求 KP 至少 2 张卡。
        // 少于 2 张的知识点在图鉴里只能显示「凑不出 2 道检定题」，等于检定系统对它不存在。
        val counts = mutableMapOf<String, Int>()
        packages.forEach { (_, pkg) ->
            allCards(pkg).forEach { counts[it.kpId] = (counts[it.kpId] ?: 0) + 1 }
        }
        val thin = counts.filterValues { it < 2 }.keys.sorted()
        check(thin.isEmpty()) {
            "以下知识点不足 2 张卡，检定不可用：${thin.take(20).joinToString()}（共 ${thin.size} 个）"
        }
        println("全库 KP：${counts.size}，全部 ≥2 张卡")
    }

    @Test
    fun `每个知识点至少有三张已发布卡`() {
        // P43 核心不变量：检定 3 题局（ExamPlanner.limit=3）要求 KP 至少 3 张卡。
        // 只有 2 张时检定退化为 2 题局——本闸门防止内容回退（P27「≥2 张」的升级版）。
        val counts = mutableMapOf<String, Int>()
        packages.forEach { (_, pkg) ->
            allCards(pkg).forEach { counts[it.kpId] = (counts[it.kpId] ?: 0) + 1 }
        }
        val thin = counts.filterValues { it < 3 }.keys.sorted()
        check(thin.isEmpty()) {
            "以下知识点不足 3 张卡，检定只能出 2 题局：${thin.take(20).joinToString()}（共 ${thin.size} 个）"
        }
        println("全库 KP：${counts.size}，全部 ≥3 张卡（检定 3 题局可用）")
    }
}
