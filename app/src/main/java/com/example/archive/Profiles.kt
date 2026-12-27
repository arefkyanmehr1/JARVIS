package com.example.archive

import android.database.sqlite.SQLiteDatabase
import com.example.ui.screens.normalized

internal fun profileSchema(db:SQLiteDatabase) {
    db.execSQL("CREATE TABLE evidence(peer TEXT,alias TEXT,mid INTEGER,sent INTEGER,weight INTEGER NOT NULL DEFAULT 1,PRIMARY KEY(peer,mid))")
    db.execSQL("CREATE INDEX evidence_name ON evidence(alias,peer)")
    db.execSQL("CREATE TABLE decisions(peer TEXT,alias TEXT,accepted INTEGER,PRIMARY KEY(peer,alias))")
    db.execSQL("CREATE TABLE daily(peer TEXT,day TEXT,hints TEXT,PRIMARY KEY(peer,day))")
    db.execSQL("INSERT OR IGNORE INTO dirty SELECT peer FROM people")
}
internal fun sessionSchema(db:SQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS sessions(id INTEGER PRIMARY KEY AUTOINCREMENT,filter TEXT NOT NULL,next INTEGER NOT NULL,last_ts INTEGER NOT NULL,created INTEGER NOT NULL)")
    db.execSQL("CREATE TABLE IF NOT EXISTS events(peer TEXT NOT NULL,mid INTEGER NOT NULL,day TEXT NOT NULL,category TEXT NOT NULL,PRIMARY KEY(mid,category))")
    val hasWeight=db.rawQuery("PRAGMA table_info(evidence)",null).use { c ->
        generateSequence { if(c.moveToNext()) c.getString(1) else null }.any { it=="weight" }
    }
    if(!hasWeight) db.execSQL("ALTER TABLE evidence ADD COLUMN weight INTEGER NOT NULL DEFAULT 1")
}
internal fun solarFormat()=android.icu.text.SimpleDateFormat("yyyy/MM/dd HH:mm",android.icu.util.ULocale("fa_IR@calendar=persian"))
private val intro=Regex("""(?:سلام\s+|درود\s+|هی\s+)?(?:من\s+)?(\p{L}{3,18})\s+(?:هستم|هستمش)(?:\s|$|[،.])""")
private val shortIntro=Regex("""(?:سلام\s+)?(?:من\s+)?(\p{L}{3,16})م\s+(?:اسمم|نامم|این\s+)?(?:شماره|شمارمو|شمارهمو|شماره جدید)[^\n]{0,40}""")
private val myName=Regex("""(?:اسمم|نامم)\s+(\p{L}{3,18})\s*(?:است|هست|م)\b""")
private val greeting=Regex("""(?:سلام\s+|درود\s+)?(\p{L}{3,18})\s*(?:جان|جون|عزیز)(?:\s|$|[،.])""")
private val address=Regex("""(?:^|[.؟!\n]\s*)(\p{L}{3,18})[،,\s]+(?:رسیدی|خبر بده|چطوری|چطوری|کجایی|خونه|سرکار)(?:\s|$|[،.])""")
private val signature=Regex("""(?:با تشکر|سپاس|متشکرم|عشق|دوستت)\s*[،,\s]+(\p{L}{3,18})\s*$""")
private val stopNames=setOf("خوب","خونه","آماده","اماده","مامور","اینجا","منتظر","سلام","شرکت","موافق","باشه","عزیز","فردا","کجا","سرکار","ممنون","تشکر","لطفا","حالا","الان","بعدش","چیزی","همه","کسی","چطور","چطوری","برای","عنوان","پیام","موبایل","تلفن","شماره","امروز","دیروز","فردا")
internal fun identityHints(body:String,sent:Boolean):List<Pair<String,Int>> {
    val s=normalized(body.take(320)).replace(Regex("""[^\p{L}\s،.؟!]+""")," ").trim()
    val found= LinkedHashMap<String,Int>()
    fun add(name:String,weight:Int) {
        val clean=name.trim()
        if(clean.length in 3..18 && clean !in stopNames) found[clean]=maxOf(found[clean] ?: 0,weight)
    }
    if(!sent) {
        intro.find(s)?.let { add(it.groupValues[1],9) }
        shortIntro.find(s)?.let { add(it.groupValues[1],9) }
        myName.find(s)?.let { add(it.groupValues[1],8) }
        signature.find(s)?.let { add(it.groupValues[1],4) }
    } else {
        greeting.find(s)?.let { add(it.groupValues[1],6) }
        address.find(s)?.let { add(it.groupValues[1],6) }
    }
    return found.toList().sortedByDescending { it.second }
}
internal fun identityHint(body:String,sent:Boolean):String?=identityHints(body,sent).firstOrNull()?.first
internal data class Suggestion(val peer:String,val alias:String,val count:Int,val sample:String,val state:Int,val weight:Int=0)
internal fun Index.suggestions(all:Boolean=false):List<Suggestion> {
    val out=mutableListOf<Suggestion>()
    readableDatabase.rawQuery("""SELECT e.peer,e.alias,count(*),max(m.body),coalesce(d.accepted,-1),sum(coalesce(e.weight,1))
        FROM evidence e JOIN msg m ON e.mid=m.id
        LEFT JOIN decisions d ON e.peer=d.peer AND e.alias=d.alias
        WHERE (d.accepted IS NULL OR ?) AND NOT EXISTS
        (SELECT 1 FROM aliases a WHERE a.peer=e.peer AND a.alias=e.alias AND d.accepted IS NULL)
        GROUP BY e.peer,e.alias HAVING min(e.sent)=0 OR count(*)>=2
        ORDER BY coalesce(d.accepted,-1),sum(coalesce(e.weight,1)) DESC""",arrayOf(if(all)"1" else "0")).use { c ->
        while(c.moveToNext()) out+=Suggestion(c.getString(0),c.getString(1),c.getInt(2),c.getString(3).take(100),c.getInt(4),c.getInt(5))
    }
    return out
}
internal fun Index.decide(s:Suggestion,accept:Boolean) {
    val db=writableDatabase
    db.beginTransactionNonExclusive()
    try {
        db.execSQL("INSERT OR REPLACE INTO decisions VALUES(?,?,?)",arrayOf(s.peer,s.alias,if(accept)1 else 0))
        if(accept) db.execSQL("INSERT OR IGNORE INTO aliases VALUES(?,?)",arrayOf(s.peer,s.alias))
        else if(s.state==1) db.execSQL("DELETE FROM aliases WHERE peer=? AND alias=? AND NOT EXISTS (SELECT 1 FROM people WHERE peer=? AND alias=?)",arrayOf(s.peer,s.alias,s.peer,s.alias))
        db.setTransactionSuccessful()
    } finally {db.endTransaction()}
}
internal fun Index.ambiguous(q:String):String? {
    val words=normalized(q).split(Regex("""[^\p{L}\p{N}]+""")).filter {it.length>=3}.toSet()
    val found=mutableMapOf<String,MutableSet<String>>()
    readableDatabase.rawQuery("SELECT peer,alias FROM aliases",null).use {c->
        while(c.moveToNext()) for(w in c.getString(1).split(" ")) if(w in words) found.getOrPut(w){mutableSetOf()}.add(c.getString(0))
    }
    return found.entries.firstOrNull {it.value.size>1}?.key
}
