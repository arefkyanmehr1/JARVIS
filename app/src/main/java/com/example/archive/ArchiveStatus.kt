package com.example.archive

import android.Manifest
import android.app.KeyguardManager
import android.content.pm.PackageManager
import com.example.JarvisApplication
import com.example.ui.screens.normalized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val marks=Regex("""[\p{Cf}\p{Mn}ـ]""")
private val subject=Regex("پیام|پيام|اساماس|مسیج|sms|آرشیو|ارشیو|سوابقچت|سوابقگفتگو")
private val capability=Regex("دسترسی|دسترسیت|مجوز|اجاز|میتونی.*(ببین|بخون|جستجو|چککن)|میبینی|قابلجستجو|فعاله|وصلی|چندتاپیامکداری|چندپیامکداری")
internal fun archiveQuestion(text:String):Boolean {
    val compact=normalized(text.replace(marks,"")).filter(Char::isLetterOrDigit)
    return subject.containsMatchIn(compact) && capability.containsMatchIn(compact) &&
        !Regex("آخرین|اخرین|دیروز|پارسال|برامپیدا|پیاممبه").containsMatchIn(compact)
}

internal suspend fun JarvisApplication.archiveStatus():String=withContext(Dispatchers.IO) {
    val lock=getSystemService(KeyguardManager::class.java)
    if(lock.isDeviceLocked) return@withContext "برای مشاهدهٔ آرشیو قفل گوشی را باز کن."
    if(checkSelfPermission(Manifest.permission.READ_SMS)!=PackageManager.PERMISSION_GRANTED)
        return@withContext "مجوز خواندن پیامک خاموش است. در بخش پیامک روی «تحلیل و دریافت تمام پیامک‌ها» بزن."
    val prefs=Imports.prefs(this@archiveStatus)
    val count=try {index.count()} catch(_:android.database.SQLException) {
        return@withContext "مجوز فعال است اما خواندن پایگاه داده انجام نشد. آرشیو را حذف نکن."
    }
    if(lock.isDeviceLocked) return@withContext "برای مشاهدهٔ آرشیو قفل گوشی را باز کن."
    val state=when {
        !prefs.getBoolean("ready",false) -> "مجوز فعال است. $count پیام ذخیره شده و تحلیل کامل نشده. "+Imports.progress.value.ifBlank {"از بخش پیامک دریافت را شروع کن."}
        count==0L -> "مجوز فعال است. آرشیو فعلاً خالی است."
        else -> "به $count پیامک ذخیره‌شده روی این گوشی دسترسی دارم."+
            (if(!Imports.enabled(this@archiveStatus)) " همگام‌سازی متوقف است." else "")
    }
    val online=getSharedPreferences("voice",0).getBoolean("searchSms",false)
    val contacts=if(checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED)
        "\nبرای پرسش با نام مخاطب، مجوز مخاطبین را در بخش پیامک فعال کن." else ""
    state+contacts+"\n"+if(!prefs.getBoolean("ready",false) || count==0L) "برای جست‌وجو، دریافت پیامک‌ها باید کامل شود." else if(online)"دسترسی هوش مصنوعی به آرشیو محلی در چت و Live 1 روشن است." else "دسترسی هوش مصنوعی به آرشیو خاموش است؛ پاسخ‌ها فقط از حافظهٔ محلی می‌آیند."
}
