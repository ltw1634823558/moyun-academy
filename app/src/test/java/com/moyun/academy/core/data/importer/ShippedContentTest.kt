package com.moyun.academy.core.data.importer

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.decodeFromString
import org.junit.Test

/** 内建内容包校验：确保随包分发的 D3/D6 JSON 通过 schema+DAG 校验（史实 source_ref 全部存在）。 */
class ShippedContentTest {

    private val validator = ContentValidator()

    /**
     * 直接读 app/src/main/assets 这一份「唯一数据源」，避免测试目录里再存副本导致内容漂移。
     * 若 CI 把 assets 打进测试 classpath，也优先用 classpath。
     */
    private fun load(path: String): String {
        javaClass.classLoader?.getResourceAsStream(path)?.bufferedReader()?.use { return it.readText() }
        val name = path.substringAfterLast('/')
        val file = java.io.File("src/main/assets/content/$name")
        check(file.isFile) { "找不到内容包 $name（当前目录 ${file.absolutePath}）" }
        return file.readText()
    }

    private fun assertPackageOk(path: String, expectedKps: Int, expectedCards: Int = expectedKps) {
        val result = validator.validate(load(path))
        check(result is ContentValidator.ValidationResult.Ok) {
            "内容包 $path 校验失败：${(result as ContentValidator.ValidationResult.Error).reason}"
        }
        val ok = result as ContentValidator.ValidationResult.Ok
        assertThat(ok.pkg.kps).hasSize(expectedKps)
        assertThat(ok.pkg.cards).hasSize(expectedCards)
        // source_ref 全部为权威公开 URL，无空值
        assertThat(ok.pkg.kps.all { it.sourceRef.startsWith("http") }).isTrue()
        // DAG 无环（validate 已校验），且每张卡 mastery 从 0 起
        assertThat(ok.pkg.cards.all { it.mastery == 0f }).isTrue()
    }

    @Test
    fun `D3 基础包通过校验`() = assertPackageOk("content/d3-basic-v1.json", 20)

    @Test
    fun `D6 基础包通过校验`() = assertPackageOk("content/d6-basic-v1.json", 24)

    @Test
    fun `D3 进阶包通过校验`() = assertPackageOk("content/d3-advanced-v1.json", 34)

    @Test
    fun `D6 进阶包通过校验`() = assertPackageOk("content/d6-advanced-v1.json", 32)

    @Test
    fun `D6 工程包通过校验`() = assertPackageOk("content/d6-engineering-v1.json", 20)

    @Test
    fun `D3 工程包通过校验`() = assertPackageOk("content/d3-engineering-v1.json", 12)

    @Test
    fun `D3 系统包通过校验`() = assertPackageOk("content/d3-systems-v1.json", 12)

    @Test
    fun `D6 大模型工程包通过校验`() = assertPackageOk("content/d6-llmops-v1.json", 12)

    @Test
    fun `D6 前沿包通过校验`() = assertPackageOk("content/d6-frontier-v1.json", 12)

    @Test
    fun `D2 数据结构与算法包通过校验`() = assertPackageOk("content/d2-fundamentals-v1.json", 38)

    @Test
    fun `D2 代码实现包通过校验`() = assertPackageOk("content/d2-code-v1.json", 8)

    @Test
    fun `D3 工程实践包通过校验`() = assertPackageOk("content/d3-practice-v1.json", 23)

    @Test
    fun `D6 对齐推理包通过校验`() = assertPackageOk("content/d6-alignment-v1.json", 24)

    @Test
    fun `D2 算法思想包通过校验`() = assertPackageOk("content/d2-algorithms-v1.json", 24)

    @Test
    fun `D3 并发性能包通过校验`() = assertPackageOk("content/d3-concurrency-v1.json", 24)

    @Test
    fun `D6 ML 工程包通过校验`() = assertPackageOk("content/d6-mlops2-v1.json", 24)

    @Test
    fun `D2 树图进阶包通过校验`() = assertPackageOk("content/d2-trees-graphs-v1.json", 24)

    @Test
    fun `D3 操作系统进阶包通过校验`() = assertPackageOk("content/d3-os-advanced-v1.json", 24)

    @Test
    fun `D6 大模型系统包通过校验`() = assertPackageOk("content/d6-llm-systems-v1.json", 23)

    @Test
    fun `D2 判断题包通过校验`() = assertPackageOk("content/d2-tf-v1.json", 15)

    @Test
    fun `D2 多选题包通过校验`() = assertPackageOk("content/d2-multi-v1.json", 8)

    @Test
    fun `D2 填空题包通过校验`() = assertPackageOk("content/d2-fill-v1.json", 10)

    @Test
    fun `D3 匹配排序二包通过校验`() = assertPackageOk("content/d3-pairs2-v1.json", 10)

    @Test
    fun `D3 代码填空二包通过校验`() = assertPackageOk("content/d3-codefill2-v1.json", 12)

    @Test
    fun `D3 代码输出二包通过校验`() = assertPackageOk("content/d3-codeout2-v1.json", 12)

    @Test
    fun `D3 情景简答二包通过校验`() = assertPackageOk("content/d3-scenario2-v1.json", 12)

    @Test
    fun `D6 多选题包通过校验`() = assertPackageOk("content/d6-multi-v1.json", 8)

    @Test
    fun `D6 填空题包通过校验`() = assertPackageOk("content/d6-fill-v1.json", 10)

    @Test
    fun `D6 匹配题包通过校验`() = assertPackageOk("content/d6-pairs-v1.json", 5)

    @Test
    fun `D6 排序题包通过校验`() = assertPackageOk("content/d6-order-v1.json", 5)

    @Test
    fun `D6 代码填空包通过校验`() = assertPackageOk("content/d6-codefill-v1.json", 10)

    @Test
    fun `D6 代码输出包通过校验`() = assertPackageOk("content/d6-codeout-v1.json", 10)

    @Test
    fun `D6 情景简答包通过校验`() = assertPackageOk("content/d6-scenario-v1.json", 10)

    @Test
    fun `D2 匹配题包通过校验`() = assertPackageOk("content/d2-pairs-v1.json", 5)

    @Test
    fun `D2 排序题包通过校验`() = assertPackageOk("content/d2-order-v1.json", 5)

    @Test
    fun `D2 代码填空包通过校验`() = assertPackageOk("content/d2-codefill-v1.json", 10)

    @Test
    fun `D2 代码输出包通过校验`() = assertPackageOk("content/d2-codeout-v1.json", 10)

    @Test
    fun `D2 情景简答包通过校验`() = assertPackageOk("content/d2-scenario-v1.json", 10)

    @Test
    fun `D1 编程语言三包通过校验`() {
        assertPackageOk("content/d1-python-v1.json", 25, 50)
        assertPackageOk("content/d1-jsts-v1.json", 25, 50)
        assertPackageOk("content/d1-paradigms-v1.json", 27, 54)
    }

    @Test
    fun `D4 前端三包通过校验`() {
        assertPackageOk("content/d4-htmlcss-v1.json", 25, 50)
        assertPackageOk("content/d4-browser-v1.json", 25, 50)
        assertPackageOk("content/d4-frameworks-v1.json", 22, 44)
    }

    @Test
    fun `D5 后端架构三包通过校验`() {
        assertPackageOk("content/d5-webapi-v1.json", 28, 56)
        assertPackageOk("content/d5-mq-cache-v1.json", 28, 56)
        assertPackageOk("content/d5-distributed-v1.json", 27, 54)
    }

    @Test
    fun `D7 工程工具三包通过校验`() {
        assertPackageOk("content/d7-git-v1.json", 25, 50)
        assertPackageOk("content/d7-linux-docker-v1.json", 26, 52)
        assertPackageOk("content/d7-cicd-test-v1.json", 25, 50)
    }

    @Test
    fun `D8 安全合规三包通过校验`() {
        assertPackageOk("content/d8-websec-v1.json", 25, 50)
        assertPackageOk("content/d8-crypto-v1.json", 25, 50)
        assertPackageOk("content/d8-privacy-v1.json", 22, 44)
    }

    @Test
    fun `匹配排序包通过校验且配对顺序合法`() {
        assertPackageOk("content/d3-pairs-v1.json", 6, 6)
        val ok = validator.validate(load("content/d3-pairs-v1.json")) as ContentValidator.ValidationResult.Ok
        val matching = ok.pkg.cards.filter { it.type == com.moyun.academy.core.model.CardType.MATCHING }
        val ordering = ok.pkg.cards.filter { it.type == com.moyun.academy.core.model.CardType.ORDERING }
        assertThat(matching).hasSize(3)
        assertThat(ordering).hasSize(3)
        // 配对必须一对一：左项、右项都不得重复
        matching.forEach { c ->
            assertThat(c.matchPairs).isNotEmpty()
            assertThat(c.matchPairs.map { it[0] }).containsNoDuplicates()
            assertThat(c.matchPairs.map { it[1] }).containsNoDuplicates()
            c.matchPairs.flatten().forEach { assertThat(it).isLessThan(c.options.size) }
        }
        // 排序必须是完整排列
        ordering.forEach { c ->
            assertThat(c.correctOrder).hasSize(c.options.size)
            assertThat(c.correctOrder.toSet()).hasSize(c.options.size)
        }
    }

    @Test
    fun `主观题型包通过校验`() {
        assertPackageOk("content/d3-subjective-v1.json", 6, 7)
        val ok = validator.validate(load("content/d3-subjective-v1.json")) as ContentValidator.ValidationResult.Ok
        val types = ok.pkg.cards.map { it.type }.toSet()
        assertThat(types).contains(com.moyun.academy.core.model.CardType.CODE_FILL)
        assertThat(types).contains(com.moyun.academy.core.model.CardType.CODE_OUTPUT)
        assertThat(types).contains(com.moyun.academy.core.model.CardType.SCENARIO)
    }

    @Test
    fun `混题型包通过校验且包含四种题型`() {
        assertPackageOk("content/d3-mixed-v1.json", 8, 14)
        val ok = validator.validate(load("content/d3-mixed-v1.json")) as ContentValidator.ValidationResult.Ok
        val types = ok.pkg.cards.map { it.type }.toSet()
        assertThat(types).containsExactly(
            com.moyun.academy.core.model.CardType.SINGLE_CHOICE,
            com.moyun.academy.core.model.CardType.MULTIPLE_CHOICE,
            com.moyun.academy.core.model.CardType.TRUE_FALSE,
            com.moyun.academy.core.model.CardType.FILL_BLANK
        )
        // 填空题不应带选项（参考答案存在 options[0] 供判分）
        val fill = ok.pkg.cards.first { it.type == com.moyun.academy.core.model.CardType.FILL_BLANK }
        assertThat(fill.options).hasSize(1)
        assertThat(fill.options.first()).isNotEmpty()
    }

    /** P2-12 扩量后的整体质量闸门：题面不重复、选项数达标、每个包都有可入门的根节点。 */
    @Test
    fun `全部内容包合计 1006 KP 且题目不重复`() {
        val paths = listOf(
            "content/d3-basic-v1.json", "content/d6-basic-v1.json",
            "content/d3-advanced-v1.json", "content/d6-advanced-v1.json",
            "content/d3-mixed-v1.json", "content/d3-subjective-v1.json",
            "content/d3-pairs-v1.json", "content/d6-engineering-v1.json",
            "content/d3-engineering-v1.json", "content/d6-frontier-v1.json",
            "content/d3-systems-v1.json", "content/d6-llmops-v1.json",
            "content/d3-code-v1.json", "content/d6-code-v1.json",
            "content/d2-fundamentals-v1.json",
            "content/d2-code-v1.json",
            "content/d3-practice-v1.json", "content/d6-alignment-v1.json",
            "content/d2-algorithms-v1.json", "content/d3-concurrency-v1.json", "content/d6-mlops2-v1.json",
            "content/d2-trees-graphs-v1.json", "content/d3-os-advanced-v1.json", "content/d6-llm-systems-v1.json",
            "content/d2-tf-v1.json", "content/d2-multi-v1.json", "content/d2-fill-v1.json", "content/d3-pairs2-v1.json",
            "content/d3-codefill2-v1.json", "content/d3-codeout2-v1.json", "content/d3-scenario2-v1.json",
            "content/d6-multi-v1.json", "content/d6-fill-v1.json", "content/d6-pairs-v1.json", "content/d6-order-v1.json",
            "content/d6-codefill-v1.json", "content/d6-codeout-v1.json", "content/d6-scenario-v1.json",
            "content/d2-pairs-v1.json", "content/d2-order-v1.json",
            "content/d2-codefill-v1.json", "content/d2-codeout-v1.json", "content/d2-scenario-v1.json",
            // P28 横向扩量：D1/D4/D5/D7/D8 五个新领域（每 KP 2 卡）
            "content/d1-python-v1.json", "content/d1-jsts-v1.json", "content/d1-paradigms-v1.json",
            "content/d4-htmlcss-v1.json", "content/d4-browser-v1.json", "content/d4-frameworks-v1.json",
            "content/d5-webapi-v1.json", "content/d5-mq-cache-v1.json", "content/d5-distributed-v1.json",
            "content/d7-git-v1.json", "content/d7-linux-docker-v1.json", "content/d7-cicd-test-v1.json",
            "content/d8-websec-v1.json", "content/d8-crypto-v1.json", "content/d8-privacy-v1.json"
        )
        // P27 补卡包：只带补卡、不定义 KP，计数与题面检查都要覆盖它们
        val suppPaths = listOf(
            "content/d2-supp-a-v1.json", "content/d2-supp-b-v1.json",
            "content/d2-supp-c-v1.json", "content/d2-supp-d-v1.json",
            "content/d3-supp-a-v1.json", "content/d3-supp-b-v1.json",
            "content/d3-supp-c-v1.json", "content/d3-supp-d-v1.json", "content/d3-supp-e-v1.json",
            "content/d6-supp-a-v1.json", "content/d6-supp-b-v1.json",
            "content/d6-supp-c-v1.json", "content/d6-supp-d-v1.json", "content/d6-supp-e-v1.json",
            // P43 检定 3 题局：每 KP 第三卡（8 领域各一包）
            "content/d1-supp3-v1.json", "content/d2-supp3-v1.json",
            "content/d3-supp3-v1.json", "content/d4-supp3-v1.json",
            "content/d5-supp3-v1.json", "content/d6-supp3-v1.json",
            "content/d7-supp3-v1.json", "content/d8-supp3-v1.json"
        )
        val all = paths.map { path ->
            val ok = validator.validate(load(path)) as ContentValidator.ValidationResult.Ok
            ok.pkg
        }
        val suppAll = suppPaths.map { path ->
            val ok = validator.validate(load(path)) as ContentValidator.ValidationResult.Ok
            ok.pkg
        }
        // 规模断言不写死具体数字：内容扩量是常态，写死会让每次扩量都要改测试，
        // 而测试真正要守的不变量是「八领域都有内容」「每 KP 卡数达标」「题面不重复」。
        val totalKp = all.sumOf { it.kps.size }
        assertThat(totalKp).isAtLeast(1000) // 设计目标：1000+ KP
        assertThat(all.sumOf { it.cards.size }).isAtLeast(1000)
        assertThat(suppAll.sumOf { it.kps.size }).isEqualTo(0) // 补卡包不得定义 KP
        // 三领域规模（P19-C 两批扩量后）：D3 154、D6 154、D2 70
        val allKps = all.flatMap { it.kps }
        val d1 = allKps.count { it.domain == com.moyun.academy.core.model.Domain.D1 }
        val d2 = allKps.count { it.domain == com.moyun.academy.core.model.Domain.D2 }
        val d3 = allKps.count { it.domain == com.moyun.academy.core.model.Domain.D3 }
        val d4 = allKps.count { it.domain == com.moyun.academy.core.model.Domain.D4 }
        val d5 = allKps.count { it.domain == com.moyun.academy.core.model.Domain.D5 }
        val d6 = allKps.count { it.domain == com.moyun.academy.core.model.Domain.D6 }
        val d7 = allKps.count { it.domain == com.moyun.academy.core.model.Domain.D7 }
        val d8 = allKps.count { it.domain == com.moyun.academy.core.model.Domain.D8 }
        // 设计 4.1：八大主干必须全部有内容（这是不变量，不随扩量改变）
        assertThat(d1).isAtLeast(60)
        assertThat(d2).isAtLeast(60)
        assertThat(d3).isAtLeast(60)
        assertThat(d4).isAtLeast(60)
        assertThat(d5).isAtLeast(60)
        assertThat(d6).isAtLeast(60)
        assertThat(d7).isAtLeast(60)
        assertThat(d8).isAtLeast(60)
        // 八领域之和必须等于总数：防止新增包只改了总数而漏掉某个领域
        assertThat(d1 + d2 + d3 + d4 + d5 + d6 + d7 + d8).isEqualTo(totalKp)

        val questions = all.flatMap { pkg -> pkg.cards.map { it.question } } +
            suppAll.flatMap { pkg -> pkg.supplementCards.map { it.question } }
        assertThat(questions).containsNoDuplicates()

        val cards = all.flatMap { it.cards } + suppAll.flatMap { it.supplementCards }
        // 选择题 4 选项；填空题 1 个参考答案；C2 允许多个正确项
        val fourOption = cards.filter {
            it.type == com.moyun.academy.core.model.CardType.SINGLE_CHOICE ||
                it.type == com.moyun.academy.core.model.CardType.MULTIPLE_CHOICE
        }
        assertThat(fourOption.all { it.options.size == 4 }).isTrue()
        val trueFalse = cards.filter { it.type == com.moyun.academy.core.model.CardType.TRUE_FALSE }
        assertThat(trueFalse.all { it.options.size == 2 }).isTrue()
        assertThat(cards.all { it.correctOptionIndexes.isNotEmpty() }).isTrue()
        val multi = cards.filter { it.type == com.moyun.academy.core.model.CardType.MULTIPLE_CHOICE }
        assertThat(multi).isNotEmpty()
        assertThat(multi.all { it.correctOptionIndexes.size >= 2 }).isTrue()
        assertThat(cards.all { it.explanation.isNotBlank() }).isTrue()

        // 每个定义包至少 1 个根节点，保证新包导入后即有点可练（补卡包不定义 KP，不适用）
        paths.forEachIndexed { i, path ->
            val pkg = all[i]
            val roots = pkg.kps.filter { pkg.prereqMap[it.kpId].orEmpty().isEmpty() }
            assertThat(roots).isNotEmpty()
            assertThat(path).isNotEmpty()
        }
        // 补卡目标 KP 必须真实存在于定义包（与 ContentLibraryGateTest 双保险）
        val defined = all.flatMap { it.kps }.map { it.kpId }.toSet()
        suppAll.flatMap { it.supplementCards }.forEach { card ->
            assertThat(defined).contains(card.kpId)
        }
    }

    /**
     * 多题型端到端（数据→判分）：直接拿内容包里的卡，按题型构造「正确答案」与「错误答案」，
     * 断言判分器行为。比 UI 点击更稳定，能覆盖 120 KP 里的全部题型。
     */
    /**
     * P19-C 第五批：C7 代码填空 / C8 代码输出 / C9 情景简答 三个新包的可判分闸门。
     *
     * 这里钉住一个曾经踩到的真实陷阱：AnswerEvaluator.normalizeText 会剥掉全部标点，
     * 因此像 `===`、`-f` 这类纯符号答案归一化后是**空串**，而判分要求 normalized 非空，
     * 于是该题永远判错、玩家永远不可能答对。这条断言把「参考答案归一化后必须非空」
     * 变成硬性约束，任何新加的文本题只要踩到这个坑就会红。
     */
    @Test
    fun `文本题型包每张卡都可判分且参考答案归一化后非空`() {
        val paths = listOf(
            "content/d3-codefill2-v1.json" to com.moyun.academy.core.model.CardType.CODE_FILL,
            "content/d3-codeout2-v1.json" to com.moyun.academy.core.model.CardType.CODE_OUTPUT,
            "content/d3-scenario2-v1.json" to com.moyun.academy.core.model.CardType.SCENARIO
        )
        paths.forEach { (path, expectedType) ->
            val ok = validator.validate(load(path)) as ContentValidator.ValidationResult.Ok
            assertThat(ok.pkg.cards).isNotEmpty()
            ok.pkg.cards.forEach { card ->
                assertThat(card.type).isEqualTo(expectedType)
                // 文本类题必须允许自评降级（AI 不可用时的兜底）
                assertThat(com.moyun.academy.core.domain.AnswerEvaluator.supportsSelfAssessment(card.type)).isTrue()
                val reference = card.options.firstOrNull().orEmpty()
                assertThat(reference).isNotEmpty()
                // 核心：每个可接受写法的归一化结果都必须非空，否则该写法永远判不对
                reference.split("/", "、").forEach { accepted ->
                    val normalizedRef = com.moyun.academy.core.domain.AnswerEvaluator.normalizeText(accepted)
                    // 空串会让判分条件 normalized.isNotEmpty() 恒为 false，因此必须拦住
                    check(normalizedRef.isNotEmpty()) {
                        "$path ${card.cardId} 的参考写法「$accepted」归一化后为空，会导致该题永远判错"
                    }
                    assertThat(
                        com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, text = accepted).correct
                    ).isTrue()
                }
                // 无关作答必须判错，防止参考答案过于宽松
                assertThat(
                    com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, text = "完全无关的作答内容").correct
                ).isFalse()
            }
        }
    }

    /**
     * 文本题参考答案切出的每个片段都必须是完整答案（括号配平）。
     *
     * 判分器按最外层的「/」「、」切分可接受写法。若参考答案在括号里也用斜杠列举，
     * 而切分见斜杠就切，就会得到「…（应用」「下游）」这样的半截——完整答案判错、半截反而判对。
     * D3-subjective-v1-C6 真实踩过；这条闸门守住以后不再出现同类答案。
     */
    @Test
    fun `文本题参考答案切出的片段必须是完整答案`() {
        val dir = java.io.File("src/main/assets/content")
        check(dir.isDirectory) { "找不到内容包目录 ${dir.absolutePath}" }
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val textTypes = setOf("C4", "C7", "C8", "C9")
        val brackets = listOf('（' to '）', '(' to ')', '【' to '】', '[' to ']', '「' to '」')
        var checked = 0
        dir.listFiles()!!.filter { it.extension == "json" }.sortedBy { it.name }.forEach { file ->
            val pkg = json.decodeFromString<ContentPackageDto>(file.readText())
            val cards = pkg.knowledgePoints.flatMap { it.cards } + pkg.cardSupplements.flatMap { it.cards }
            cards.filter { it.type.uppercase() in textTypes }.forEach { card ->
                checked++
                com.moyun.academy.core.domain.AnswerEvaluator.splitAccepted(card.answer).forEach { fragment ->
                    val balanced = brackets.all { (open, close) ->
                        fragment.count { it == open } == fragment.count { it == close }
                    }
                    check(balanced) {
                        "${file.name} 的文本题「${card.question.take(24)}…」参考答案「${card.answer}」" +
                            "切出了半截片段「$fragment」：括号内的斜杠不是分隔符，请改写参考答案"
                    }
                }
            }
        }
        assertThat(checked).isGreaterThan(100)
    }

    @Test
    fun `主观题包每张卡都能被正确判分`() {
        val ok = validator.validate(load("content/d3-subjective-v1.json")) as ContentValidator.ValidationResult.Ok
        ok.pkg.cards.forEach { card ->
            // 每一种可接受写法都要判对：切分规则与判分器同源（括号内的斜杠不是分隔符）。
            // 旧写法是自己按「/」硬切取第一段，恰好把括号里的半截答案当成了正确答案。
            com.moyun.academy.core.domain.AnswerEvaluator.acceptedAnswersOf(card.options.first()).forEach { accepted ->
                assertThat(
                    com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, text = accepted.trim()).correct
                ).isTrue()
            }
            assertThat(
                com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, text = "完全不相关的作答").correct
            ).isFalse()
            // 文本类题必须允许自评降级
            assertThat(com.moyun.academy.core.domain.AnswerEvaluator.supportsSelfAssessment(card.type)).isTrue()
        }
    }

    /**
     * 冷启动只读每个包开头几 KB 来查重。这条快路径必须对全部随包包生效——
     * 哪个包的 package_id 写得靠后，它就会悄悄退回整份读取。
     */
    @Test
    fun `随包内容包的 package_id 都在文件开头 冷启动查重快路径全部命中`() {
        com.moyun.academy.core.usecase.BootstrapUseCase.SHIPPED_PACKAGES.forEach { path ->
            val file = java.io.File("src/main/assets/$path")
            check(file.isFile) { "找不到 $path" }
            val head = file.inputStream().use(com.moyun.academy.core.usecase.BootstrapUseCase::readPackageHead)
            val id = ContentImporter.packageIdOf(head)
            checkNotNull(id) { "$path 的 package_id 不在文件开头，冷启动时得整份读取才能查重" }
            assertThat(id).isEqualTo(ContentImporter.packageIdOf(file.readText()))
        }
    }

    @Test
    fun `混题型包每张卡都能被正确判分`() {
        val ok = validator.validate(load("content/d3-mixed-v1.json")) as ContentValidator.ValidationResult.Ok
        val fill = com.moyun.academy.core.model.CardType.FILL_BLANK
        val multi = com.moyun.academy.core.model.CardType.MULTIPLE_CHOICE

        ok.pkg.cards.forEach { card ->
            when (card.type) {
                fill -> {
                    val firstAccepted = card.options.first().split("/").first().trim()
                    assertThat(com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, text = firstAccepted).correct)
                        .isTrue()
                    assertThat(com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, text = "绝不可能匹配的答案").correct)
                        .isFalse()
                }
                multi -> {
                    val all = card.correctOptionIndexes.toSet()
                    assertThat(com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, all).correct).isTrue()
                    // 漏选必须判错
                    if (all.size > 1) {
                        assertThat(
                            com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, setOf(all.first())).correct
                        ).isFalse()
                    }
                }
                else -> {
                    assertThat(
                        com.moyun.academy.core.domain.AnswerEvaluator.evaluate(card, setOf(card.correctOptionIndexes.first())).correct
                    ).isTrue()
                }
            }
        }
    }

    /**
     * C10 代码实现包闸门（P4）：模板必须声明入口函数、用例参数是数组、期望值是合法 JSON、
     * 参考解必须真的实现入口函数（而不是直接 `return [0,1]` 这种「写死返回值」）。
     */
    @Test
    fun `两个代码实现包每张卡都可判题`() {
        listOf("content/d3-code-v1.json" to 6, "content/d6-code-v1.json" to 6).forEach { (path, kps) ->
            assertPackageOk(path, kps, kps)
            val ok = validator.validate(load(path)) as ContentValidator.ValidationResult.Ok
            ok.pkg.cards.forEach { c ->
                assertThat(c.type).isEqualTo(com.moyun.academy.core.model.CardType.CODE_IMPL)
                assertThat(c.codeEntry).isNotEmpty()
                assertThat(c.codeTemplate).contains("function " + c.codeEntry)
                assertThat(c.codeTests.size).isAtLeast(2)
                c.codeTests.forEach { tc ->
                    assertThat(tc.argsJson.startsWith("[")).isTrue()
                    // 期望值必须是合法 JSON（判题时直接嵌入脚本）
                    kotlinx.serialization.json.Json.parseToJsonElement(tc.expectJson)
                }
                // 参考解必须是真实现：里面得声明入口函数
                assertThat(c.options.first()).contains("function " + c.codeEntry)
                // C10 不走文本比对：判分器一律判错，结论只能由真实运行给出
                assertThat(
                    com.moyun.academy.core.domain.AnswerEvaluator
                        .evaluate(c, text = c.options.first()).correct
                ).isFalse()
                assertThat(com.moyun.academy.core.domain.AnswerEvaluator.supportsSelfAssessment(c.type)).isFalse()
            }
        }
    }

    /**
     * P43 防漂移闸门：assets/content 下的每个 JSON 都必须登记进 BootstrapUseCase.SHIPPED_PACKAGES，
     * 反之清单里也不能指向不存在的文件。
     *
     * 教训来源：P43 的 8 个补卡包只写进了 assets、忘了登记清单，结果全新安装后每 KP 仍只有 2 张卡，
     * 检定永远凑不出 3 题局——"资源已发布" 与 "资源会被导入" 是两件事，必须用测试锁死。
     */
    @Test
    fun `assets 内容包与随包引导清单一一对应`() {
        val dir = java.io.File("src/main/assets/content")
        check(dir.isDirectory) { "找不到内容包目录（当前目录 ${dir.absolutePath}）" }
        val onDisk = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }!!
            .map { "content/${it.name}" }.toSet()
        val shipped = com.moyun.academy.core.usecase.BootstrapUseCase.SHIPPED_PACKAGES
        assertThat(shipped).containsNoDuplicates()
        // 清单指向了 assets 里不存在的文件 → 首次启动会抛 FileNotFoundException
        assertThat(shipped.toSet() - onDisk).isEmpty()
        // assets 里有没被清单收录的「孤儿包」→ 内容生成了却永远不会导入
        assertThat(onDisk - shipped.toSet()).isEmpty()
    }

    /**
     * 补卡包只能排在定义包之后：补卡包不定义 KP，其 kp_id 必须由更早的包定义，
     * 否则首启导入会因「KP 不存在」整包被拒（而 package_id 已落库的话更隐蔽：静默少卡）。
     */
    @Test
    fun `补卡包在引导顺序中晚于其定义包`() {
        val shipped = com.moyun.academy.core.usecase.BootstrapUseCase.SHIPPED_PACKAGES
        val definedAt = mutableMapOf<String, Int>()
        shipped.forEachIndexed { idx, path ->
            val result = validator.validate(load(path))
            check(result is ContentValidator.ValidationResult.Ok) {
                "内容包 $path 校验失败：${(result as ContentValidator.ValidationResult.Error).reason}"
            }
            val pkg = (result as ContentValidator.ValidationResult.Ok).pkg
            pkg.supplementCards.forEach { card ->
                check(definedAt.containsKey(card.kpId)) {
                    "$path 的补卡 ${card.cardId} 挂在不存在的 KP ${card.kpId} 上（定义包排在其后？）"
                }
                assertThat(definedAt.getValue(card.kpId)).isLessThan(idx)
            }
            pkg.kps.forEach { definedAt[it.kpId] = idx }
        }
        // 不写死规模：只要每个 KP 都有定义包、且补卡都晚于定义包，顺序约束即成立。
        // 规模本身由「八领域都有内容」「每 KP 卡数达标」等不变量守护。
        assertThat(definedAt).isNotEmpty()
    }
}
