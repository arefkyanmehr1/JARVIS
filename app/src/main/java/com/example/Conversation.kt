package com.example

import com.example.data.repository.AiResult
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val turns = Mutex()

suspend fun JarvisApplication.converse(text: String, voice: Boolean = false): AiResult = turns.withLock {
    val history = chatRepository.getRecentMessages(limit = 16)
        .filterNot { it.isError }.reversed().map {
            (if (it.sender == "USER") "user" else "model") to it.content.take(1500)
        }
    chatRepository.insertUserMessage(text)
    val instruction = buildString {
        appendLine("تو جارویس، دستیار صاحب گوشی هستی. به زبان و با لحن متناسب با بافت گفتگو جواب بده. در درد دل اول گوش بده. اقدام یا ذخیره‌ای که انجام نشده را ادعا نکن.")
        if (voice) appendLine("برای شنیدن، کوتاه و بدون نشانه‌گذاری نمایشی جواب بده.")
        appendLine(memoryRepository.getMemoryContextString(40, text, personal = true))
    }
    val result = try {
        withTimeoutOrNull(if (voice) 18000L else 45000L) {
            aiRepository.generateResponse(text, history, instruction)
        } ?: AiResult.Error("زمان پاسخ تمام شد. دوباره امتحان کن.", "timeout")
    } catch (e: CancellationException) { throw e }
      catch (_: Exception) { AiResult.Error("ارتباط با مدل برقرار نشد.", "network") }
    currentCoroutineContext().ensureActive()
    when (result) {
        is AiResult.Success -> chatRepository.insertJarvisMessage(result.text)
        is AiResult.Error -> chatRepository.insertJarvisMessage(result.message, true)
    }
    result
}
