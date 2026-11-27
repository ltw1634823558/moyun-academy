package com.moyun.academy.core.ai

/**
 * core-ai 契约（P2-7）。与具体网关解耦：任何 OpenAI 兼容服务（含 LiteLLM）都能接。
 * 纯 Kotlin（除 Ktor 依赖外无 Android 引用），便于 JVM 单测。
 */

/** 运行期 AI 配置。apiKey 不落普通存储，由 SecureKeyStore 单独加密保存。 */
data class AiConfig(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val model: String = "",
    val apiKey: String = "",
    val timeoutMs: Int = 30_000,
    val temperature: Double = 0.3
) {
    val isRunnable: Boolean get() = baseUrl.isNotBlank() && model.isNotBlank()

    /** 脱敏展示：只保留首尾各 4 位。 */
    fun maskedKey(): String = when {
        apiKey.isEmpty() -> "未设置"
        apiKey.length <= 8 -> "****"
        else -> apiKey.take(4) + "****" + apiKey.takeLast(4)
    }
}

/** OpenAI 兼容的对话消息。 */
@kotlinx.serialization.Serializable
data class ChatMessage(val role: String, val content: String) {
    companion object {
        fun system(content: String) = ChatMessage("system", content)
        fun user(content: String) = ChatMessage("user", content)
        fun assistant(content: String) = ChatMessage("assistant", content)
    }
}

/**
 * 统一返回类型。刻意区分「开关关闭」与「调用失败」：
 * P2 验收要求「全局 AI 开关关闭 → 零网络请求」，用 Disabled 表达，而不是抛异常或返回空串。
 */
sealed interface AiResult<out T> {
    data class Ok<T>(val value: T) : AiResult<T>
    data class Disabled(val reason: String = "AI 总开关已关闭") : AiResult<Nothing>
    data class Failure(val message: String, val cause: Throwable? = null) : AiResult<Nothing>

    val isOk: Boolean get() = this is Ok

    companion object {
        fun <T> of(value: T): AiResult<T> = Ok(value)
    }
}

/** 供应商接口：只做「一次对话请求」，不做业务判断。 */
interface AiProvider {
    suspend fun chat(
        config: AiConfig,
        messages: List<ChatMessage>,
        temperature: Double? = null,
        maxTokens: Int? = null
    ): AiResult<String>

    /** 连接测试：发一条最短的 hello，返回模型回复；失败要给出可读原因（TC-P2-11）。 */
    suspend fun testConnection(config: AiConfig): AiResult<String> = chat(
        config = config,
        messages = listOf(
            ChatMessage.system("你是连通性测试助手，只回复一个词：pong"),
            ChatMessage.user("ping")
        ),
        temperature = 0.0,
        maxTokens = 8
    )
}
