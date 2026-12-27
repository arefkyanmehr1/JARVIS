package com.example.archive

import com.example.ui.screens.Hit
import java.util.Calendar

private val groups=listOf(
    listOf("ماشین","خودرو","اتومبیل","تعمیرگاه","مکانیک","تعمیرکار"),
    listOf("بدهی","طلب","قرض","بدهکار","طلبکار"),
    listOf("پول","پرداخت","واریز","مبلغ","تومان","تومن","ریال"),
    listOf("دعوا","بحث","اختلاف","قهر","دلخوری","ناراحت"),
    listOf("قرار","جلسه","ملاقات"),
    listOf("خرید","خریدار","فروش","فروخت"),
    listOf("بلیط","بلیت"),listOf("شماره","تلفن","موبایل")
)
internal fun synonyms(w:String)=groups.firstOrNull {w in it} ?: listOf(w)
internal fun topic(q:String):String {
    val words=q.split(Regex("""[^\p{L}]+"""))
    if("شماره" in words) return "شماره"
    return groups.flatten().firstOrNull { w->words.any {it==w || it==w+"م" || it==w+"مو" || it==w+"مون" || it==w+"مونو"} }.orEmpty()
}
internal data class SearchPage(val filter:Filter,val next:Int,val time:String,val expires:Long)
internal fun Index.rememberPage(f:Filter,next:Int,time:String) {
    val expires=System.currentTimeMillis()+10800000L
    page=SearchPage(f,next,time,android.os.SystemClock.elapsedRealtime()+10800000L)
    val filterJson=org.json.JSONObject().put("person",f.person).put("word",f.word)
        .put("from",f.from ?: org.json.JSONObject.NULL).put("until",f.until ?: org.json.JSONObject.NULL)
        .put("last",f.last).put("sent",f.sent ?: org.json.JSONObject.NULL).toString()
    writableDatabase.execSQL("DELETE FROM sessions")
    writableDatabase.execSQL("INSERT INTO sessions(filter,next,last_ts,created) VALUES(?,?,?,?)",
        arrayOf(filterJson,next.toString(),time,expires.toString()))
}
internal fun Index.currentPage():SearchPage? {
    page?.takeIf {android.os.SystemClock.elapsedRealtime()<it.expires}?.let { return it }
    val db=readableDatabase
    val row=db.rawQuery("SELECT filter,next,last_ts,created FROM sessions ORDER BY id DESC LIMIT 1",null).use { c ->
        if(!c.moveToNext()) return null
        val created=c.getLong(3)
        if(created<System.currentTimeMillis()) { writableDatabase.execSQL("DELETE FROM sessions"); return@use null }
        val obj=org.json.JSONObject(c.getString(0))
        val sent=if(obj.isNull("sent")) null else obj.getBoolean("sent")
        val f=Filter(obj.optString("person"),obj.optString("word"),
            if(obj.isNull("from")) null else obj.getLong("from"),
            if(obj.isNull("until")) null else obj.getLong("until"),
            obj.optBoolean("last"),sent)
        SearchPage(f,c.getInt(1),c.getString(2),android.os.SystemClock.elapsedRealtime()+(created-System.currentTimeMillis()))
    }
    page=row
    return row
}
internal val follow=Regex("""^(?:خب\s+|و\s+|پس\s+)*(قبلیش|بعدیش|قبلش|بعدش|ادامه|قدیمی تر|بعدی|پیام بعدی|پیام قبلی|بقیه|پیش از اون|(?:یک|دو|سه|چهار|\d+) (?:ماه|روز|سال) قبلش)(?:\s|[؟?!،.]|$)""")
internal fun shifted(p:SearchPage,q:String):Filter? {
    val match=Regex("""(یک|دو|سه|چهار|\d+) (ماه|روز|سال) قبلش""").find(q) ?: return null
    val n=match.groupValues[1].toIntOrNull() ?: listOf("","یک","دو","سه","چهار").indexOf(match.groupValues[1])
    val c=android.icu.util.Calendar.getInstance(android.icu.util.ULocale("fa_IR@calendar=persian"))
    c.timeInMillis=p.filter.from ?: solarFormat().parse(p.time)?.time ?: return null
    c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0)
    val field=when(match.groupValues[2]){"ماه"->Calendar.MONTH;"سال"->Calendar.YEAR;else->Calendar.DATE}
    if(field!=Calendar.DATE)c.set(Calendar.DATE,1)
    if(field==Calendar.YEAR)c.set(Calendar.MONTH,0)
    c.add(field,-n.coerceIn(1,120))
    val start=c.timeInMillis
    c.add(field,1)
    return Filter(person=p.filter.person,from=start,until=c.timeInMillis)
}
internal data class Slice(val rows:List<Hit>,val next:Int,val more:Boolean)
internal fun Index.readPage(f:Filter,start:Int,size:Int):Slice {
    val rows=mutableListOf<Hit>()
    var offset=start
    var chars=0
    var last:Long?=null
    val fmt=solarFormat()
    while(true) {
        val batch=find(f.copy(last=false),128,offset)
        for(hit in batch) {
            if(f.last) {
                val t=fmt.parse(hit.time)?.time
                if(t!=null && last!=null && last-t>21600000L) return Slice(rows,offset,false)
                last=t
            }
            if(!blocked.containsMatchIn(hit.body)) {
                if(rows.size>=size || chars+hit.body.take(600).length+hit.who.length+40>23500) return Slice(rows,offset,true)
                rows+=hit
                chars+=hit.body.take(600).length+hit.who.length+40
            }
            offset++
        }
        if(batch.size<128) return Slice(rows,offset,false)
    }
}

internal val eventWords=mapOf(
    "مالی" to Regex("واریز|قرض|بدهی|طلبکار|تومان|تومن|پرداخت|ریال|کارت به کارت"),
    "قرار" to Regex("قرار |جلسه|ملاقات|وقت دکتر|رزرو"),
    "سفر" to Regex("سفر|بلیت|بلیط|پرواز|هتل|قطار"),
    "خودرو" to Regex("ماشین|خودرو|مکانیک|تعمیرگاه"),
    "اختلاف" to Regex("دعوا|ناراحت|قهر|دلخور|معذرت|ببخشید"),
    "کار" to Regex("قرارداد|پروژه|شرکت|حقوق|استخدام")
)
internal class PeriodSummary {
    var total=0
    var sent=0
    private val categories=mutableMapOf<String,Int>()
    fun add(text:String,outgoing:Boolean) {
        total++
        if(outgoing) sent++
        for((name,pattern) in eventWords) if(pattern.containsMatchIn(text)) categories[name]=(categories[name] ?: 0)+1
    }
    fun merge(other:PeriodSummary) {
        total+=other.total
        sent+=other.sent
        for((name,n) in other.categories) categories[name]=(categories[name] ?: 0)+n
    }
    fun describe()="ارسال $sent، دریافت "+(total-sent)+" • نشانه‌های متنی: "+
        categories.entries.sortedByDescending {it.value}.joinToString("، ") {it.key+" "+it.value}.ifBlank {"—"}
}

internal fun conversationSummary(rows: List<Hit>, more: Boolean): String {
    val topics = eventWords.mapValues { (_, pattern) -> rows.count { pattern.containsMatchIn(it.body) } }
        .filterValues { it>0 }.entries.sortedByDescending { it.value }.take(3).map { it.key }
    val common = setOf("سلام","باشه","ممنون","مرسی","خوبی","حتما","حتماً","فردا","امروز","دارم",
        "داریم","داری","کردم","کردی","کنیم","است","برای","اینکه","همین","هستم","می‌کنم","دیگه","خیلی")
    val representative = rows.maxByOrNull { hit ->
        val words = nameWords(hit.body).filter { it.length>=3 && it !in common }.distinct()
        words.size.coerceAtMost(15) + if (topics.any { eventWords[it]!!.containsMatchIn(hit.body) }) 4 else 0
    } ?: return ""
    val sample = representative.body.trim().take(180)
    val part = if (more) "در این بخش از مکالمه" else "در این مکالمه"
    return if (topics.isEmpty()) "$part یکی از پیام‌ها این بود «$sample»."
        else "$part دربارهٔ "+topics.joinToString(" و ")+" صحبت کردید. از متن گفتگو «$sample»."
}
