package com.example.archive

import android.app.KeyguardManager
import android.Manifest
import android.content.pm.PackageManager
import com.example.JarvisApplication
import com.example.ui.screens.normalized
import kotlinx.coroutines.*

internal const val LOCAL_PREFIX="حافظهٔ پیامک • "
private val lastMessage=Regex("""(?:آخرین|اخرین|آخرین بار|اخرین بار)\s*پیام(?:ک)?(?:م|ی|مو| ها)?\b|پیام(?:ک)? آخر""")
private val outgoing=Regex("""پیام(?:ک)?م\b|پیام(?:ک)? به |فرستادم|دادم|ارسالی|ارسال کردم""")
private val incoming=Regex("""پیام(?:ک)? از |دریافتی|برام فرستاد|بهم گفت|بهم داد|فرستاده|به من داد""")
private val family=listOf(setOf("مادرم","مامانم","مادر","مامان"),setOf("پدرم","بابام","پدر","بابا"))
internal fun Index.lastFor(text:String,selectedPeer:String?=null):String? {
    val q=normalized(text)
    if(!lastMessage.containsMatchIn(q) || Regex("دیروز|پارسال|هفته|ماه|خلاصه|پیدا|امروز|سال|قبل از|درباره").containsMatchIn(q.replace("ارسال",""))) return null
    val words=q.split(Regex("[^\\p{L}\\p{N}]+"))
    val aliases=family.firstOrNull {group->words.any {it in group}}
    val label=resolve(q) ?: words.firstOrNull {it.length>=7 && it.all(Char::isDigit)}
    val keys=when {
        selectedPeer!=null->listOf(selectedPeer)
        label!=null->matchingPeople(label)
        aliases!=null->aliases.filter { resolve(it)==it }.flatMap {matchingPeople(it)}.distinct()
        else->return if(ambiguous(q)!=null) "چند مخاطب با این نام دارم. نام کامل یا شماره را بنویس." else null
    }
    if(keys.size!=1) return "برای انتخاب مخاطب، اسم ذخیره‌شده یا شماره‌اش را بنویس."
    val direction=when {
        outgoing.containsMatchIn(q)->true
        incoming.containsMatchIn(q)->false
        else->null
    }
    val filter=Filter(person=keys.single(),sent=direction)
    val hit=find(filter,1).firstOrNull() ?: return "پیامی با این مشخصات پیدا نشد."
    if(blocked.containsMatchIn(hit.body)) return "برای دیدن پیام حساس، بخش پیامک را باز کن."
    rememberPage(filter,1,hit.time)
    return hit.who+" • "+hit.time+"\n"+hit.body
}

internal fun localAccessIssue(app:JarvisApplication):String? = when {
    app.getSystemService(KeyguardManager::class.java).isDeviceLocked->"برای مشاهدهٔ آرشیو قفل گوشی را باز کن."
    app.checkSelfPermission(Manifest.permission.READ_SMS)!=PackageManager.PERMISSION_GRANTED->"مجوز خواندن پیامک خاموش است. در بخش پیامک روی «تحلیل و دریافت تمام پیامک‌ها» بزن."
    else->null
}

internal fun localArchiveReady(app:JarvisApplication):Boolean =
    localAccessIssue(app)==null && Imports.prefs(app).getBoolean("ready",false)

internal suspend fun JarvisApplication.localAnswer(text:String,selectedPeer:String?=null):String?=withContext(Dispatchers.IO) {
    val q=normalized(text)
    val status=q.contains("دسترسی") || q.contains("مجوز")
    if(!status && !lastMessage.containsMatchIn(q)) return@withContext null
    if(!smsIntent(q) && !(status && retry.matches(q))) return@withContext null
    val lock=getSystemService(KeyguardManager::class.java)
    fun permitted()= !lock.isDeviceLocked && checkSelfPermission(Manifest.permission.READ_SMS)==PackageManager.PERMISSION_GRANTED
    if(!permitted()) return@withContext "قفل گوشی و مجوز خواندن پیامک را بررسی کن."
    val prefs=Imports.prefs(this@localAnswer)
    if(!prefs.getBoolean("ready",false)) return@withContext Imports.progress.value.ifBlank {"از بخش پیامک «تحلیل و دریافت تمام پیامک‌ها» را بزن."}
    if(status) return@withContext "آرشیو روی گوشی آماده است. ${index.count()} پیام در حافظه دارم. نام مخاطب را بگو."
    if(dateRangeSafe(q) || topic(q).isNotEmpty()) return@withContext null
    val answer=index.lastFor(q,selectedPeer)
    if(!permitted()) return@withContext "دسترسی به پیامک بسته شد."
    answer
}

private val retry=Regex("""(الان چی|حالا چی|دوباره چک کن|(?:الان |حالا )?(?:دسترسی|مجوز)(?: رو)? دادم|دوباره بررسی کن)[؟?!. ]*""")
internal fun smsTurn(text:String,previousUsers:List<String>):String {
    if(!retry.matches(normalized(text))) return text
    val previous=previousUsers.firstOrNull { !retry.matches(normalized(it)) } ?: return text
    return if(smsIntent(previous)) previous else text
}
internal val recallIntent=Regex("پیام|پيام|اس ام اس|مسیج|sms|آرشیو|ارشیو|مکالمه|گفتگو|گفت و گو|صحبت کرد|حرف زد|چی گفت|بهم گفته|چی نوشت|دعوام شد|ازم ناراحت شد|ازم پول گرفت|ماشینمو خرید|طلبم|قرار داشتیم|ادامه پیام|قدیمی تر|کی بود که|برام فرستاد|چت|شماره.*(پیدا|گم)|(پیدا|گم).*شماره|بگرد|پیدا کن",RegexOption.IGNORE_CASE)
internal fun smsIntent(text:String)=archiveQuestion(text) || Regex("آخرین پیام|اخرین پیام|پیام آخر|پیامک آخر|پیامم به|پیامک هام|پیام های|آخرین مکالمه|پیام هایم|پیامک های|پیامام|پیام هام|پیامک از|پیام از|پیامک.*دسترسی|دسترسی.*پیام|پارسال این موقع.*پیام|آخرین گفتگو|آخرین گفت و گو|مکالمه من و|گفتگو من و|دیروز.*(مکالمه|گفتگو|پیام)|(مکالمه|گفتگو|پیام).*دیروز|فلان روز.*(مکالمه|گفتگو|پیام)").containsMatchIn(normalized(text))

private fun dateRangeSafe(q:String)=runCatching {dateRange(q)!=null}.getOrDefault(true)
