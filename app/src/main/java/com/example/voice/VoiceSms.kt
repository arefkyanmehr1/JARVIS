package com.example.voice

import android.app.KeyguardManager
import com.example.JarvisApplication
import com.example.archive.ArchiveTools
import com.example.archive.runArchiveTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal class VoiceSms(val app: JarvisApplication) {
    companion object {
        val latest = MutableStateFlow<List<String>>(emptyList())
        val definition: JSONArray get() = JSONArray().put(JSONObject().put("functionDeclarations",
            JSONArray(ArchiveTools.specs.map { s ->
                JSONObject().put("name", s.name).put("description", s.description)
                    .put("parameters", JSONObject().put("type", "OBJECT")
                        .put("properties", JSONObject(s.properties.mapValues { (_, v) -> JSONObject(v) }))
                        .put("required", JSONArray(s.required)))
            })))
    }
    fun allowed() = app.checkSelfPermission(android.Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
        app.getSharedPreferences("voice",0).getBoolean("searchSms",false) &&
        !app.getSystemService(KeyguardManager::class.java).isDeviceLocked
    suspend fun answer(calls: JSONArray): String {
        val responses = JSONArray()
        for (i in 0 until calls.length()) {
            val call = calls.getJSONObject(i)
            val result = try {
                require(i < 6 && allowed()) { "ابزار فعال نیست یا سقف درخواست همزمان پر شده" }
                val name = call.optString("name")
                require(ArchiveTools.specs.any { it.name == name }) { "ابزار ناشناخته" }
                val args = call.optJSONObject("args") ?: JSONObject()
                val output = JSONObject(withContext(Dispatchers.IO) { app.runArchiveTool(name, args) })
                if (output.optString("status") == "ok" && output.has("messages")) {
                    latest.value = output.optJSONArray("messages")?.let { arr ->
                        (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("body") }
                    } ?: emptyList()
                }
                output.put("calendar", "Persian")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (e: IllegalArgumentException) { JSONObject().put("status", "invalid_arguments").put("message", e.message) }
              catch (_: Exception) { JSONObject().put("status", "search_error").put("message", "خطای جستوجوی محلی. درباره مجوز حدس نزن.") }
            responses.put(JSONObject().put("name", call.optString("name")).put("id", call.optString("id")).put("response", result))
        }
        return JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses)).toString()
    }
}
