package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DeepSeekRequest(
    @Json(name = "model") val model: String = "deepseek-flash",
    @Json(name = "messages") val messages: List<DeepSeekMessage>,
    @Json(name = "temperature") val temperature: Float = 0.7f,
    @Json(name = "max_tokens") val maxTokens: Int = 400,
    @Json(name = "stream") val stream: Boolean = false,
    @Json(name = "tools") val tools: List<DeepSeekTool>? = null,
    @Json(name = "tool_choice") val toolChoice: String? = null
)

@JsonClass(generateAdapter = true)
data class DeepSeekTool(
    @Json(name = "type") val type: String = "function",
    @Json(name = "function") val function: DeepSeekFunction
)

@JsonClass(generateAdapter = true)
data class DeepSeekFunction(
    @Json(name = "name") val name: String,
    @Json(name = "description") val description: String,
    @Json(name = "parameters") val parameters: Map<String, Any>
)

@JsonClass(generateAdapter = true)
data class DeepSeekMessage(
    @Json(name = "role") val role: String, // "system", "user", "assistant", "tool"
    @Json(name = "content") val content: String? = null,
    @Json(name = "tool_calls") val toolCalls: List<DeepSeekToolCall>? = null,
    @Json(name = "tool_call_id") val toolCallId: String? = null,
    @Json(name = "name") val name: String? = null
)

@JsonClass(generateAdapter = true)
data class DeepSeekToolCall(
    @Json(name = "id") val id: String? = null,
    @Json(name = "type") val type: String? = "function",
    @Json(name = "function") val function: DeepSeekFunctionCall? = null
)

@JsonClass(generateAdapter = true)
data class DeepSeekFunctionCall(
    @Json(name = "name") val name: String? = null,
    @Json(name = "arguments") val arguments: String? = null
)

@JsonClass(generateAdapter = true)
data class DeepSeekResponse(
    @Json(name = "id") val id: String? = null,
    @Json(name = "choices") val choices: List<DeepSeekChoice>? = null,
    @Json(name = "error") val error: DeepSeekErrorDetail? = null
)

@JsonClass(generateAdapter = true)
data class DeepSeekChoice(
    @Json(name = "index") val index: Int? = null,
    @Json(name = "message") val message: DeepSeekMessage? = null,
    @Json(name = "finish_reason") val finishReason: String? = null
)

@JsonClass(generateAdapter = true)
data class DeepSeekErrorDetail(
    @Json(name = "message") val message: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "code") val code: String? = null
)
