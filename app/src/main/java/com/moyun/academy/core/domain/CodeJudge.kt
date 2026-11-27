package com.moyun.academy.core.domain

import com.moyun.academy.core.model.CodeTestCase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * C10 代码实现题的判题契约（P4）。
 *
 * 为什么要有接口：真正执行代码需要 Android WebView（沙箱），但「怎么算对、怎么汇报」
 * 是纯逻辑，必须能在 JVM 上单测。实现层只负责「把脚本跑起来、把 JSON 拿回来」。
 */
interface CodeJudge {
    /**
     * @param code 用户代码（应当声明 `entry` 指定的函数）
     * @param entry 入口函数名
     * @param tests 判题用例
     * @param timeoutMs 执行超时，超过即熔断（防止死循环卡死 UI）
     */
    suspend fun judge(
        code: String,
        entry: String,
        tests: List<CodeTestCase>,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): CodeJudgeResult

    companion object {
        /** 3 秒足够跑完几十条用例；再久就是死循环或写了个 O(n!) */
        const val DEFAULT_TIMEOUT_MS = 3_000L
    }
}

/** 单条用例的执行结果；actual/error 用于给学习者看「到底哪里不对」。 */
data class CodeCaseResult(
    val name: String,
    val passed: Boolean,
    val actual: String,
    val error: String? = null
)

/**
 * 一次判题汇总。
 * status 区分「跑完了」「超时」「沙箱不可用」：只有 UNAVAILABLE 才允许降级自评，
 * 超时属于「你的代码有问题」，直接判错，不能让人用自评绕过。
 */
data class CodeJudgeResult(
    val status: Status,
    val cases: List<CodeCaseResult> = emptyList(),
    val message: String = ""
) {
    enum class Status { OK, TIMEOUT, UNAVAILABLE }

    val total: Int get() = cases.size
    val passed: Int get() = cases.count { it.passed }
    val allPassed: Boolean get() = status == Status.OK && cases.isNotEmpty() && cases.all { it.passed }

    /** 给反馈横幅用的一句话结论。 */
    val summary: String
        get() = when (status) {
            Status.OK -> "通过 $passed/$total 个用例"
            Status.TIMEOUT -> "运行超时（超过 ${CodeJudge.DEFAULT_TIMEOUT_MS / 1000} 秒），已熔断"
            Status.UNAVAILABLE -> message.ifBlank { "判题沙箱不可用" }
        }

    companion object {
        fun ok(cases: List<CodeCaseResult>) = CodeJudgeResult(Status.OK, cases)
        fun timeout() = CodeJudgeResult(Status.TIMEOUT)
        fun unavailable(reason: String) = CodeJudgeResult(Status.UNAVAILABLE, message = reason)
    }
}

/**
 * 判题脚本的生成与解析（纯函数，可 JVM 单测）。
 *
 * 安全与正确性要点：
 * 1. **不做字符串拼接执行**：用例参数以 JSON 数组形式传入，用 `fn.apply(null, args)` 调用，
 *    避免把参考答案/参数写成表达式后被 eval 出意外副作用；
 * 2. **用户代码用 `new Function` 编译**：语法错误会在编译期抛出并归类为「语法错误」，
 *    而不是让整个判题脚本解析失败、连「错在哪」都拿不到；
 * 3. **比对用 JSON.stringify 全等**：数组、对象、数字、字符串、布尔都能比，
 *    但不会放过 `[0,1]` 与 `[1,0]` 这类顺序错误。
 */
object JsHarness {

    /** 生成一段 IIFE 脚本，其**完成值**是判题结果的 JSON 字符串。 */
    fun buildScript(code: String, entry: String, tests: List<CodeTestCase>): String {
        val casesJson = buildJsonArray {
            tests.forEach { t ->
                add(
                    buildJsonObject {
                        put("name", JsonPrimitive(t.name))
                        // argsJson/expectJson 已在导入期校验为合法 JSON；这里原样嵌入
                        put("args", Json.parseToJsonElement(t.argsJson.ifBlank { "[]" }))
                        put("expect", Json.parseToJsonElement(t.expectJson.ifBlank { "null" }))
                    }
                )
            }
        }.toString()

        val codeLiteral = JsonPrimitive(code).toString()
        val entryLiteral = JsonPrimitive(entry).toString()

        return """
            (function(){
              var __tests = $casesJson;
              var __src = $codeLiteral;
              var __entry = $entryLiteral;
              var __fn = null, __err = null, __out = [];
              try {
                var __factory = new Function(__src + "\n;return (typeof " + __entry + " === 'function') ? " + __entry + " : null;");
                __fn = __factory();
              } catch (e) { __err = "语法错误：" + String((e && e.message) || e); }
              if (!__err && !__fn) { __err = "未找到函数 " + __entry; }
              for (var i = 0; i < __tests.length; i++) {
                var t = __tests[i], actual = null, error = __err, text = "";
                if (!error) {
                  try { actual = __fn.apply(null, t.args); }
                  catch (e) { error = "运行出错：" + String((e && e.message) || e); }
                }
                var passed = false;
                if (!error) {
                  // undefined 不是合法 JSON：JSON.stringify(undefined) 直接返回 undefined，
                  // 原样塞进结果对象会让这个字段消失，前端只能显示空字符串（实测踩到）。
                  try {
                    text = (typeof actual === "undefined") ? "undefined" : JSON.stringify(actual);
                  } catch (e) { error = "返回值无法序列化"; }
                  if (!error) {
                    var exp = "";
                    try { exp = JSON.stringify(t.expect); } catch (e) { exp = ""; }
                    passed = (text === exp);
                  }
                }
                __out.push({ name: t.name, passed: passed, actual: error ? error : text });
              }
              return JSON.stringify({ cases: __out });
            })()
        """.trimIndent()
    }

    /**
     * 解析 WebView 回传值。
     * `evaluateJavascript` 会把字符串结果再 JSON 编码一次（带引号并转义），所以需要先「剥一层」。
     */
    fun parse(raw: String?): CodeJudgeResult {
        val text = unwrap(raw) ?: return CodeJudgeResult.unavailable("判题脚本没有返回结果")
        val root: JsonObject = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return CodeJudgeResult.unavailable("判题结果不是合法 JSON")
        // 没有 cases 说明脚本没跑到汇总那一步（被异常打断），不能当成「0 条用例的 OK」
        val rawCases = root["cases"]?.jsonArray
            ?: return CodeJudgeResult.unavailable("判题结果缺少用例明细")
        val cases = rawCases.mapNotNull { el ->
            runCatching {
                val obj = el.jsonObject
                CodeCaseResult(
                    name = obj["name"]?.jsonPrimitive?.content ?: "用例",
                    passed = obj["passed"]?.jsonPrimitive?.content == "true",
                    actual = obj["actual"]?.jsonPrimitive?.content ?: ""
                )
            }.getOrNull()
        }
        return CodeJudgeResult.ok(cases)
    }

    /** 剥掉 evaluateJavascript 的字符串编码层；"null" 视为无返回。 */
    fun unwrap(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "null") return null
        val el = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull()
        return when {
            el is JsonPrimitive && el.isString -> el.content
            el != null -> trimmed
            else -> null
        }
    }
}
