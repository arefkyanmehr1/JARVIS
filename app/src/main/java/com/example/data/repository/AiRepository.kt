package com.example.data.repository

import com.example.BuildConfig
import com.example.data.local.dao.ActivityLogDao
import com.example.data.local.dao.ApiKeyDao
import com.example.data.local.entity.ActivityLogEntity
import com.example.data.local.entity.ApiKeyEntity
import com.example.data.remote.AimlClient
import com.example.data.remote.DeepSeekClient
import com.example.data.remote.DeepSeekMessage
import com.example.data.remote.DeepSeekRequest
import com.example.data.remote.GeminiClient
import com.example.data.remote.GeminiConfig
import com.example.data.remote.GeminiContent
import com.example.data.remote.GeminiPart
import com.example.data.remote.GeminiRelayBridge
import com.example.data.remote.GeminiRequest
import com.example.data.remote.GeminiResponse
import com.example.data.remote.OpenAiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed class AiResult {
    data class Success(
        val text: String,
        val keyName: String,
        val latencyMs: Long,
        val provider: String
    ) : AiResult()

    data class Error(
        val message: String,
        val rawError: String,
        val code: Int? = null
    ) : AiResult()
}

class AiRepository(
    private val apiKeyDao: ApiKeyDao,
    private val logDao: ActivityLogDao,
    private val settingsRepo: SettingsRepository
) {

    suspend fun generateResponse(
        prompt: String,
        conversationContext: List<Pair<String, String>> = emptyList(),
        customSystemInstruction: String? = null
    ): AiResult = withContext(Dispatchers.IO) {
        val activeKeys = apiKeyDao.getActiveKeys().toMutableList()

        val configuredModel = settingsRepo.getAiModel()
        // Rotate only within the chosen provider. Do not send private context elsewhere on failure.
        activeKeys.retainAll { key ->
            when {
                configuredModel.startsWith("gemini") -> key.isGemini() && !key.isOpenAi() && !key.isAiml()
                configuredModel.startsWith("gpt") -> key.isOpenAi() && !key.isGemini()
                configuredModel.startsWith("openai/") -> key.isAiml() && !key.isGemini()
                else -> key.isDeepSeek() && !key.isGemini()
            }
        }
        if (activeKeys.isEmpty()) return@withContext AiResult.Error(
            "کلید فعال برای مدل انتخابی پیدا نشد. مدیریت کلیدها را بررسی کن.", "No active key")
        val systemInstruction = customSystemInstruction ?: settingsRepo.getSystemPrompt()
        val maxTokens = 2048

        var lastErrorMessage = "خطای ناشناخته"
        var lastErrorCode: Int? = null

        // Sequential failover loop over active keys
        for (keyEntity in activeKeys) {
            val isOpenAi = keyEntity.isOpenAi()
            val isAiml = keyEntity.isAiml()
            val isGemini = keyEntity.isGemini()
            val isDeepSeek = keyEntity.isDeepSeek()

            when {
                isOpenAi -> {
                    // OpenAI / ChatGPT Endpoint
                    val targetModel = when {
                        configuredModel.startsWith("gpt", ignoreCase = true) -> configuredModel
                        configuredModel.contains("luna", ignoreCase = true) -> "gpt-5.6-luna"
                        else -> "gpt-4o-mini" // Default low-cost, lightning-fast
                    }

                    val messages = mutableListOf<DeepSeekMessage>()
                    if (systemInstruction.isNotBlank()) {
                        messages.add(DeepSeekMessage(role = "system", content = systemInstruction))
                    }
                    for ((role, text) in conversationContext) {
                        val dsRole = if (role.equals("USER", ignoreCase = true)) "user" else "assistant"
                        messages.add(DeepSeekMessage(role = dsRole, content = text))
                    }
                    messages.add(DeepSeekMessage(role = "user", content = prompt))

                    val request = DeepSeekRequest(
                        model = targetModel,
                        messages = messages,
                        temperature = 0.7f,
                        maxTokens = maxTokens,
                        stream = false
                    )

                    try {
                        val callStart = System.currentTimeMillis()
                        val authHeader = if (keyEntity.apiKey.startsWith("Bearer ", ignoreCase = true)) {
                            keyEntity.apiKey
                        } else {
                            "Bearer ${keyEntity.apiKey}"
                        }

                        val response = OpenAiClient.apiService.createChatCompletion(
                            authorization = authHeader,
                            request = request
                        )

                        if (response.isSuccessful) {
                            val choiceText = response.body()?.choices?.firstOrNull()?.message?.content
                            if (!choiceText.isNullOrBlank()) {
                                val latency = System.currentTimeMillis() - callStart
                                if (keyEntity.id > 0) apiKeyDao.recordSuccess(keyEntity.id)
                                logDao.insertLog(
                                    ActivityLogEntity(
                                        type = "AI",
                                        title = "پاسخ از OpenAI ($targetModel)",
                                        description = "پاسخ هوشمند با کلید ${keyEntity.name} در $latency میلی‌ثانیه دریافت شد.",
                                        status = "SUCCESS"
                                    )
                                )
                                return@withContext AiResult.Success(
                                    text = choiceText.trim(),
                                    keyName = keyEntity.name,
                                    latencyMs = latency,
                                    provider = "OPENAI"
                                )
                            }
                        } else {
                            val code = response.code()
                            lastErrorCode = code
                            val errorBody = response.errorBody()?.string()
                            val friendlyMsg = OpenAiClient.parseHttpError(code, errorBody)
                            lastErrorMessage = friendlyMsg

                            if (keyEntity.id > 0) {
                                if (code == 429) apiKeyDao.recordRateLimit(keyEntity.id, friendlyMsg)
                                else apiKeyDao.recordError(keyEntity.id, friendlyMsg)
                            }
                            logDao.insertLog(
                                ActivityLogEntity(
                                    type = "API",
                                    title = "خطای OpenAI (${keyEntity.name} - کد $code)",
                                    description = friendlyMsg,
                                    status = "WARNING"
                                )
                            )
                            continue
                        }
                    } catch (e: Exception) {
                        val friendlyEx = OpenAiClient.parseException(e)
                        lastErrorMessage = friendlyEx
                        if (keyEntity.id > 0) apiKeyDao.recordError(keyEntity.id, friendlyEx)
                        logDao.insertLog(
                            ActivityLogEntity(
                                type = "API",
                                title = "استثنا در ارتباط با OpenAI (${keyEntity.name})",
                                description = friendlyEx,
                                status = "FAILED"
                            )
                        )
                        continue
                    }
                }

                isAiml -> {
                    // AIML API Endpoint (OpenAI schema, models like openai/gpt-5-5, gpt-4o-mini, etc.)
                    val targetModel = when {
                        configuredModel.contains("/") -> configuredModel
                        configuredModel.startsWith("gpt", ignoreCase = true) -> "openai/$configuredModel"
                        else -> "openai/gpt-5-5"
                    }

                    val messages = mutableListOf<DeepSeekMessage>()
                    if (systemInstruction.isNotBlank()) {
                        messages.add(DeepSeekMessage(role = "system", content = systemInstruction))
                    }
                    for ((role, text) in conversationContext) {
                        val dsRole = if (role.equals("USER", ignoreCase = true)) "user" else "assistant"
                        messages.add(DeepSeekMessage(role = dsRole, content = text))
                    }
                    messages.add(DeepSeekMessage(role = "user", content = prompt))

                    val request = DeepSeekRequest(
                        model = targetModel,
                        messages = messages,
                        temperature = 0.7f,
                        maxTokens = maxTokens,
                        stream = false
                    )

                    try {
                        val callStart = System.currentTimeMillis()
                        val authHeader = if (keyEntity.apiKey.startsWith("Bearer ", ignoreCase = true)) {
                            keyEntity.apiKey
                        } else {
                            "Bearer ${keyEntity.apiKey}"
                        }

                        val response = AimlClient.apiService.createChatCompletion(
                            authorization = authHeader,
                            request = request
                        )

                        if (response.isSuccessful) {
                            val choiceText = response.body()?.choices?.firstOrNull()?.message?.content
                            if (!choiceText.isNullOrBlank()) {
                                val latency = System.currentTimeMillis() - callStart
                                if (keyEntity.id > 0) apiKeyDao.recordSuccess(keyEntity.id)
                                logDao.insertLog(
                                    ActivityLogEntity(
                                        type = "AI",
                                        title = "پاسخ از AIML API ($targetModel)",
                                        description = "پاسخ با کلید ${keyEntity.name} در $latency میلی‌ثانیه دریافت شد.",
                                        status = "SUCCESS"
                                    )
                                )
                                return@withContext AiResult.Success(
                                    text = choiceText.trim(),
                                    keyName = keyEntity.name,
                                    latencyMs = latency,
                                    provider = "AIML"
                                )
                            }
                        } else {
                            val code = response.code()
                            lastErrorCode = code
                            val errorBody = response.errorBody()?.string()
                            val friendlyMsg = AimlClient.parseHttpError(code, errorBody)
                            lastErrorMessage = friendlyMsg
                            if (keyEntity.id > 0) {
                                if (code == 429) apiKeyDao.recordRateLimit(keyEntity.id, friendlyMsg)
                                else apiKeyDao.recordError(keyEntity.id, friendlyMsg)
                            }
                            continue
                        }
                    } catch (e: Exception) {
                        val friendlyEx = AimlClient.parseException(e)
                        lastErrorMessage = friendlyEx
                        if (keyEntity.id > 0) apiKeyDao.recordError(keyEntity.id, friendlyEx)
                        continue
                    }
                }

                isGemini -> {
                    // Google Gemini API (official models: gemini-flash-lite-latest, gemini-flash-latest, gemini-3.5-flash-lite)
                    val preferredModel = when {
                        configuredModel.startsWith("gemini", ignoreCase = true) -> configuredModel.removePrefix("models/").trim()
                        else -> "gemini-flash-lite-latest"
                    }
                    val candidateModels = listOf(preferredModel)

                    val contentList = mutableListOf<GeminiContent>()
                    for ((role, text) in conversationContext) {
                        val apiRole = if (role.equals("USER", ignoreCase = true)) "user" else "model"
                        contentList.add(GeminiContent(role = apiRole, parts = listOf(GeminiPart(text = text))))
                    }
                    contentList.add(GeminiContent(role = "user", parts = listOf(GeminiPart(text = prompt))))

                    val request = GeminiRequest(
                        contents = contentList,
                        systemInstruction = if (systemInstruction.isNotBlank()) GeminiContent(parts = listOf(GeminiPart(text = systemInstruction))) else null,
                        generationConfig = GeminiConfig(
                            temperature = 0.7f,
                            maxOutputTokens = maxTokens
                        )
                    )

                    val cleanKey = keyEntity.apiKey.removeSurrounding("\"").removeSurrounding("'").removePrefix("Bearer ").trim()
                    val useRelay = settingsRepo.isGeminiRelayEnabled()
                    val relayUrl = settingsRepo.getGeminiRelayUrl()
                    var succeeded = false

                    for (targetModel in candidateModels) {
                        try {
                            val callStart = System.currentTimeMillis()

                            // If relay is enabled (default), send through user's host bridge to bypass Iranian filtering
                            val geminiResponse: GeminiResponse? = if (useRelay && relayUrl.isNotBlank()) {
                                val relayRes = GeminiRelayBridge.generateContentViaRelay(
                                    relayUrl = relayUrl,
                                    model = targetModel,
                                    apiKey = cleanKey,
                                    geminiRequest = request
                                )
                                if (relayRes.isSuccess) {
                                    relayRes.getOrNull()
                                } else {
                                    // Fallback to direct call if relay errored
                                    val err = relayRes.exceptionOrNull()?.message ?: "خطای ناشناخته در رله"
                                    lastErrorMessage = err
                                    val directResponse = GeminiClient.apiService.generateContent(
                                        model = targetModel,
                                        apiKey = cleanKey,
                                        request = request
                                    )
                                    if (directResponse.isSuccessful) directResponse.body() else null
                                }
                            } else {
                                val directResponse = GeminiClient.apiService.generateContent(
                                    model = targetModel,
                                    apiKey = cleanKey,
                                    request = request
                                )
                                if (directResponse.isSuccessful) {
                                    directResponse.body()
                                } else {
                                    val code = directResponse.code()
                                    lastErrorCode = code
                                    lastErrorMessage = GeminiClient.parseHttpError(code, directResponse.errorBody()?.string())
                                    null
                                }
                            }

                            val candidateText = geminiResponse?.candidates
                                ?.firstOrNull()
                                ?.content
                                ?.parts
                                ?.firstOrNull()
                                ?.text

                            if (!candidateText.isNullOrBlank()) {
                                val latency = System.currentTimeMillis() - callStart
                                if (keyEntity.id > 0) apiKeyDao.recordSuccess(keyEntity.id)
                                val bridgeInfo = if (useRelay && relayUrl.isNotBlank()) "از طریق رله هاست بدون فیلترشکن" else "مستقیم"
                                logDao.insertLog(
                                    ActivityLogEntity(
                                        type = "AI",
                                        title = "تولید پاسخ با Gemini ($targetModel)",
                                        description = "پاسخ با مدل $targetModel و کلید ${keyEntity.name} ($bridgeInfo) در $latency میلی‌ثانیه دریافت شد.",
                                        status = "SUCCESS"
                                    )
                                )
                                succeeded = true
                                return@withContext AiResult.Success(
                                    text = candidateText.trim(),
                                    keyName = keyEntity.name,
                                    latencyMs = latency,
                                    provider = "GEMINI"
                                )
                            } else {
                                if (keyEntity.id > 0) {
                                    apiKeyDao.recordError(keyEntity.id, lastErrorMessage)
                                }
                                continue
                            }
                        } catch (e: Exception) {
                            val friendlyEx = GeminiClient.parseException(e)
                            lastErrorMessage = friendlyEx
                            if (keyEntity.id > 0) apiKeyDao.recordError(keyEntity.id, friendlyEx)
                            break
                        }
                    }
                    if (!succeeded) {
                        continue
                    }
                }

                else -> {
                    // DeepSeek (Official model name: deepseek-chat)
                    val targetModel = when {
                        configuredModel.startsWith("deepseek", ignoreCase = true) && !configuredModel.contains("flash") -> configuredModel
                        else -> "deepseek-chat" // Fix 404 issue: standard official endpoint name
                    }

                    val messages = mutableListOf<DeepSeekMessage>()
                    if (systemInstruction.isNotBlank()) {
                        messages.add(DeepSeekMessage(role = "system", content = systemInstruction))
                    }
                    for ((role, text) in conversationContext) {
                        val dsRole = if (role.equals("USER", ignoreCase = true)) "user" else "assistant"
                        messages.add(DeepSeekMessage(role = dsRole, content = text))
                    }
                    messages.add(DeepSeekMessage(role = "user", content = prompt))

                    val request = DeepSeekRequest(
                        model = targetModel,
                        messages = messages,
                        temperature = 0.7f,
                        maxTokens = maxTokens,
                        stream = false
                    )

                    try {
                        val callStart = System.currentTimeMillis()
                        val authHeader = if (keyEntity.apiKey.startsWith("Bearer ", ignoreCase = true)) {
                            keyEntity.apiKey
                        } else {
                            "Bearer ${keyEntity.apiKey}"
                        }

                        val response = DeepSeekClient.apiService.createChatCompletion(
                            authorization = authHeader,
                            request = request
                        )

                        if (response.isSuccessful) {
                            val choiceText = response.body()?.choices?.firstOrNull()?.message?.content
                            if (!choiceText.isNullOrBlank()) {
                                val latency = System.currentTimeMillis() - callStart
                                if (keyEntity.id > 0) apiKeyDao.recordSuccess(keyEntity.id)
                                logDao.insertLog(
                                    ActivityLogEntity(
                                        type = "AI",
                                        title = "تولید پاسخ با DeepSeek ($targetModel)",
                                        description = "پاسخ با مدل $targetModel و کلید ${keyEntity.name} در $latency میلی‌ثانیه دریافت شد.",
                                        status = "SUCCESS"
                                    )
                                )
                                return@withContext AiResult.Success(
                                    text = choiceText.trim(),
                                    keyName = keyEntity.name,
                                    latencyMs = latency,
                                    provider = "DEEPSEEK"
                                )
                            }
                        } else {
                            val code = response.code()
                            lastErrorCode = code
                            val errorBody = response.errorBody()?.string()
                            val friendlyMsg = DeepSeekClient.parseHttpError(code, errorBody)
                            lastErrorMessage = friendlyMsg
                            if (keyEntity.id > 0) {
                                if (code == 429) apiKeyDao.recordRateLimit(keyEntity.id, friendlyMsg)
                                else apiKeyDao.recordError(keyEntity.id, friendlyMsg)
                            }
                            continue
                        }
                    } catch (e: Exception) {
                        val friendlyEx = DeepSeekClient.parseException(e)
                        lastErrorMessage = friendlyEx
                        if (keyEntity.id > 0) apiKeyDao.recordError(keyEntity.id, friendlyEx)
                        continue
                    }
                }
            }
        }

        return@withContext AiResult.Error(
            message = lastErrorMessage,
            rawError = "All available API keys failed",
            code = lastErrorCode
        )
    }

    suspend fun testApiKey(
        apiKey: String,
        model: String? = null,
        provider: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        val resolvedProvider = when {
            provider.equals("OPENAI", ignoreCase = true) || trimmedKey.startsWith("sk-proj-") -> "OPENAI"
            provider.equals("AIML", ignoreCase = true) || (trimmedKey.length == 32 && !trimmedKey.startsWith("sk-")) -> "AIML"
            provider.equals("GEMINI", ignoreCase = true) || trimmedKey.startsWith("AIza") -> "GEMINI"
            else -> "DEEPSEEK"
        }

        when (resolvedProvider) {
            "OPENAI" -> {
                val targetModel = if (!model.isNullOrBlank() && model.startsWith("gpt", ignoreCase = true)) model else "gpt-4o-mini"
                try {
                    val authHeader = if (trimmedKey.startsWith("Bearer ", ignoreCase = true)) trimmedKey else "Bearer $trimmedKey"
                    val request = DeepSeekRequest(
                        model = targetModel,
                        messages = listOf(DeepSeekMessage(role = "user", content = "سلام! در یک کلمه پاسخ بده: آماده")),
                        maxTokens = 25
                    )
                    val response = OpenAiClient.apiService.createChatCompletion(authHeader, request)
                    if (response.isSuccessful) {
                        val text = response.body()?.choices?.firstOrNull()?.message?.content
                        if (!text.isNullOrBlank()) Result.success(text.trim())
                        else Result.failure(Exception("پاسخ دریافتی خالی بود."))
                    } else {
                        Result.failure(Exception(OpenAiClient.parseHttpError(response.code(), response.errorBody()?.string())))
                    }
                } catch (e: Exception) {
                    Result.failure(Exception(OpenAiClient.parseException(e)))
                }
            }

            "AIML" -> {
                val targetModel = if (!model.isNullOrBlank()) model else "openai/gpt-5-5"
                try {
                    val authHeader = if (trimmedKey.startsWith("Bearer ", ignoreCase = true)) trimmedKey else "Bearer $trimmedKey"
                    val request = DeepSeekRequest(
                        model = targetModel,
                        messages = listOf(DeepSeekMessage(role = "user", content = "پاسخ یک کلمه‌ای: آماده")),
                        maxTokens = 25
                    )
                    val response = AimlClient.apiService.createChatCompletion(authHeader, request)
                    if (response.isSuccessful) {
                        val text = response.body()?.choices?.firstOrNull()?.message?.content
                        if (!text.isNullOrBlank()) Result.success(text.trim())
                        else Result.failure(Exception("پاسخ دریافتی خالی بود."))
                    } else {
                        Result.failure(Exception(AimlClient.parseHttpError(response.code(), response.errorBody()?.string())))
                    }
                } catch (e: Exception) {
                    Result.failure(Exception(AimlClient.parseException(e)))
                }
            }

            "GEMINI" -> {
                val cleanKey = trimmedKey.removeSurrounding("\"").removeSurrounding("'").removePrefix("Bearer ").trim()
                val useRelay = settingsRepo.isGeminiRelayEnabled()
                val relayUrl = settingsRepo.getGeminiRelayUrl()

                val preferredModel = if (!model.isNullOrBlank() && model.startsWith("gemini", ignoreCase = true)) {
                    model.removePrefix("models/").trim()
                } else {
                    "gemini-flash-lite-latest"
                }
                val candidateModels = listOf(preferredModel)

                val request = GeminiRequest(
                    contents = listOf(GeminiContent(role = "user", parts = listOf(GeminiPart(text = "پاسخ کوتاه تک‌کلمه‌ای بده: آنلاین")))),
                    generationConfig = GeminiConfig(maxOutputTokens = 20)
                )

                var lastException: Exception? = null
                var successfulModel: String? = null
                var responseText: String? = null
                var viaRelaySuccess = false

                for (targetModel in candidateModels) {
                    try {
                        if (useRelay && relayUrl.isNotBlank()) {
                            val relayResult = GeminiRelayBridge.generateContentViaRelay(
                                relayUrl = relayUrl,
                                model = targetModel,
                                apiKey = cleanKey,
                                geminiRequest = request
                            )
                            if (relayResult.isSuccess) {
                                val text = relayResult.getOrNull()?.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                                if (!text.isNullOrBlank()) {
                                    successfulModel = targetModel
                                    responseText = text.trim()
                                    viaRelaySuccess = true
                                    break
                                }
                            } else {
                                lastException = Exception(relayResult.exceptionOrNull()?.message)
                            }
                        }

                        // Direct fallback or primary if relay disabled
                        val response = GeminiClient.apiService.generateContent(targetModel, cleanKey, request)
                        if (response.isSuccessful) {
                            val text = response.body()?.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                            if (!text.isNullOrBlank()) {
                                successfulModel = targetModel
                                responseText = text.trim()
                                break
                            }
                        } else {
                            val code = response.code()
                            val errStr = GeminiClient.parseHttpError(code, response.errorBody()?.string())
                            lastException = Exception(errStr)
                            if (code == 404 || code == 503) {
                                continue
                            } else {
                                break
                            }
                        }
                    } catch (e: Exception) {
                        lastException = Exception(GeminiClient.parseException(e))
                        break
                    }
                }

                if (!responseText.isNullOrBlank()) {
                    val viaStr = if (viaRelaySuccess) "بدون فیلترشکن از طریق رله هاست" else "مستقیم"
                    Result.success("آماده پاسخگویی ($viaStr - مدل: $successfulModel) -> $responseText")
                } else {
                    Result.failure(lastException ?: Exception("عدم برقراری اتصال به سرور Gemini"))
                }
            }

            else -> {
                // DEEPSEEK
                val targetModel = if (!model.isNullOrBlank() && !model.contains("flash")) model else "deepseek-chat"
                try {
                    val authHeader = if (trimmedKey.startsWith("Bearer ", ignoreCase = true)) trimmedKey else "Bearer $trimmedKey"
                    val request = DeepSeekRequest(
                        model = targetModel,
                        messages = listOf(DeepSeekMessage(role = "user", content = "پاسخ کوتاه تک‌کلمه‌ای بده: آنلاین")),
                        maxTokens = 25
                    )
                    val response = DeepSeekClient.apiService.createChatCompletion(authHeader, request)
                    if (response.isSuccessful) {
                        val text = response.body()?.choices?.firstOrNull()?.message?.content
                        if (!text.isNullOrBlank()) Result.success(text.trim())
                        else Result.failure(Exception("پاسخ دریافتی از سرور DeepSeek خالی بود."))
                    } else {
                        Result.failure(Exception(DeepSeekClient.parseHttpError(response.code(), response.errorBody()?.string())))
                    }
                } catch (e: Exception) {
                    Result.failure(Exception(DeepSeekClient.parseException(e)))
                }
            }
        }
    }

    companion object {
        fun maskKey(key: String): String {
            if (key.length <= 8) return "****"
            return key.take(6) + "..." + key.takeLast(4)
        }
    }
}

