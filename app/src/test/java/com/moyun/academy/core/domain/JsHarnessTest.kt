package com.moyun.academy.core.domain

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.model.CodeTestCase
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test

/**
 * 判题脚本生成与结果解析（P4）。
 * 纯 JVM 覆盖：真正「跑 JS」需要 WebView，只能在真机验证；这里保证脚本结构正确、
 * 回传值无论是否被二次编码都能正确还原（evaluateJavascript 的坑）。
 */
class JsHarnessTest {

    private val tests = listOf(
        CodeTestCase("基本用例", "[[2,7,11,15],9]", "[0,1]"),
        CodeTestCase("空数组", "[[]]", "null")
    )

    @Test
    fun `脚本嵌入用户代码与全部用例`() {
        val script = JsHarness.buildScript("function solve(a){return a}", "solve", tests)
        assertThat(script).contains("function solve(a){return a}")
        assertThat(script).contains("\"args\":[[2,7,11,15],9]")
        assertThat(script).contains("\"expect\":[0,1]")
        assertThat(script).contains("\"expect\":null")
        // 用例参数必须以数据形式 apply，而不是拼成表达式 eval
        assertThat(script).contains("__fn.apply(null, t.args)")
        // 无返回值必须显式转成字符串：JSON.stringify(undefined) 会返回 undefined，导致结果字段整体消失
        assertThat(script).contains("\"undefined\"")
    }

    @Test
    fun `解析被 WebView 二次编码的返回值`() {
        val inner = """{"cases":[{"name":"基本用例","passed":true,"actual":"[0,1]"},{"name":"空数组","passed":false,"actual":"[]"}]}"""
        val raw = JsonPrimitive(inner).toString()   // evaluateJavascript 返回字符串时会再编码一层
        val result = JsHarness.parse(raw)
        assertThat(result.status).isEqualTo(CodeJudgeResult.Status.OK)
        assertThat(result.total).isEqualTo(2)
        assertThat(result.passed).isEqualTo(1)
        assertThat(result.allPassed).isFalse()
        assertThat(result.summary).contains("通过 1/2")
        assertThat(result.cases[1].actual).isEqualTo("[]")
    }

    @Test
    fun `解析未编码的裸 JSON`() {
        val raw = """{"cases":[{"name":"用例 1","passed":true,"actual":"32"}]}"""
        val result = JsHarness.parse(raw)
        assertThat(result.passed).isEqualTo(1)
        assertThat(result.allPassed).isTrue()
    }

    @Test
    fun `全通过才算答对`() {
        val raw = """{"cases":[{"name":"用例 1","passed":true,"actual":"1"},{"name":"用例 2","passed":true,"actual":"2"}]}"""
        val result = JsHarness.parse(JsonPrimitive(raw).toString())
        assertThat(result.allPassed).isTrue()
        assertThat(result.summary).isEqualTo("通过 2/2 个用例")
    }

    @Test
    fun `空返回与畸形返回都归为沙箱不可用`() {
        assertThat(JsHarness.parse(null).status).isEqualTo(CodeJudgeResult.Status.UNAVAILABLE)
        assertThat(JsHarness.parse("null").status).isEqualTo(CodeJudgeResult.Status.UNAVAILABLE)
        assertThat(JsHarness.parse(JsonPrimitive("不是 JSON").toString()).status)
            .isEqualTo(CodeJudgeResult.Status.UNAVAILABLE)
        assertThat(JsHarness.parse("""{"unexpected":1}""").status)
            .isEqualTo(CodeJudgeResult.Status.UNAVAILABLE)
    }

    @Test
    fun `超时结果直接判错不可被自评绕过`() {
        val timeout = CodeJudgeResult.timeout()
        assertThat(timeout.allPassed).isFalse()
        assertThat(timeout.status).isEqualTo(CodeJudgeResult.Status.TIMEOUT)
        assertThat(timeout.summary).contains("超时")
    }

    @Test
    fun `空用例集合不算通过`() {
        assertThat(CodeJudgeResult.ok(emptyList()).allPassed).isFalse()
    }
}
