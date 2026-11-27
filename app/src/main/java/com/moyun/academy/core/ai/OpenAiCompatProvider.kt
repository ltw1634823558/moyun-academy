package com.moyun.academy.core.ai

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * OpenAI / LiteLLM 兼容网关实现（P2-7）。
 *
 * 失败语义（TC-P2-11）：HTTP 非 2xx、超时、DNS/连接失败、响应缺字段，
 * 全部转成 [AiResult.Failure] 并带上可读原因，**绝不抛出到 UI 层导致崩溃**。
 */
class OpenAiCompatProvider(
    private val client: HttpClient = defaultClient()
) : AiProvider {

    override suspend fun chat(
        config: AiConfig,
        messages: List<ChatMessage>,
        temperature: Double?,
        maxTokens: Int?
    ): AiResult<String> {
        if (config.baseUrl.isBlank()) return AiResult.Failure("未配置网关地址（base_url）")
        if (config.model.isBlank()) return AiResult.Failure("未配置模型名（model）")
        if (messages.isEmpty()) return AiResult.Failure("消息列表为空")

        val url = completionsUrl(config.baseUrl)
        return try {
            val response = client.post(url) {
                contentType(ContentType.Application.Json)
                if (config.apiKey.isNotBlank()) {
                    header(HttpHeaders.Authorization, "Bearer ${config.apiKey}")
                }
                timeout {
                    requestTimeoutMillis = config.timeoutMs.toLong()
                    connectTimeoutMillis = config.timeoutMs.toLong()
                }
                setBody(
                    ChatRequest(
                        model = config.model,
                        messages = messages,
                        temperature = temperature ?: config.temperature,
                        maxTokens = maxTokens
                    )
                )
            }

            if (!response.status.isSuccess()) {
                val detail = runCatching { response.bodyAsText() }.getOrDefault("")
                return AiResult.Failure("HTTP ${response.status.value}：${detail.take(240).ifBlank { "无响应体" }}")
            }

            val payload = runCatching { response.body<ChatResponse>() }.getOrElse {
                return AiResult.Failure("响应不是合法的 OpenAI 兼容 JSON：${it.message}")
            }
            val content = payload.choices.firstOrNull()?.message?.content
            if (content.isNullOrBlank()) {
                return AiResult.Failure("响应缺少 choices[0].message.content")
            }
            AiResult.Ok(content)
        } catch (e: Exception) {
            AiResult.Failure(humanReason(e), e)
        }
    }

    private fun humanReason(e: Exception): String {
        val name = e::class.simpleName ?: "Exception"
        val msg = e.message?.takeIf { it.isNotBlank() } ?: "无详细信息"
        return when (name) {
            "HttpRequestTimeoutException", "ConnectTimeoutException" -> "请求超时（$msg）"
            "UnknownHostException" -> "域名解析失败，请检查 base_url（$msg）"
            "ConnectException" -> "无法连接网关，请检查地址与端口（$msg）"
            "SSLException", "SSLHandshakeException" -> "TLS 握手失败，请检查 https 证书（$msg）"
            else -> "$name：$msg"
        }
    }

    companion object {
        /** base_url 可直接写完整 /chat/completions，也可只写网关根（自动补 /v1/chat/completions）。 */
        fun completionsUrl(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            return when {
                trimmed.endsWith("/chat/completions") -> trimmed
                trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
                else -> "$trimmed/v1/chat/completions"
            }
        }

        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
            encodeDefaults = true
        }

        fun defaultClient(): HttpClient = HttpClient(OkHttp) {
            install(ContentNegotiation) { json(json) }
            install(HttpTimeout) { requestTimeoutMillis = 30_000 }
        }
    }
}

@Serializable
internal data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
    val stream: Boolean = false
)

@Serializable
internal data class ChatResponse(
    val id: String? = null,
    val model: String? = null,
    val choices: List<Choice> = emptyList(),
    val usage: Usage? = null
)

@Serializable
internal data class Choice(
    val index: Int = 0,
    val message: ChatMessage? = null,
    @SerialName("finish_reason") val finishReason: String? = null
)

@Serializable
internal data class Usage(
    @SerialName("prompt_tokens") val promptTokens: Int = 0,
    @SerialName("completion_tokens") val completionTokens: Int = 0,
    @SerialName("total_tokens") val totalTokens: Int = 0
)
