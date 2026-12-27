package com.example.archive

import android.Manifest
import android.content.pm.PackageManager
import android.provider.Telephony
import com.example.JarvisApplication
import com.example.service.ContactHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Mirrors live SMS traffic into the chat archive immediately, so chat and auto-reply share one truth. */
internal suspend fun JarvisApplication.archiveLiveSms(
    address: String,
    body: String,
    timestamp: Long,
    sent: Boolean
): Unit = withContext(Dispatchers.IO) {
    if (!Imports.enabled(this@archiveLiveSms) && !Imports.prefs(this@archiveLiveSms).getBoolean("ready", false)) return@withContext
    if (body.isBlank()) return@withContext
    val key = dial(address)
    val names = if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
        ContactHelper.getContactName(this@archiveLiveSms, address)?.let { mapOf(key to it) } ?: emptyMap()
    } else emptyMap()
    val id = findTelephonyId(address, body, timestamp) ?: -(System.currentTimeMillis() + (System.nanoTime() % 100000L))
    runCatching {
        index.append(listOf(Row(id, key, body, timestamp, sent)), names, true)
        index.analyze(names)
        Imports.revision.value = System.currentTimeMillis()
    }
}

private fun JarvisApplication.findTelephonyId(address: String, body: String, timestamp: Long): Long? {
    if (checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return null
    return runCatching {
        val variants = linkedSetOf(address, address.filter(Char::isDigit), dial(address))
        val placeholders = variants.joinToString(",") { "?" }
        contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms._ID),
            "address IN ($placeholders) AND body=? AND date=? AND type IN (1,2)",
            (variants.toList() + listOf(body, timestamp.toString())).toTypedArray(),
            Telephony.Sms._ID + " DESC"
        )?.use { c -> if (c.moveToNext()) c.getLong(0) else null }
    }.getOrNull()
}
