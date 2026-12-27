package com.example.archive

import android.app.KeyguardManager
import android.Manifest
import android.content.pm.PackageManager
import com.example.JarvisApplication
import com.example.ui.screens.normalized
import kotlinx.coroutines.*

internal const val LOCAL_PREFIX="حافظهٔ پیامک • "
private val lastMessage=Regex("""(?:آخرین|اخرین|آخرین بار|اخرین بار)\s*پیام(?:ک)?(?:م|ی|مو| ها)?\b|پیام(?:ک)? آخر""")
internal fun wantsSingleMessage(q: String) = lastMessage.containsMatchIn(q) &&
    !Regex("مکالمه|گفتگو|گفت و گو|موضوع|خلاصه|درباره|در\\s*مورد").containsMatchIn(q)
internal fun directionOf(q: String): Boolean? = when {
    Regex("پیام(?:ک)?م\\b|پیام(?:ک)? به |ارسالی|فرستادم|دادم|چی گفتم|ارسال کردم").containsMatchIn(q) -> true
    Regex("پیام(?:ک)? از |دریافتی|بهم گفت|بهم چی|چی گفت|برام فرستاد|بهم داد|فرستاد|چی نوشت|به من داد").containsMatchIn(q) -> false
    else -> null
}
internal fun Index.singleMessage(filter: Filter): String {
    val hit = find(filter,1).firstOrNull() ?: return "پیامی با این مشخصات پیدا نشد."
    if (blocked.containsMatchIn(hit.body)) return "برای دیدن پیام حساس، بخش پیامک را باز کن."
    rememberPage(filter,1,hit.time)
    return hit.who+" • "+hit.time+"\n"+hit.body
}
internal fun Index.lastFor(text: String): String? {
    val q = normalized(text)
    if (!wantsSingleMessage(q)) return null
    val matches = directory().mentionedIn(q)
    if (matches.size>1) return "چند مخاطب مطابق‌اند. نام کامل یا شماره را بنویس."
    val contact = matches.singleOrNull()?.contact ?: return null
    return singleMessage(Filter(person=contact.peer,sent=directionOf(q)))
}

internal fun localAccessIssue(app:JarvisApplication):String? = when {
    app.getSystemService(KeyguardManager::class.java).isDeviceLocked->"برای مشاهدهٔ آرشیو قفل گوشی را باز کن."
    app.checkSelfPermission(Manifest.permission.READ_SMS)!=PackageManager.PERMISSION_GRANTED->"مجوز خواندن پیامک خاموش است. در بخش پیامک روی «تحلیل و دریافت تمام پیامک‌ها» بزن."
    else->null
}

internal fun localArchiveReady(app:JarvisApplication):Boolean =
    localAccessIssue(app)==null && Imports.prefs(app).getBoolean("ready",false)

private val retry=Regex("""(الان چی|حالا چی|دوباره چک کن|(?:الان |حالا )?(?:دسترسی|مجوز)(?: رو)? دادم|دوباره بررسی کن)[؟?!. ]*""")
internal fun smsTurn(text:String,previousUsers:List<String>):String {
    if(!retry.matches(normalized(text))) return text
    val previous=previousUsers.firstOrNull { !retry.matches(normalized(it)) } ?: return text
    return if(smsIntent(previous)) previous else text
}
internal val recallIntent=Regex("پیام|پيام|اس ام اس|مسیج|sms|آرشیو|ارشیو|مکالمه|گفتگو|گفت و گو|صحبت کرد|حرف زد|چی گفت|بهم گفته|چی نوشت|دعوام شد|ازم ناراحت شد|ازم پول گرفت|ماشینمو خرید|طلبم|قرار داشتیم|ادامه پیام|قدیمی تر|کی بود که|برام فرستاد|چت|شماره.*(پیدا|گم)|(پیدا|گم).*شماره|بگرد|پیدا کن",RegexOption.IGNORE_CASE)
internal fun smsIntent(text:String)=archiveQuestion(text) || Regex("آخرین پیام|اخرین پیام|پیام آخر|پیامک آخر|پیامم به|پیامک هام|پیام های|آخرین مکالمه|پیام هایم|پیامک های|پیامام|پیام هام|پیامک از|پیام از|پیامک.*دسترسی|دسترسی.*پیام|پارسال این موقع.*پیام|آخرین گفتگو|آخرین گفت و گو|مکالمه من و|گفتگو من و|دیروز.*(مکالمه|گفتگو|پیام)|(مکالمه|گفتگو|پیام).*دیروز|فلان روز.*(مکالمه|گفتگو|پیام)").containsMatchIn(normalized(text))

