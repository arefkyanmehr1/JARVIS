package com.example.archive

import android.database.sqlite.SQLiteDatabase
import com.example.ui.screens.normalized

internal fun profileSchema(db:SQLiteDatabase) {
    db.execSQL("CREATE TABLE evidence(peer TEXT,alias TEXT,mid INTEGER,sent INTEGER,PRIMARY KEY(peer,mid))")
    db.execSQL("CREATE INDEX evidence_name ON evidence(alias,peer)")
    db.execSQL("CREATE TABLE decisions(peer TEXT,alias TEXT,accepted INTEGER,PRIMARY KEY(peer,alias))")
    db.execSQL("CREATE TABLE daily(peer TEXT,day TEXT,hints TEXT,PRIMARY KEY(peer,day))")
    db.execSQL("INSERT OR IGNORE INTO dirty SELECT peer FROM people")
}
internal fun solarFormat()=android.icu.text.SimpleDateFormat("yyyy/MM/dd HH:mm",android.icu.util.ULocale("fa_IR@calendar=persian"))
private val intro=Regex("""^(?:سلام\s+)?(?:من\s+)?(\p{L}{3,18})\s+(?:هستم|هستمش)(?:\s|$)""")
private val shortIntro=Regex("""^(?:سلام\s+)?(?:من\s+)?(\p{L}{3,16})م\s+(?:این\s+)?(?:شماره جدید|شماره مو|شمارمو)""")
private val greeting=Regex("""^(?:سلام\s+)?(\p{L}{3,18})\s+(?:جان|جون)(?:\s|$)""")
internal fun identityHint(body:String,sent:Boolean):String? {
    val s=normalized(body.take(160)).replace(Regex("""[^\p{L}]+""")," ").trim()
    val name=(if(sent) greeting.find(s) else intro.find(s) ?: shortIntro.find(s))?.groupValues?.get(1)
    return name?.takeUnless {it in setOf("خوب","خونه","آماده","اماده","مامور","اینجا","منتظر","سلام","شرکت","موافق","باشه","عزیز","فردا","کجا","سرکار")}
}
internal data class Suggestion(val peer:String,val alias:String,val count:Int,val sample:String,val state:Int)
internal fun Index.suggestions(all:Boolean=false):List<Suggestion> {
    val out=mutableListOf<Suggestion>()
    readableDatabase.rawQuery("""SELECT e.peer,e.alias,count(*),max(m.body),coalesce(d.accepted,-1)
        FROM evidence e JOIN msg m ON e.mid=m.id
        LEFT JOIN decisions d ON e.peer=d.peer AND e.alias=d.alias
        WHERE (d.accepted IS NULL OR ?) AND NOT EXISTS
        (SELECT 1 FROM aliases a WHERE a.peer=e.peer AND a.alias=e.alias AND d.accepted IS NULL)
        GROUP BY e.peer,e.alias HAVING min(e.sent)=0 OR count(*)>=2
        ORDER BY coalesce(d.accepted,-1),count(*) DESC""",arrayOf(if(all)"1" else "0")).use { c ->
        while(c.moveToNext()) out+=Suggestion(c.getString(0),c.getString(1),c.getInt(2),c.getString(3).take(100),c.getInt(4))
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
