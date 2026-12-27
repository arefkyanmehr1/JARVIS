package com.example.archive

import com.example.JarvisApplication
import com.example.ui.screens.Hit
import com.example.ui.screens.normalized
import com.example.data.repository.AiResult
import kotlinx.coroutines.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

internal data class RecallResult(val text:String,val direct:Boolean,val question:String?=null,val localText:String=text)

internal fun parseDate(s:String):Long? {
    if(s.isBlank())return null
    require(Regex("\\d{4}-\\d{2}-\\d{2}").matches(s))
    return SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { isLenient=false }.parse(s)!!.time
}
internal fun yearWindow():Pair<Long,Long> {
    val c=android.icu.util.Calendar.getInstance(android.icu.util.ULocale("fa_IR@calendar=persian"))
    c.timeInMillis=startDay()
    c.add(android.icu.util.Calendar.YEAR,-1)
    c.add(android.icu.util.Calendar.DATE,-3)
    val start=c.timeInMillis
    c.add(android.icu.util.Calendar.DATE,7)
    return start to c.timeInMillis
}
internal fun readFilter(a:JSONObject):Filter {
    val from=parseDate(a.optString("day"))
    val to=parseDate(a.optString("endDay")) ?: from
    return Filter(a.optString("person").trim(),a.optString("word").trim(),from,to?.let(::dayAfter),a.optBoolean("latest"),when(a.optString("direction")){"sent"->true;"received"->false;else->null})
}
internal val blocked=Regex("رمز|کد ورود|کد تایید|کد تأیید|verification|one.time|password|otp",RegexOption.IGNORE_CASE)
internal fun excerpt(hits:List<Hit>)=hits.asReversed().joinToString("\n") { it.time+" "+it.who+" • "+it.body.take(600) }.takeLast(24000)

private val persianMonths=listOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")
private val numberWords=mapOf("یک" to 1,"یکی" to 1,"دو" to 2,"سه" to 3,"چهار" to 4,"پنج" to 5,"شش" to 6,"هفت" to 7,"هشت" to 8,"نه" to 9,"ده" to 10,"یازده" to 11,"دوازده" to 12)
private fun wordCount(s:String):Int?=s.toIntOrNull() ?: numberWords[s]
private fun persianStamp(year:Int,month0:Int,day:Int=1):Long {
    val c=android.icu.util.Calendar.getInstance(android.icu.util.ULocale("fa_IR@calendar=persian"))
    c.isLenient=false;c.clear();c.set(year,month0,day,0,0,0)
    return c.timeInMillis
}
private fun currentPersianYear():Int=
    android.icu.util.Calendar.getInstance(android.icu.util.ULocale("fa_IR@calendar=persian")).get(android.icu.util.Calendar.YEAR)
internal fun dateRange(q:String):Pair<Long,Long>? {
    val digits=q.map {if(it.isDigit()) it.digitToInt().digitToChar() else it}.joinToString("")
    val solar=Regex("""((?:13|14)\d{2})[-/](\d{1,2})[-/](\d{1,2})""").find(digits)
    if(solar!=null) {
        val (y,m,d)=solar.destructured
        val start=persianStamp(y.toInt(),m.toInt()-1,d.toInt())
        return start to dayAfter(start)
    }
    val gregorian=Regex("(20\\d{2})[-/](\\d{1,2})[-/](\\d{1,2})").find(q)
    if(gregorian!=null) {
        val stamp=parseDate("%04d-%02d-%02d".format(Locale.US,gregorian.groupValues[1].toInt(),gregorian.groupValues[2].toInt(),gregorian.groupValues[3].toInt())) ?: return null
        val cal=Calendar.getInstance().apply {timeInMillis=stamp}
        return startDayFor(cal) to dayAfter(startDayFor(cal))
    }
    val padded=" "+digits.replace(Regex("""[^\p{L}\d]+""")," ")+" "
    val years=Regex("""(یک|دو|سه|چهار|پنج|شش|هفت|هشت|نه|ده|یازده|دوازده|\d{1,2})\s*سال\s*(?:پیش|قبل)""").find(digits)?.groupValues?.get(1)?.let(::wordCount)
    val delta=years ?: when {
        q.contains("پارسال") || q.contains("سال گذشته") || q.contains("سال قبل")->1
        else->0
    }
    val months=persianMonths.mapIndexed { i,m -> i to m }.filter { padded.contains(" ${it.second} ") || padded.contains(" ${it.second}ماه") }
    if(months.isNotEmpty()) {
        val year=Regex("(14\\d{2})").find(digits)?.value?.toInt()
            ?: currentPersianYear()-delta
        val start=months.first().first
        val day=Regex("""(?:^|\s)(\d{1,2})\s+"""+persianMonths[start]).find(padded)?.groupValues?.get(1)?.toInt()
        if(day!=null) {
            val t=persianStamp(year,start,day)
            return t to dayAfter(t)
        }
        val end=if(months.size>1 && months.last().first>start) months.last().first
        else if(q.contains("ماه بعد") || q.contains("ماه بعدش")) start+1 else start
        return persianStamp(year,start) to persianStamp(year,end+1)
    }
    if(delta>0 && !q.contains("این موقع") && !q.contains("همین موقع")) {
        val y=currentPersianYear()-delta
        return persianStamp(y,0) to persianStamp(y+1,0)
    }
    if(delta>0) {
        val c=android.icu.util.Calendar.getInstance(android.icu.util.ULocale("fa_IR@calendar=persian"))
        c.timeInMillis=startDay()
        c.add(android.icu.util.Calendar.YEAR,-delta)
        c.add(android.icu.util.Calendar.DATE,-3)
        val t=c.timeInMillis
        c.add(android.icu.util.Calendar.DATE,7)
        return t to c.timeInMillis
    }
    val explicit=Regex("""(?:^|\s)سال\s+((?:13|14)\d{2})\b""").find(digits)?.groupValues?.get(1)?.toInt()
    if(explicit!=null) return persianStamp(explicit,0) to persianStamp(explicit+1,0)
    val ago=Regex("(یکی|یک|دو|سه|چهار|پنج|شش|هفت|هشت|نه|ده|یازده|دوازده|\\d{1,3})\\s*(ماه|هفته|روز)\\s*(پیش|قبل)").find(q)
    if(ago!=null) {
        val n=wordCount(ago.groupValues[1])?.coerceIn(1,120) ?: return null
        return when(ago.groupValues[2]) {
            "ماه"->{
                val c=Calendar.getInstance().apply {add(Calendar.MONTH,-n)}
                startDayFor(c) to startDay()
            }
            "هفته"->startDay(-n*7) to startDay()
            else->startDay(-n) to startDay(1-n)
        }
    }
    return when {
        q.contains("پارسال این موقع") || q.contains("سال قبل همین موقع")->yearWindow()
        q.contains("دیروز")->startDay(-1) to startDay()
        q.contains("امروز")->startDay() to startDay(1)
        else->null
    }
}
private fun startDayFor(cal:Calendar)=Calendar.getInstance().apply {
    set(Calendar.YEAR,cal.get(Calendar.YEAR));set(Calendar.MONTH,cal.get(Calendar.MONTH));set(Calendar.DAY_OF_MONTH,cal.get(Calendar.DAY_OF_MONTH))
    set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
}.timeInMillis

private val personalHistory = Regex("کی|چه|چرا|کجا|چقدر|یادته|گفت|نوشت|قول|فرستاد|راجع|درباره|خلاصه|رابطه|تحلیل|دعوا|اختلاف|پول|ناراحت|سال پیش|سال قبل|آمار")
private val asksTopic = Regex("""در\s*مورد|راجع به|درباره|موضوع|خلاصه|صحبت|حرف زد|تحلیل""")
private val moreDetail = Regex("کل |همه|موضوع|درباره|سال پیش|سال قبل|آمار|رابطه|خلاصه|تحلیل|تغییر")
private val singleStep = Regex("قبلش|بعدش|قبلیش|بعدیش|پیام قبلی|پیام بعدی")
private fun queryWord(q: String): String {
    Regex("[«\"]([^»\"]{2,64})[»\"]").find(q)?.let { return it.groupValues[1] }
    val tail = Regex("""(?:در\s*مورد|راجع به|درباره|بابت)\s+(.+)""").find(q)?.groupValues?.get(1)
    if (tail != null) {
        val phrase=nameWords(tail).takeWhile { it !in setOf("با","من","چی","چیه","چه","چیست","چیبود","چیگفت","بود","بوده","گفت","حرف","صحبت","که","در","پیدا","بهم") }
        val keyword=topic(phrase.joinToString(" "))
        if (keyword.isNotBlank()) return keyword
        if (phrase.isNotEmpty()) return phrase.take(4).joinToString(" ")
    }
    return topic(q)
}

private fun Index.chooseContact(
    request: String, candidates: List<ArchiveContact>, range: Pair<Long,Long>?, suggested: Boolean = false
): RecallResult {
    val question = ContactQuestion(request,candidates.map { ContactOption(it.peer,it.label) },
        from=range?.first,until=range?.second,suggested=suggested)
    contactDialog.set(question)
    return RecallResult(question.prompt(),true)
}

private suspend fun JarvisApplication.planFilter(request: String): Filter? {
    val today=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date())
    val plan=withTimeoutOrNull(9000) { aiRepository.generateResponse(request,customSystemInstruction=
        """Today is $today. Extract an explicit phone SMS request as JSON {"person":"","word":"","day":"","endDay":"","latest":false,"direction":""}. Keep the person's spelling as written. Word is a literal topic or empty. Dates are Gregorian yyyy-MM-dd inclusive. Never invent missing fields or names.""") }
    if (plan !is AiResult.Success) return null
    val json = plan.text.substringAfter('{',"").substringBeforeLast('}',"")
    return runCatching { readFilter(JSONObject("{$json}")) }.getOrNull()?.takeIf {
        it.person.isNotBlank() || it.word.isNotBlank()
    }
}

internal suspend fun JarvisApplication.recall(text:String):RecallResult?=withContext(Dispatchers.IO) {
    fun direct(s:String)=RecallResult(s,true)
    var request = text
    var q = normalized(request)
    val dialog = index.contactDialog
    val pending = dialog.active()
    val previous = index.currentPage()
    val followUp = previous != null && follow.containsMatchIn(q)
    val explicit = smsIntent(q) || recallIntent.containsMatchIn(q) || followUp
    if (!localArchiveReady(this@recall)) {
        dialog.set(null)
        index.page=null
        return@withContext if (explicit || pending!=null) direct(archiveStatus()) else null
    }
    if (!explicit && pending==null && !personalHistory.containsMatchIn(q)) return@withContext null
    val contacts = index.directory()
    var selected: ArchiveContact? = null
    var savedRange: Pair<Long,Long>? = null
    if (pending!=null) {
        when (val reply=dialog.reply(pending,text,contacts)) {
            is ContactReply.Prompt -> return@withContext direct(reply.text)
            is ContactReply.Pick -> {
                dialog.set(null)
                selected=contacts.firstOrNull { it.peer==reply.peer }
                    ?: return@withContext direct("این گفتگو دیگر در آرشیو پیدا نشد.")
                request=pending.request
                q=normalized(request)
                if (pending.from!=null && pending.until!=null) savedRange=pending.from to pending.until
            }
            ContactReply.NewRequest -> Unit
        }
    }
    val matches=if(selected==null) contacts.mentionedIn(q) else emptyList()
    val resume=selected==null && followUp && matches.isEmpty()
    if (selected==null && !explicit && matches.isEmpty()) return@withContext null
    val range=try { savedRange ?: dateRange(q) } catch (_:IllegalArgumentException) {
        return@withContext direct("تاریخ معتبر نیست. مثلاً ۱۴۰۳/۰۶/۲۰ را بنویس.")
    } catch (_:java.text.ParseException) {
        return@withContext direct("تاریخ معتبر نیست. مثلاً ۱۴۰۳/۰۶/۲۰ را بنویس.")
    }
    if (matches.size>1) return@withContext index.chooseContact(request,matches.map { it.contact },range)
    val contact=selected ?: matches.singleOrNull()?.contact
    val online=getSharedPreferences("voice",0).getBoolean("searchSms",false)
    val latest=Regex("آخرین|اخرین|جدیدترین|دفعه قبل").containsMatchIn(q)
    val word=queryWord(q)
    var offset=0
    var individual=false
    var session=false
    var filter: Filter
    if (resume && previous!=null) {
        val shifted=shifted(previous,q)
        val earlierSession=Regex("گفتگوی قبلی|مکالمه قبلی").containsMatchIn(q)
        filter=when {
            shifted!=null -> shifted
            earlierSession -> {
                val end=previous.filter.from ?: solarFormat().parse(previous.time)?.time
                Filter(person=previous.filter.person,until=end,last=true)
            }
            else -> previous.filter
        }
        if (shifted==null && !earlierSession) {
            session=previous.session
            offset=previous.next
            individual=singleStep.containsMatchIn(q)
            if (Regex("بعدش|بعدیش|پیام بعدی").containsMatchIn(q)) {
                if (offset<=1) return@withContext direct("در این جست‌وجو پیام جدیدتری نیست.")
                offset-=2
            }
        }
    } else {
        index.page=null
        filter=Filter(contact?.peer.orEmpty(),word,range?.first,range?.second,latest,directionOf(q))
        if (contact==null) {
            val proposals=index.suggestions().groupBy { it.peer }.map { (peer, hints) ->
                ArchiveContact(peer,hints.first().alias,0,hints.mapTo(linkedSetOf()) { it.alias })
            }.mentionedIn(q)
            if (proposals.isNotEmpty())
                return@withContext index.chooseContact(request,proposals.map { it.contact },range,suggested=true)
            val global=word.isNotEmpty() && Regex("پیدا|بگرد|همه|کی بود|چه کسی|کدوم|کدام").containsMatchIn(q)
            if (!global) {
                val planned=if (online && explicit) planFilter(request) else null
                if (planned==null) return@withContext direct("آرشیو آماده است. نام مخاطب یا شماره را همراه سؤالت بنویس.")
                val named=if(planned.person.isBlank()) emptyList() else contacts.matchContacts(planned.person,selecting=true)
                if(planned.person.isNotBlank() && (named.isEmpty() || !q.contains(normalized(planned.person))))
                    return@withContext direct("با این مشخصات مخاطبی پیدا نشد. نام ذخیره‌شده یا شماره را بنویس.")
                if(named.size>1) return@withContext index.chooseContact(request,named.map { it.contact },range)
                filter=planned.copy(person=named.singleOrNull()?.contact?.peer.orEmpty(),
                    from=range?.first ?: planned.from,until=range?.second ?: planned.until,
                    sent=directionOf(q) ?: planned.sent)
            }
        }
    }
    if (filter.person.isBlank() && filter.word.length<2) return@withContext direct("نام یا موضوع دقیق‌تری بگو.")
    if (!resume && wantsSingleMessage(q) && filter.person.isNotBlank()) {
        val answer=index.singleMessage(filter.copy(last=false))
        return@withContext direct(if(localArchiveReady(this@recall)) answer else archiveStatus())
    }
    if (filter.last) {
        filter=index.latestSession(filter) ?: return@withContext direct("در این بازه مکالمه‌ای پیدا نشد.")
        session=true
    }
    val size=if(individual) 1 else if(online) 64 else 32
    val page=index.readPage(filter,offset,size)
    if(!localArchiveReady(this@recall)) return@withContext direct(archiveStatus())
    if(page.rows.isEmpty()) return@withContext direct(if(offset>0)"به پایان نتیجه‌ها رسیدی." else "در این جست‌وجو پیام قابل نمایش پیدا نشد.")
    index.rememberPage(filter,page.next,page.rows.last().time,session)
    val overview=if(!resume && !session && page.more && moreDetail.containsMatchIn(q)) index.digest(filter) else ""
    val header=buildString {
        if (session) append("مکالمهٔ اخیر • ")
        filter.from?.let { append("از "+solarFormat().format(Date(it))+" ") }
        filter.until?.let { append("تا "+solarFormat().format(Date(it-1))+" ") }
        if (!session) append("تطبیق پیش از حذف پیام حساس: "+index.timeline(filter).sumOf {it.second}+" • ")
        append("این بخش: "+page.rows.size+" پیام")
        if(page.more) append(" • برای بخش بعد بگو «ادامه پیام‌ها»")
    }
    val samples=excerpt(page.rows)
    val local=buildString {
        if (!individual && asksTopic.containsMatchIn(q)) appendLine(conversationSummary(page.rows,page.more))
        appendLine(header)
        if(overview.isNotEmpty()) appendLine(overview)
        append(samples)
    }
    if(!localArchiveReady(this@recall)) return@withContext direct(archiveStatus())
    if(!online || resume || (!explicit && selected==null) || Regex("چند تا|چندتا|چند پیام|تعداد").containsMatchIn(q))
        return@withContext direct(local)
    RecallResult(header+"\n"+overview+"\n"+samples,false,request,local)
}
