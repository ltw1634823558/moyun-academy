package com.moyun.academy.core.data.importer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 内容包校验器单测（P1-3 / TC-P1-01）。纯 JVM。 */
class ContentValidatorTest {

    private val validator = ContentValidator()

    private fun kpJson(id: String, prereqs: List<String> = emptyList(), vararg cards: String) = """
        {
          "kp_id": "$id", "domain_path": "D3 计算机基础", "title": "$id 知识点",
          "statement": "能说出 $id", "target_level": 3, "difficulty": 2,
          "prerequisites": [${prereqs.joinToString(",") { "\"$it\"" }}],
          "source_ref": "https://example.org/$id", "sort_order": 0,
          "cards": [${cards.joinToString(",")}]
        }
    """.trimIndent()

    private val singleChoiceCard = """
        {"type":"C1","question":"关于进程与线程，正确的是？","answer":"B",
         "explanation":"进程是资源分配单位","difficulty":2,
         "extra":{"options":[{"id":"A","text":"线程拥有独立地址空间"},{"id":"B","text":"进程是资源分配单位"}],
                  "correct_ids":["B"]}}
    """.trimIndent()

    private fun pkg(vararg kps: String) = """
        {"schema_version":1,"package_id":"test-pkg","knowledge_points":[${kps.joinToString(",")}]}
    """.trimIndent()

    @Test
    fun `正常内容包校验通过并转换领域对象`() {
        val result = validator.validate(pkg(kpJson("D3.2.4.001", cards = arrayOf(singleChoiceCard))))
        assertThat(result).isInstanceOf(ContentValidator.ValidationResult.Ok::class.java)
        val ok = result as ContentValidator.ValidationResult.Ok
        assertThat(ok.pkg.kps).hasSize(1)
        assertThat(ok.pkg.cards).hasSize(1)
        assertThat(ok.pkg.cards[0].correctOptionIndexes).containsExactly(1)
        assertThat(ok.pkg.cards[0].mastery).isEqualTo(0f)
    }

    // TC-P1-01：含环 KP 包被拒，数据库无脏数据（校验阶段即拒绝）
    @Test
    fun `TC-P1-01 含环包被拒绝`() {
        val cyc = pkg(
            kpJson("A", listOf("C")),
            kpJson("B", listOf("A")),
            kpJson("C", listOf("B"))
        )
        val result = validator.validate(cyc)
        assertThat(result).isInstanceOf(ContentValidator.ValidationResult.Error::class.java)
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("环")
    }

    @Test
    fun `前置引用未知KP被拒`() {
        val result = validator.validate(pkg(kpJson("A", listOf("GHOST"))))
        assertThat(result).isInstanceOf(ContentValidator.ValidationResult.Error::class.java)
    }

    @Test
    fun `schema版本不符被拒`() {
        val result = validator.validate("""{"schema_version":2,"package_id":"p","knowledge_points":[]}""")
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("schema_version")
    }

    @Test
    fun `单选题多个正确项被拒`() {
        val twoCorrect = """
            {"type":"C1","question":"多选当单选","answer":"A,B","explanation":"","difficulty":1,
             "extra":{"options":[{"id":"A","text":"a"},{"id":"B","text":"b"}],"correct_ids":["A","B"]}}
        """.trimIndent()
        val result = validator.validate(pkg(kpJson("D3.1.1.001", cards = arrayOf(twoCorrect))))
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("单选题")
    }

    @Test
    fun `kpId重复被拒`() {
        val result = validator.validate(pkg(kpJson("D3.1.1.001"), kpJson("D3.1.1.001")))
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("重复")
    }

    @Test
    fun `缺sourceRef产生警告但不拒绝`() {
        val noSource = """
            {"kp_id":"D3.1.1.001","domain_path":"D3 计算机基础","title":"t","statement":"s",
             "target_level":1,"difficulty":1,"prerequisites":[],"source_ref":"","cards":[]}
        """.trimIndent()
        val result = validator.validate(pkg(noSource))
        val ok = result as ContentValidator.ValidationResult.Ok
        assertThat(ok.pkg.warnings).isNotEmpty()
    }

    // ---------- C10 代码实现（P4） ----------

    private val codeCard = """
        {"type":"C10","question":"实现 add(a, b)","answer":"function add(a,b){return a+b}",
         "explanation":"逐位相加","difficulty":1,
         "extra":{"code_entry":"add","code_template":"function add(a,b){ /* TODO */ }",
                  "test_cases":[{"name":"1+2","args":[1,2],"expect":3}]}}
    """.trimIndent()

    private fun codePkg(card: String) = pkg(kpJson("D3.11.1.001", cards = arrayOf(card)))

    @Test
    fun `C10 代码题转换后带模板入口与用例`() {
        val ok = validator.validate(codePkg(codeCard)) as ContentValidator.ValidationResult.Ok
        val card = ok.pkg.cards.single()
        assertThat(card.type).isEqualTo(com.moyun.academy.core.model.CardType.CODE_IMPL)
        assertThat(card.codeEntry).isEqualTo("add")
        assertThat(card.codeTemplate).contains("function add")
        assertThat(card.codeTests).hasSize(1)
        assertThat(card.codeTests[0].argsJson).isEqualTo("[1,2]")
        assertThat(card.codeTests[0].expectJson).isEqualTo("3")
        // 参考答案存进 options[0]，供沙箱不可用时自评展示
        assertThat(card.options.first()).contains("return a+b")
    }

    @Test
    fun `C10 缺模板被拒`() {
        val bad = codeCard.replace("\"code_template\":\"function add(a,b){ /* TODO */ }\",", "")
        val result = validator.validate(codePkg(bad))
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("code_template")
    }

    @Test
    fun `C10 缺入口函数被拒`() {
        val bad = codeCard.replace("\"code_entry\":\"add\",", "")
        val result = validator.validate(codePkg(bad))
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("code_entry")
    }

    @Test
    fun `C10 无用例被拒`() {
        val bad = codeCard.replace(
            "\"test_cases\":[{\"name\":\"1+2\",\"args\":[1,2],\"expect\":3}]", "\"test_cases\":[]"
        )
        val result = validator.validate(codePkg(bad))
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("test_cases")
    }

    @Test
    fun `C10 用例参数必须是数组`() {
        val bad = codeCard.replace("\"args\":[1,2]", "\"args\":{\"a\":1}")
        val result = validator.validate(codePkg(bad))
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("args")
    }

    @Test
    fun `C10 用例缺 expect 被拒`() {
        val bad = codeCard.replace(",\"expect\":3", "")
        val result = validator.validate(codePkg(bad))
        assertThat((result as ContentValidator.ValidationResult.Error).reason).contains("expect")
    }
}
