package com.moyun.academy.core.ai

import com.google.common.truth.Truth.assertThat
import com.moyun.academy.core.data.AiConfigStore
import com.moyun.academy.core.usecase.AiGateway
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * P2-7 网关契约测试（MockEngine，无需真实网络）：
 * 覆盖「成功解析 / 鉴权头 / URL 补全 / HTTP 错误 / 脏响应 / 开关关闭零请求」。
 */
class AiProviderTest {

    private var requestCount = 0

    private fun provider(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData?
    ): OpenAiCompatProvider {
        val engine = MockEngine { req ->
            requestCount++
            handler(req) ?: respond(
                content = """{"choices":[{"message":{"role":"assistant","content":"pong"}}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return OpenAiCompatProvider(client)
    }

    private fun cfg(enabled: Boolean = true) = AiConfig(
        enabled = enabled,
        baseUrl = "http://127.0.0.1:4000/v1",
        model = "gpt-4o-mini",
        apiKey = "sk-test-1234"
    )

    @Test
    fun `成功时带 Bearer 头并把 model 放进请求体`() = runBlocking {
        var auth: String? = null
        var body = ""
        var url = ""
        val p = provider { req ->
            auth = req.headers[HttpHeaders.Authorization]
            body = (req.body as TextContent).text
            url = req.url.toString()
            null
        }
        val result = p.chat(cfg(), listOf(ChatMessage.user("ping")))

        assertThat(result).isInstanceOf(AiResult.Ok::class.java)
        assertThat((result as AiResult.Ok).value).isEqualTo("pong")
        assertThat(auth).isEqualTo("Bearer sk-test-1234")
        assertThat(body).contains("\"model\":\"gpt-4o-mini\"")
        assertThat(url).isEqualTo("http://127.0.0.1:4000/v1/chat/completions")
    }

    @Test
    fun `base_url 写完整路径时不再重复拼接`() {
        assertThat(OpenAiCompatProvider.completionsUrl("http://h:4000/v1/chat/completions"))
            .isEqualTo("http://h:4000/v1/chat/completions")
        assertThat(OpenAiCompatProvider.completionsUrl("http://h:4000/v1/"))
            .isEqualTo("http://h:4000/v1/chat/completions")
        assertThat(OpenAiCompatProvider.completionsUrl("http://h:4000"))
            .isEqualTo("http://h:4000/v1/chat/completions")
    }

    // TC-P2-11：错误配置必须给出明确原因且不抛异常
    @Test
    fun `HTTP 401 返回可读失败原因`() = runBlocking {
        val p = provider {
            respond(
                content = """{"error":{"message":"invalid api key"}}""",
                status = HttpStatusCode.Unauthorized,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val result = p.chat(cfg(), listOf(ChatMessage.user("hi")))
        assertThat(result).isInstanceOf(AiResult.Failure::class.java)
        assertThat((result as AiResult.Failure).message).contains("401")
        assertThat(result.message).contains("invalid api key")
    }

    @Test
    fun `响应缺少 choices 时判定失败而不是返回空串`() = runBlocking {
        val p = provider {
            respond(
                content = """{"id":"x","choices":[]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val result = p.chat(cfg(), listOf(ChatMessage.user("hi")))
        assertThat(result).isInstanceOf(AiResult.Failure::class.java)
        assertThat((result as AiResult.Failure).message).contains("choices")
    }

    @Test
    fun `响应不是合法 JSON 时判定失败`() = runBlocking {
        val p = provider {
            respond(
                content = "<html>502 Bad Gateway</html>",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/html")
            )
        }
        val result = p.chat(cfg(), listOf(ChatMessage.user("hi")))
        assertThat(result).isInstanceOf(AiResult.Failure::class.java)
    }

    @Test
    fun `未配置地址或模型时直接失败且不发请求`() = runBlocking {
        val p = provider { null }
        val noUrl = p.chat(cfg().copy(baseUrl = ""), listOf(ChatMessage.user("hi")))
        val noModel = p.chat(cfg().copy(model = ""), listOf(ChatMessage.user("hi")))
        assertThat(noUrl).isInstanceOf(AiResult.Failure::class.java)
        assertThat(noModel).isInstanceOf(AiResult.Failure::class.java)
        assertThat(requestCount).isEqualTo(0)
    }

    // TC-P2-10：总开关关闭 → 零网络请求
    @Test
    fun `总开关关闭时不发出任何请求`() = runBlocking {
        val p = provider { null }
        val store = FakeStore(cfg(enabled = false))
        val gateway = AiGateway(store, p)

        val result = gateway.chat(listOf(ChatMessage.user("hi")))

        assertThat(result).isInstanceOf(AiResult.Disabled::class.java)
        assertThat(requestCount).isEqualTo(0)
    }

    @Test
    fun `开关打开后才真正请求`() = runBlocking {
        val p = provider { null }
        val gateway = AiGateway(FakeStore(cfg(enabled = true)), p)
        val result = gateway.chat(listOf(ChatMessage.user("hi")))
        assertThat(result).isInstanceOf(AiResult.Ok::class.java)
        assertThat(requestCount).isEqualTo(1)
    }

    private class FakeStore(var config: AiConfig) : AiConfigStore {
        override suspend fun load(): AiConfig = config
        override suspend fun save(config: AiConfig) { this.config = config }
        override suspend fun setEnabled(enabled: Boolean) { config = config.copy(enabled = enabled) }
    }
}
