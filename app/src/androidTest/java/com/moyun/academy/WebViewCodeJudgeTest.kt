package com.moyun.academy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moyun.academy.core.judge.WebViewCodeJudge
import com.moyun.academy.core.model.CodeTestCase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebViewCodeJudgeTest {
    @Test fun gradesCodeWithIndependentPageState() = runBlocking {
        val judge = WebViewCodeJudge(InstrumentationRegistry.getInstrumentation().targetContext)
        repeat(2) {
            val result = judge.judge(
                "function add(a, b) { if (window.used) return 0; window.used = true; return a + b; }",
                "add",
                listOf(CodeTestCase("two inputs", "[1,2]", "3"), CodeTestCase("negative", "[-1,2]", "1"))
            )
            assertEquals(result.toString(), 2, result.total)
            assertEquals(result.toString(), listOf(true, false), result.cases.map { it.passed })
        }
    }
}
