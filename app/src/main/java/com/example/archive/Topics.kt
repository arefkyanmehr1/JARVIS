package com.example.archive

import android.database.sqlite.SQLiteDatabase
import com.example.ui.screens.normalized

/** Incremental topic hints. One sender at a time, bounded memory even for very long threads. */
internal object Topics {
    private val terms=Regex("""\p{L}{4,28}""")
    private val common=setOf("برای","اینکه","همین","میشه","دارم","داریم","داره","داری","دیگه","خیلی","سلام","هستم","هستش","نیست","کردم","میکنم","باشه","بدون","پیام","فردا","امروز","خودم","شما","چیزی","ممنون")
    fun schema(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE insights(peer TEXT PRIMARY KEY,hints TEXT NOT NULL,outgoing INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE dirty(peer TEXT PRIMARY KEY)")
        db.execSQL("INSERT INTO dirty SELECT peer FROM people")
        db.execSQL("CREATE TRIGGER touch_peer AFTER INSERT ON msg BEGIN INSERT OR IGNORE INTO dirty VALUES(new.peer); END")
    }
    fun update(db:SQLiteDatabase) {
        db.execSQL("DELETE FROM days WHERE peer IN (SELECT peer FROM dirty)")
        db.execSQL("""INSERT INTO days SELECT peer,strftime('%Y%m%d',ts/1000,'unixepoch','localtime'),count(*),max(ts)
            FROM msg WHERE peer IN (SELECT peer FROM dirty) GROUP BY peer,strftime('%Y%m%d',ts/1000,'unixepoch','localtime')""")
        db.execSQL("DELETE FROM evidence WHERE peer IN (SELECT peer FROM dirty)")
        db.execSQL("DELETE FROM daily WHERE peer IN (SELECT peer FROM dirty)")
        db.execSQL("DELETE FROM insights WHERE peer IN (SELECT peer FROM dirty)")
        db.execSQL("DELETE FROM events WHERE peer IN (SELECT peer FROM dirty)")
        val daily=HashMap<String,Int>()
        var day=""
        fun saveDay(peer:String?) {
            if(peer!=null && day.isNotEmpty()) db.execSQL("INSERT OR REPLACE INTO daily VALUES(?,?,?)",
                arrayOf(peer,day,daily.entries.sortedByDescending {it.value}.take(4).joinToString(" · "){it.key}))
            daily.clear()
        }
        val counts=HashMap<String,Int>()
        var sent=0
        var current:String?=null
        db.compileStatement("INSERT OR REPLACE INTO insights VALUES(?,?,?)").use { insert ->
            fun flush() {
                val peer=current ?: return
                val keywords=counts.entries.asSequence().filter {it.value>=2}.sortedByDescending {it.value}
                    .take(4).joinToString("  ·  ") {it.key}
                insert.bindString(1,peer);insert.bindString(2,keywords);insert.bindLong(3,sent.toLong());insert.executeInsert()
                counts.clear();sent=0
            }
            db.rawQuery("SELECT peer,body,sent,id,strftime('%Y%m%d',ts/1000,'unixepoch','localtime') FROM msg WHERE peer IN (SELECT peer FROM dirty) ORDER BY peer,ts DESC",null).use { rows ->
                while(rows.moveToNext()) {
                    val peer=rows.getString(0)
                    val nextDay=rows.getString(4)
                    if(peer!=current || nextDay!=day) {saveDay(current);day=nextDay}
                    if(peer!=current) {flush();current=peer}
                    sent+=rows.getInt(2)
                    val text=rows.getString(1)
                    if(blocked.containsMatchIn(text))continue
                    val mid=rows.getLong(3)
                    if(peer.length>=7 && peer.count(Char::isDigit)>=7) {
                        identityHints(text,rows.getInt(2)==1).firstOrNull()?.let { (alias,weight) ->
                            db.execSQL("INSERT OR REPLACE INTO evidence VALUES(?,?,?,?,?)",arrayOf(peer,alias,mid,rows.getInt(2),weight))
                        }
                    }
                    for((category,pattern) in eventWords) if(pattern.containsMatchIn(text))
                        db.execSQL("INSERT OR IGNORE INTO events VALUES(?,?,?,?)",arrayOf(peer,mid,nextDay.orEmpty(),category))
                    for(term in terms.findAll(text).map {normalized(it.value)}.distinct()) {
                        if(term in common) continue
                        if(daily.size<512 || term in daily) daily[term]=(daily[term] ?: 0)+1
                        if(counts.size<4096 || term in counts) counts[term]=(counts[term] ?: 0)+1
                    }
                }
            }
            saveDay(current)
            flush()
        }
        db.execSQL("DELETE FROM dirty")
    }
}
