package com.moyun.academy.core.judge

import android.annotation.SuppressLint
import android.content.Context
import android.view.ContextThemeWrapper
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.moyun.academy.core.domain.CodeJudge
import com.moyun.academy.core.domain.CodeJudgeResult
import com.moyun.academy.core.domain.JsHarness
import com.moyun.academy.core.model.CodeTestCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * C10 判题实现：用一个**离屏 WebView** 跑用户 JS，配合超时熔断（P4）。
 *
 * 为什么选 WebView 而不是 JS 引擎：
 *  - J2V8 / QuickJS 需要额外原生依赖（包体 +3~8MB、ABI 与线程安全问题多，且本机拉不到依赖）；
 *  - 远端沙箱违背「单机自用、断网可用」的项目定位（设计方案 Q2/第 18 节）；
 *  - WebView 是系统组件、零依赖、离线可用，代价是隔离性弱于独立进程（见 KNOWN_LIMITATION）。
 *
 * KNOWN_LIMITATION：若用户写出死循环，超时后我们只能「停止等待并销毁实例」，
 * 无法强杀 WebView 的沙箱渲染进程（它在独立进程里继续烧 CPU，直到系统回收）。
 * 对自用做题场景可接受；要彻底隔离需要把判题放进独立进程 Service 再 kill 进程。
 */
class WebViewCodeJudge(private val appContext: Context) : CodeJudge {

    override suspend fun judge(
        code: String,
        entry: String,
        tests: List<CodeTestCase>,
        timeoutMs: Long
    ): CodeJudgeResult = withContext(Dispatchers.Main.immediate) {
        if (tests.isEmpty()) return@withContext CodeJudgeResult.unavailable("没有判题用例")

        val webView = runCatching { createSandbox() }.getOrElse { t ->
            return@withContext CodeJudgeResult.unavailable("判题沙箱创建失败：${t.message ?: t.javaClass.simpleName}")
        }

        try {
            val ready = CompletableDeferred<Boolean>()
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!ready.isCompleted) ready.complete(true)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (!ready.isCompleted) ready.complete(false)
                }
            }
            webView.loadDataWithBaseURL(BASE_URL, EMPTY_PAGE, "text/html", "utf-8", null)

            val loaded = withTimeoutOrNull(LOAD_TIMEOUT_MS) { ready.await() }
            if (loaded != true) return@withContext CodeJudgeResult.unavailable("判题沙箱初始化失败")

            val script = JsHarness.buildScript(code, entry, tests)
            val raw = withTimeoutOrNull(timeoutMs) { evaluate(webView, script) }
            if (raw == null) CodeJudgeResult.timeout() else JsHarness.parse(raw)
        } catch (t: Throwable) {
            CodeJudgeResult.unavailable("判题执行异常：${t.message ?: t.javaClass.simpleName}")
        } finally {
            // 必须销毁：既释放内存，也避免已提交的脚本继续占用沙箱进程
            runCatching { webView.stopLoading() }
            runCatching { webView.destroy() }
        }
    }

    // 仅在本地空白页执行判题脚本。禁止网络、文件和内容访问，不注册原生桥。
    @SuppressLint("SetJavaScriptEnabled")
    private fun createSandbox(): WebView {
        // WebView 需要一个带主题的 Context；用 Application Context 包装即可，无需依赖 Activity
        val themed = ContextThemeWrapper(appContext, android.R.style.Theme_DeviceDefault)
        return WebView(themed).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false        // 不给本地文件读权限
            settings.allowContentAccess = false
            settings.domStorageEnabled = false
            settings.blockNetworkLoads = true       // 判题页不联网
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
        }
    }

    private suspend fun evaluate(webView: WebView, script: String): String? =
        suspendCancellableCoroutine { cont ->
            webView.evaluateJavascript(script) { value ->
                if (cont.isActive) cont.resume(value)
            }
        }

    private companion object {
        const val BASE_URL = "https://judge.moyun.local/"
        const val LOAD_TIMEOUT_MS = 3_000L
        const val EMPTY_PAGE = "<!doctype html><html><head><meta charset=\"utf-8\"></head><body></body></html>"
    }
}
