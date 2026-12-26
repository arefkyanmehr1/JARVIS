package com.example.archive

import android.content.Context
import android.database.sqlite.*
import java.text.SimpleDateFormat
import java.util.*
import com.example.ui.screens.normalized
import com.example.ui.screens.Hit

internal data class Row(val id:Long,val peer:String,val body:String,val time:Long,val sent:Boolean)
internal data class Peer(val key:String,val name:String,val count:Int,val last:Long,val days:Int,val hints:String,val sent:Int)
internal data class Filter(val person:String="",val word:String="",val from:Long?=null,val until:Long?=null,val last:Boolean=false,val sent:Boolean?=null)
internal fun dial(value:String):String {
    val s=normalized(value)
    val digits=s.filter(Char::isDigit)
    if(s.any(Char::isLetter)) return s
    val local=digits.removePrefix("0098").removePrefix("98")
    return if(local.length==10 && local.startsWith("9")) "0$local" else digits.ifEmpty { s }
}
internal fun dayAfter(day:Long)=Calendar.getInstance().apply { timeInMillis=day;add(Calendar.DATE,1) }.timeInMillis
internal fun startDay(offset:Int=0):Long=Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0);add(Calendar.DATE,offset)
}.timeInMillis

internal class Index(c:Context,name:String="personal-sms.db"):SQLiteOpenHelper(c,name,null,2) {
    init { setWriteAheadLoggingEnabled(true) }
    override fun onUpgrade(db:SQLiteDatabase,old:Int,new:Int) {if(old<2) Topics.schema(db)}
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE people(peer TEXT PRIMARY KEY,label TEXT NOT NULL,alias TEXT NOT NULL)")
        db.execSQL("CREATE TABLE msg(id INTEGER PRIMARY KEY,peer TEXT NOT NULL,body TEXT NOT NULL,ts INTEGER NOT NULL,sent INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX by_person ON msg(peer,ts DESC,id DESC)")
        db.execSQL("CREATE INDEX by_date ON msg(ts DESC,id DESC)")
        db.execSQL("CREATE VIRTUAL TABLE terms USING fts4(words,tokenize=unicode61)")
        db.execSQL("CREATE TABLE days(peer TEXT,day TEXT,total INTEGER,last INTEGER,PRIMARY KEY(peer,day))")
        db.execSQL("CREATE TABLE marker(id INTEGER NOT NULL)")
        db.execSQL("INSERT INTO marker VALUES(0)")
        Topics.schema(db)
    }
    fun lastId()=readableDatabase.compileStatement("SELECT id FROM marker").use { it.simpleQueryForLong() }
    fun pending()=readableDatabase.compileStatement("SELECT EXISTS(SELECT 1 FROM dirty)").use { it.simpleQueryForLong()!=0L }
    fun count()=readableDatabase.compileStatement("SELECT count(*) FROM msg").use { it.simpleQueryForLong() }
    fun clear() {
        val db=writableDatabase
        db.beginTransactionNonExclusive()
        try {
            for(t in listOf("msg","terms","days","people","dirty","insights")) db.execSQL("DELETE FROM $t")
            db.execSQL("UPDATE marker SET id=0")
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    fun append(batch:List<Row>,names:Map<String,String>) {
        if(batch.isEmpty()) return
        val db=writableDatabase
        db.beginTransactionNonExclusive()
        try {
            db.compileStatement("INSERT OR REPLACE INTO people VALUES(?,?,?)").use { stmt ->
                for(key in batch.map { it.peer }.toSet()) {
                    val display=names[key] ?: key
                    stmt.bindString(1,key);stmt.bindString(2,display);stmt.bindString(3,normalized(display))
                    stmt.executeInsert()
                }
            }
            db.compileStatement("INSERT OR IGNORE INTO msg VALUES(?,?,?,?,?)").use { insert ->
                db.compileStatement("INSERT INTO terms(docid,words) VALUES(?,?)").use { fts ->
                    for(r in batch) {
                        insert.bindLong(1,r.id);insert.bindString(2,r.peer);insert.bindString(3,r.body)
                        insert.bindLong(4,r.time);insert.bindLong(5,if(r.sent) 1L else 0L)
                        if(insert.executeInsert()==-1L) continue
                        fts.bindLong(1,r.id);fts.bindString(2,normalized(r.body));fts.executeInsert()
                    }
                }
            }
            db.execSQL("UPDATE marker SET id=max(id,?)",arrayOf(batch.maxOf { it.id }))
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    fun relabel(names:Map<String,String>) {
        if(names.isEmpty()) return
        val db=writableDatabase
        db.beginTransactionNonExclusive()
        try {
            db.compileStatement("UPDATE people SET label=?,alias=? WHERE peer=?").use { stmt ->
                names.forEach { (key,name) ->
                    stmt.bindString(1,name);stmt.bindString(2,normalized(name));stmt.bindString(3,key);stmt.executeUpdateDelete()
                }
            }
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    fun analyze(names:Map<String,String>) {
        val db=writableDatabase
        db.beginTransactionNonExclusive()
        try {
            Topics.update(db)
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
        relabel(names)
    }
    fun hints(peers:Collection<String>,from:Long?,until:Long?):String {
        if(peers.isEmpty()) return ""
        val marks=peers.joinToString(","){"?"}
        val args=ArrayList<String>(peers)
        var sql="SELECT d.day,d.total,i.hints FROM days d LEFT JOIN insights i ON i.peer=d.peer WHERE d.peer IN ($marks)"
        val fmt=SimpleDateFormat("yyyyMMdd",Locale.US)
        if(from!=null) {sql+=" AND d.day>=?";args+=fmt.format(Date(from))}
        if(until!=null) {sql+=" AND d.day<=?";args+=fmt.format(Date(until-1))}
        sql+=" ORDER BY d.day DESC LIMIT 60"
        return readableDatabase.rawQuery(sql,args.toTypedArray()).use { c ->
            val out=StringBuilder()
            while(c.moveToNext()) {
                val hints=c.getString(2).orEmpty().ifBlank {"-" }
                out.append(c.getString(1)).append(" (").append(c.getInt(2)).append(" پیام): ").append(hints).appendLine()
            }
            out.toString()
        }
    }
    fun peers(q:String="",limit:Int=80):List<Peer> {
        val result=mutableListOf<Peer>()
        readableDatabase.rawQuery("""SELECT d.peer,p.label,sum(d.total),max(d.last),count(*),coalesce(i.hints,''),coalesce(i.outgoing,0) FROM days d JOIN people p ON p.peer=d.peer LEFT JOIN insights i ON i.peer=d.peer
            WHERE instr(p.alias,?)>0 OR instr(d.peer,?)>0 GROUP BY d.peer ORDER BY max(d.last) DESC LIMIT ?""",
            arrayOf(normalized(q),dial(q),limit.toString())).use { c ->
            while(c.moveToNext()) result.add(Peer(c.getString(0),c.getString(1),c.getInt(2),c.getLong(3),c.getInt(4),c.getString(5),c.getInt(6)))
        }
        return result
    }
    fun matchingPeople(name:String):List<String> {
        if(name.isBlank()) return emptyList()
        val results=mutableListOf<String>()
        val alias=normalized(name)
        readableDatabase.rawQuery("SELECT peer FROM people WHERE alias=? OR peer=? LIMIT 8",arrayOf(alias,dial(name))).use { c ->
            while(c.moveToNext()) results.add(c.getString(0))
        }
        if(results.isNotEmpty()) return results
        val tokens=Regex("[\\p{L}\\p{N}]+").findAll(alias).map {it.value}.filter {it.length>=2}.toList()
        if(tokens.isNotEmpty()) {
            val where=tokens.joinToString(" OR ") {"instr(alias,?)>0"}
            readableDatabase.rawQuery("SELECT peer FROM people WHERE $where LIMIT 8",tokens.toTypedArray()).use { c ->
                while(c.moveToNext()) {val p=c.getString(0);if(p !in results) results.add(p)}
            }
        }
        val digits=dial(name).filter(Char::isDigit)
        if(digits.length>=4) readableDatabase.rawQuery("SELECT peer FROM people WHERE instr(peer,?)>0 LIMIT 8",arrayOf(digits)).use { c ->
            while(c.moveToNext()) {val p=c.getString(0);if(p !in results) results.add(p)}
        }
        return results
    }
    fun find(f:Filter,limit:Int):List<Hit> {
        val args=mutableListOf<String>()
        val tests=mutableListOf<String>()
        if(f.person.isNotBlank() && readableDatabase.rawQuery("SELECT 1 FROM people WHERE peer=? LIMIT 1",arrayOf(dial(f.person))).use { it.moveToFirst() }) {
            tests+="m.peer=?";args+=dial(f.person)
        } else if(f.person.isNotBlank()) {
            tests+="m.peer IN (SELECT peer FROM people WHERE instr(alias,?)>0 OR instr(peer,?)>0)"
            args+=normalized(f.person);args+=dial(f.person)
        }
        f.sent?.let {tests+=if(it)"m.sent=1" else "m.sent=0"}
        f.from?.let {tests+="ts>=?";args+=it.toString()}
        f.until?.let {tests+="ts<?";args+=it.toString()}
        val q=normalized(f.word)
        if(q.isNotEmpty()) {
            val tokens=Regex("[\\p{L}\\p{N}]+").findAll(q).map {it.value}.take(10).toList()
            if(tokens.isNotEmpty()) {
                tests+="m.id IN (SELECT docid FROM terms WHERE words MATCH ?)"
                args+=tokens.joinToString(" ") { "$it*" }
            } else {tests+="instr(m.body,?)>0";args+=q}
        }
        val where=if(tests.isEmpty()) "" else " WHERE "+tests.joinToString(" AND ")
        val hits=mutableListOf<Hit>()
        val fmt=SimpleDateFormat("yyyy/MM/dd HH:mm",Locale.US)
        var previous=0L
        readableDatabase.rawQuery("""SELECT m.id,m.peer,p.label,body,ts,sent FROM msg m JOIN people p ON p.peer=m.peer
            $where ORDER BY ts DESC,m.id DESC LIMIT ?""", (args+limit.toString()).toTypedArray()).use { c ->
            while(c.moveToNext()) {
                val ts=c.getLong(4)
                if(f.last && previous>0 && previous-ts>6*3600000L) break
                previous=ts
                val label=c.getString(2)
                val peer=c.getString(1)
                val who=if(label==peer) peer else "$label · $peer"
                hits.add(Hit(c.getLong(0),(if(c.getInt(5)==1)"به " else "از ")+who,fmt.format(Date(ts)),c.getString(3)))
            }
        }
        return hits
    }
    fun resolve(text:String):String? {
        val q=" "+normalized(text).replace(Regex("[^\\p{L}\\p{N}]+")," ")+" "
        readableDatabase.rawQuery("""SELECT alias FROM people WHERE length(alias)>=2 AND instr(?, ' '||alias||' ')>0
            ORDER BY length(alias) DESC LIMIT 1""",arrayOf(q)).use { if(it.moveToFirst()) return it.getString(0) }
        val tokens=Regex("[\\p{L}\\p{N}]+").findAll(q).map {it.value}.filter {it.length>=3}.toSet()
        if(tokens.isEmpty()) return null
        var best:String?=null
        var score=0
        readableDatabase.rawQuery("SELECT alias FROM people WHERE length(alias)>=2",null).use { c ->
            while(c.moveToNext()) {
                val alias=c.getString(0)
                val aTokens=Regex("[\\p{L}\\p{N}]+").findAll(alias).map {it.value}.toSet()
                val match=aTokens.count { a -> tokens.any { t -> t==a || t.startsWith(a) || a.startsWith(t) } }
                val s=match*100+alias.length
                if(match>0 && s>score) {score=s;best=alias}
            }
        }
        return best
    }
}
