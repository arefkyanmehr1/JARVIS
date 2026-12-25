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
            db.rawQuery("SELECT peer,body,sent FROM msg WHERE peer IN (SELECT peer FROM dirty) ORDER BY peer,ts DESC",null).use { rows ->
                while(rows.moveToNext()) {
                    val peer=rows.getString(0)
                    if(peer!=current) {flush();current=peer}
                    sent+=rows.getInt(2)
                    val text=rows.getString(1)
                    if(blocked.containsMatchIn(text))continue
                    for(term in terms.findAll(text).map {normalized(it.value)}.distinct()) {
                        if(term in common) continue
                        if(counts.size<4096 || term in counts) counts[term]=(counts[term] ?: 0)+1
                    }
                }
            }
            flush()
        }
        db.execSQL("DELETE FROM dirty")
    }
}
