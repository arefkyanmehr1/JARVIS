package com.example.voice

import android.util.Base64
import com.example.JarvisApplication
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.util.concurrent.TimeUnit

object GeminiSpeech {
    fun speaker(app:JarvisApplication):String =
        app.getSharedPreferences("voice",0).getString("speaker","Puck")?.takeIf { it in listOf("Puck","Kore","Charon") } ?: "Puck"

    private val client = OkHttpClient.Builder().callTimeout(9, TimeUnit.SECONDS).build()

    suspend fun synthesize(app: JarvisApplication, text: String): ByteArray? = withContext(Dispatchers.IO) {
        val key = app.apiKeyDao.getActiveKeys().firstOrNull { it.isGemini() } ?: return@withContext null
        val body = JSONObject("""{
            "model":"gemini-3.8-flash-lite-tts","store":false,
            "input":[{"type":"user_input","content":[{"type":"text",
            "annotations":[{"type":"speech_metadata","style":"Natural conversational Iranian Persian. Adapt pacing and emotion to the meaning, warm and understated."}]}]}],
            "response_format":{"type":"audio"},
            "generation_config":{"speech_config":[{"voice":"Charon"}]}
        }""")
        body.getJSONObject("generation_config").getJSONArray("speech_config").getJSONObject(0).put("voice",speaker(app))
        body.getJSONArray("input").getJSONObject(0).getJSONArray("content").getJSONObject(0).put("text",text)
        val request = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/interactions")
            .header("x-goog-api-key",key.apiKey.trim())
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful)
            val steps = JSONObject(response.body!!.string()).getJSONArray("steps")
            for (i in 0 until steps.length()) {
                val parts = steps.getJSONObject(i).optJSONArray("content") ?: continue
                for (j in 0 until parts.length()) {
                    val part = parts.getJSONObject(j)
                    if (part.optString("type") == "audio")
                        return@withContext Base64.decode(part.getString("data"), Base64.DEFAULT)
                }
            }
            null
        }
    }
}
