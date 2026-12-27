package com.example.data.repository

import com.example.archive.ArchiveTools
import com.example.data.local.dao.ActivityLogDao
import com.example.data.local.dao.ApiKeyDao
import com.example.data.local.entity.ActivityLogEntity
import com.example.data.remote.AimlClient
import com.example.data.remote.DeepSeekClient
import com.example.data.remote.DeepSeekFunctionCall
import com.example.data.remote.DeepSeekMessage
import com.example.data.remote.DeepSeekRequest
import com.example.data.remote.DeepSeekToolCall
import com.example.data.remote.GeminiClient
import com.example.data.remote.GeminiConfig
import com.example.data.remote.GeminiContent
import com.example.data.remote.GeminiFunctionCall
import com.example.data.remote.GeminiFunctionResponse
import com.example.data.remote.GeminiPart
import com.example.data.remote.GeminiRelayBridge
import com.example.data.remote.GeminiRequest
import com.example.data.remote.OpenAiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Function-calling chat engine: the model itself decides which archive tools to call and can iterate. */
class ToolChatEngine(
    private val apiKeyDao: ApiKeyDao,
    private val logDao: ActivityLogDao,
    private val settingsRepo: SettingsRepository
) {
    private sealed class Turn {
        data class Text(val text: String, val provider: String, val latency: Long) : Turn()
        data class Calls(val calls: List<DeepSeekToolCall>, val provider: String, val latency: Long, val raw: List<GeminiPart>? = null) : Turn()
        data class Failure(val message: String, val code: Int?) : Turn()
    }

    suspend fun chat(
        prompt: String,
        history: List<Pair<String, String>>,
        instruction: String,
        executeTool: suspend (String, JSONObject) -> String
    ): AiResult = withContext(Dispatchers.IO) {
        val configuredModel = settingsRepo.getAiModel()
        val keys = apiKeyDao.getActiveKeys().filter {it.isGemini() && !it.isOpenAi() && !it.isAiml()}
        if (keys.isEmpty()) return@withContext AiResult.Error(
            "کلید فعالی برای مدل انتخابی پیدا نشد. مدیریت کلیدها را بررسی کن.", "No active key")

        var lastError = "خطای ناشناخته در ارتباط با مدل"
        var lastCode: Int? = null
        for (key in keys) {
            val openAiMessages = mutableListOf<DeepSeekMessage>()
            if (instruction.isNotBlank()) openAiMessages.add(DeepSeekMessage(role = "system", content = instruction))
            for ((role, text) in history.takeLast(16)) {
                openAiMessages.add(DeepSeekMessage(role = if (role.equals("USER", true)) "user" else "assistant", content = text.take(4000)))
            }
            openAiMessages.add(DeepSeekMessage(role = "user", content = prompt))

            val geminiContents = mutableListOf<GeminiContent>()
            for ((role, text) in history.takeLast(16)) {
                geminiContents.add(GeminiContent(role = if (role.equals("USER", true)) "user" else "model", parts = listOf(GeminiPart(text = text.take(4000)))))
            }
            geminiContents.add(GeminiContent(role = "user", parts = listOf(GeminiPart(text = prompt))))

            var failed = false
            var model = configuredModel
            val fallbacks = SettingsRepository.textModels.map { it.first }.filter { it != configuredModel }.toMutableList()
            var step = 0
            while (step <= MAX_STEPS) {
                val turn = callProvider(key, model, instruction, openAiMessages, geminiContents, allowTools = step < MAX_STEPS)
                // Quota/unknown-model on the selected model: retry the same turn on the next light model.
                if (turn is Turn.Failure && (turn.code == 429 || turn.code == 404 || turn.code == 503) && key.isGemini() && fallbacks.isNotEmpty()) {
                    model = fallbacks.removeAt(0); continue
                }
                step++
                when (turn) {
                    is Turn.Failure -> {
                        lastError = turn.message; lastCode = turn.code
                        if (key.id > 0) apiKeyDao.recordError(key.id, turn.message)
                        logDao.insertLog(ActivityLogEntity(type = "API", title = "خطای ابزار هوش مصنوعی (${key.name})",
                            description = turn.message, status = "WARNING"))
                        failed = true
                        break
                    }
                    is Turn.Text -> {
                        if (key.id > 0) apiKeyDao.recordSuccess(key.id)
                        logDao.insertLog(ActivityLogEntity(type = "AI", title = "پاسخ ابزارمحور (${turn.provider})",
                            description = "پاسخ با کلید ${key.name} در ${turn.latency} میلی‌ثانیه با ${step} مرحلهٔ ابزار دریافت شد.", status = "SUCCESS"))
                        return@withContext AiResult.Success(turn.text.trim(), key.name, turn.latency, turn.provider)
                    }
                    is Turn.Calls -> {
                        val responses = mutableListOf<Pair<String, String>>()
                        val ids = mutableListOf<String?>()
                        for (call in turn.calls) {
                            val fn = call.function ?: continue
                            val name = fn.name.orEmpty()
                            val args = runCatching { JSONObject(fn.arguments.orEmpty()) }.getOrDefault(JSONObject())
                            val output = executeTool(name, args)
                            responses += name to output
                            ids += call.id
                        }
                        if (turn.provider == "GEMINI") {
                            // Echo the model's parts verbatim (incl. thoughtSignature) – Gemini 3+ rejects the turn otherwise.
                            geminiContents.add(GeminiContent(role = "model", parts = turn.raw ?:
                                turn.calls.mapNotNull { c -> c.function?.let { GeminiPart(functionCall = GeminiFunctionCall(name = it.name, args = runCatching { JSONObject(it.arguments.orEmpty()).toMap() }.getOrDefault(emptyMap<String, Any>()))) } }))
                            geminiContents.add(GeminiContent(role = "user",
                                parts = responses.mapIndexed { i, (n, r) -> GeminiPart(functionResponse = GeminiFunctionResponse(n, ids.getOrNull(i)?.takeIf { it != n }, mapOf("result" to r))) }))
                        } else {
                            openAiMessages.add(DeepSeekMessage(role = "assistant", content = null, toolCalls = turn.calls))
                            for ((n, r) in responses) {
                                openAiMessages.add(DeepSeekMessage(role = "tool", content = r, name = n,
                                    toolCallId = turn.calls.firstOrNull { it.function?.name == n }?.id))
                            }
                        }
                    }
                }
            }
            if (!failed) {
                // Budget exhausted: ask for the best grounded summary from collected tool responses.
                val finish = callProvider(key, model, instruction, openAiMessages, geminiContents, allowTools = false)
                if (finish is Turn.Text) return@withContext AiResult.Success(finish.text.trim(), key.name, finish.latency, finish.provider)
            }
        }
        AiResult.Error(lastError, "All tool-capable keys failed", lastCode)
    }

    private suspend fun callProvider(
        key: com.example.data.local.entity.ApiKeyEntity,
        configuredModel: String,
        instruction: String,
        openAiMessages: MutableList<DeepSeekMessage>,
        geminiContents: MutableList<GeminiContent>,
        allowTools: Boolean
    ): Turn {
        val start = System.currentTimeMillis()
        return try {
            when {
                key.isGemini() -> {
                    val cleanKey = key.apiKey.removeSurrounding("\"").removeSurrounding("'").removePrefix("Bearer ").trim()
                    val model = configuredModel.removePrefix("models/").trim().ifBlank { SettingsRepository.DEFAULT_AI_MODEL }
                    val request = GeminiRequest(
                        contents = geminiContents,
                        systemInstruction = if (instruction.isNotBlank()) GeminiContent(parts = listOf(GeminiPart(text = instruction))) else null,
                        generationConfig = GeminiConfig(temperature = 0.3f, maxOutputTokens = 8192),
                        tools = if (allowTools) listOf(ArchiveTools.geminiTools()) else null
                    )
                    val useRelay = settingsRepo.isGeminiRelayEnabled()
                    val relayUrl = settingsRepo.getGeminiRelayUrl()
                    val response = if (useRelay && relayUrl.isNotBlank()) {
                        val relayed = GeminiRelayBridge.generateContentViaRelay(relayUrl, model, cleanKey, request)
                        if (relayed.isSuccess) relayed.getOrNull() else {
                            val direct = GeminiClient.apiService.generateContent(model, cleanKey, request)
                            if (direct.isSuccessful) direct.body() else return Turn.Failure(
                                GeminiClient.parseHttpError(direct.code(), direct.errorBody()?.string()), direct.code())
                        }
                    } else {
                        val direct = GeminiClient.apiService.generateContent(model, cleanKey, request)
                        if (direct.isSuccessful) direct.body() else return Turn.Failure(
                            GeminiClient.parseHttpError(direct.code(), direct.errorBody()?.string()), direct.code())
                    }
                    val parts = response?.candidates?.firstOrNull()?.content?.parts.orEmpty()
                    val calls = parts.mapNotNull { it.functionCall }.map { c ->
                        DeepSeekToolCall(id = c.id ?: c.name, type = "function",
                            function = DeepSeekFunctionCall(c.name, JSONObject(c.args ?: emptyMap<String, Any>()).toString()))
                    }
                    val text = parts.filter { it.thought != true }.mapNotNull { it.text }.joinToString("\n").trim()
                    when {
                        calls.isNotEmpty() -> Turn.Calls(calls, "GEMINI", System.currentTimeMillis() - start, parts)
                        text.isNotEmpty() -> Turn.Text(text, "GEMINI", System.currentTimeMillis() - start)
                        else -> Turn.Failure("پاسخ خالی از مدل Gemini", null)
                    }
                }
                key.isOpenAi() || key.isAiml() || key.isDeepSeek() -> {
                    val auth = if (key.apiKey.startsWith("Bearer ", true)) key.apiKey else "Bearer ${key.apiKey}"
                    fun makeRequest(model: String) = DeepSeekRequest(
                        model = model, messages = openAiMessages, temperature = 0.3f, maxTokens = 3072,
                        tools = if (allowTools) ArchiveTools.openAiTools() else null,
                        toolChoice = if (allowTools) "auto" else "none"
                    )
                    fun interpret(response: retrofit2.Response<com.example.data.remote.DeepSeekResponse>, provider: String, parse: (Int, String?) -> String): Turn {
                        if (!response.isSuccessful) {
                            val code = response.code()
                            return Turn.Failure(parse(code, response.errorBody()?.string()), code)
                        }
                        val choice = response.body()?.choices?.firstOrNull()
                        val calls = choice?.message?.toolCalls?.filter { !it.function?.name.isNullOrBlank() }.orEmpty()
                        val text = choice?.message?.content.orEmpty().trim()
                        return when {
                            calls.isNotEmpty() -> Turn.Calls(calls, provider, System.currentTimeMillis() - start)
                            text.isNotEmpty() -> Turn.Text(text, provider, System.currentTimeMillis() - start)
                            else -> Turn.Failure("پاسخ خالی از مدل $provider", null)
                        }
                    }
                    when {
                        key.isOpenAi() -> interpret(OpenAiClient.apiService.createChatCompletion(auth,
                            makeRequest(if (configuredModel.startsWith("gpt", true)) configuredModel else "gpt-4o-mini")),
                            "OPENAI", OpenAiClient::parseHttpError)
                        key.isAiml() -> interpret(AimlClient.apiService.createChatCompletion(auth,
                            makeRequest(if (configuredModel.contains("/")) configuredModel else "openai/$configuredModel")),
                            "AIML", AimlClient::parseHttpError)
                        else -> interpret(DeepSeekClient.apiService.createChatCompletion(auth,
                            makeRequest(if (configuredModel.startsWith("deepseek", true)) configuredModel else "deepseek-chat")),
                            "DEEPSEEK", DeepSeekClient::parseHttpError)
                    }
                }
                else -> Turn.Failure("پروایدر پشتیبانی‌نشده", null)
            }
        } catch (e: Exception) {
            Turn.Failure("خطای ارتباط با مدل: ${e.javaClass.simpleName}", null)
        }
    }
}

private const val MAX_STEPS = 10

private fun JSONObject.toMap(): Map<String, Any> {
    val out = mutableMapOf<String, Any>()
    keys().forEach { k -> out[k] = opt(k) ?: JSONObject.NULL }
    return out
}
