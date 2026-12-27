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

internal class Index(c:Context,name:String="personal-sms.db"):SQLiteOpenHelper(c,name,null,4) {
    @Volatile var page:SearchPage?=null
    init { setWriteAheadLoggingEnabled(true) }
    override fun onUpgrade(db:SQLiteDatabase,old:Int,new:Int) {
        if(old<2) Topics.schema(db)
        if(old<4) profileSchema(db)
        if(old<3) {
            db.execSQL("CREATE TABLE IF NOT EXISTS aliases(peer TEXT NOT NULL,alias TEXT NOT NULL,PRIMARY KEY(peer,alias))")
            db.execSQL("INSERT OR IGNORE INTO aliases SELECT peer,alias FROM people")
        }
    }
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE people(peer TEXT PRIMARY KEY,label TEXT NOT NULL,alias TEXT NOT NULL)")
        db.execSQL("CREATE TABLE aliases(peer TEXT NOT NULL,alias TEXT NOT NULL,PRIMARY KEY(peer,alias))")
        db.execSQL("CREATE TABLE msg(id INTEGER PRIMARY KEY,peer TEXT NOT NULL,body TEXT NOT NULL,ts INTEGER NOT NULL,sent INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX by_person ON msg(peer,ts DESC,id DESC)")
        db.execSQL("CREATE INDEX by_date ON msg(ts DESC,id DESC)")
        db.execSQL("CREATE VIRTUAL TABLE terms USING fts4(words,tokenize=unicode61)")
        db.execSQL("CREATE TABLE days(peer TEXT,day TEXT,total INTEGER,last INTEGER,PRIMARY KEY(peer,day))")
        db.execSQL("CREATE TABLE marker(id INTEGER NOT NULL)")
        db.execSQL("INSERT INTO marker VALUES(0)")
        Topics.schema(db)
        profileSchema(db)
    }
    fun lastId()=readableDatabase.compileStatement("SELECT id FROM marker").use { it.simpleQueryForLong() }
    fun pending()=readableDatabase.compileStatement("SELECT EXISTS(SELECT 1 FROM dirty)").use { it.simpleQueryForLong()!=0L }
    fun count()=readableDatabase.compileStatement("SELECT count(*) FROM msg").use { it.simpleQueryForLong() }
    fun clear() {
        page=null
        val db=writableDatabase
        db.beginTransactionNonExclusive()
        try {
            for(t in listOf("msg","terms","days","people","aliases","dirty","insights","evidence","decisions","daily")) db.execSQL("DELETE FROM $t")
            db.execSQL("UPDATE marker SET id=0")
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    fun append(batch:List<Row>,names:Map<String,String>,checkExisting:Boolean=false) {
        if(batch.isEmpty()) return
        val db=writableDatabase
        db.beginTransactionNonExclusive()
        try {
            if(checkExisting) {
                val existing=batch.associateBy { it.id }
                db.rawQuery("SELECT id,peer,body,ts,sent FROM msg WHERE id IN ("+existing.keys.joinToString(",")+")",null).use { c ->
                    while(c.moveToNext()) {
                        val old=Row(c.getLong(0),c.getString(1),c.getString(2),c.getLong(3),c.getInt(4)==1)
                        if(existing[old.id]!=old) {
                            db.execSQL("INSERT OR IGNORE INTO dirty VALUES(?)",arrayOf(old.peer))
                            db.execSQL("DELETE FROM terms WHERE docid=?",arrayOf(old.id))
                            db.execSQL("DELETE FROM msg WHERE id=?",arrayOf(old.id))
                        }
                    }
                }
            }
            db.compileStatement("INSERT OR REPLACE INTO people VALUES(?,?,?)").use { stmt ->
                db.compileStatement("INSERT OR IGNORE INTO aliases(peer,alias) VALUES(?,?)").use { alias ->
                    for(key in batch.map { it.peer }.toSet()) {
                        val display=names[key] ?: android.database.DatabaseUtils.stringForQuery(db,"SELECT COALESCE((SELECT label FROM people WHERE peer=?),?)",arrayOf(key,key))
                        val clean=normalized(display)
                        stmt.bindString(1,key);stmt.bindString(2,display);stmt.bindString(3,clean)
                        stmt.executeInsert()
                        if(clean.length>=2) {alias.bindString(1,key);alias.bindString(2,clean);alias.executeInsert()}
                    }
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
    fun relabel(names:Map<String,String>)=relabelAll(names.mapValues { listOf(it.value) })
    fun relabelAll(names:Map<String,Collection<String>>) {
        if(names.isEmpty()) return
        val db=writableDatabase
        db.beginTransactionNonExclusive()
        try {
            db.compileStatement("UPDATE people SET label=?,alias=? WHERE peer=?").use { stmt ->
                db.compileStatement("INSERT OR IGNORE INTO aliases(peer,alias) VALUES(?,?)").use { ins ->
                    names.forEach { (key,list) ->
                        val clean=list.map(::normalized).filter {it.length>=2}.distinct()
                        if(clean.isEmpty()) return@forEach
                        val primary=clean.first()
                        stmt.bindString(1,primary);stmt.bindString(2,primary);stmt.bindString(3,key);stmt.executeUpdateDelete()
                        for(a in clean) {ins.bindString(1,key);ins.bindString(2,a);ins.executeInsert()}
                    }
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
        var sql="SELECT d.day,d.total,i.hints FROM days d LEFT JOIN daily i ON i.peer=d.peer AND i.day=d.day WHERE d.peer IN ($marks)"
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
            WHERE d.peer IN (SELECT peer FROM aliases WHERE instr(alias,?)>0) OR instr(d.peer,?)>0 GROUP BY d.peer ORDER BY max(d.last) DESC LIMIT ?""",
            arrayOf(normalized(q),dial(q),limit.toString())).use { c ->
            while(c.moveToNext()) result.add(Peer(c.getString(0),c.getString(1),c.getInt(2),c.getLong(3),c.getInt(4),c.getString(5),c.getInt(6)))
        }
        return result
    }
    fun matchingPeople(name:String):List<String> {
        if(name.isBlank()) return emptyList()
        val results=mutableListOf<String>()
        val alias=normalized(name)
        readableDatabase.rawQuery("SELECT DISTINCT peer FROM aliases WHERE alias=? OR peer=? LIMIT 8",arrayOf(alias,dial(name))).use { c ->
            while(c.moveToNext()) results.add(c.getString(0))
        }
        if(results.isNotEmpty()) return results
        val tokens=Regex("[\\p{L}\\p{N}]+").findAll(alias).map {it.value}.filter {it.length>=2}.toList()
        if(tokens.isNotEmpty()) {
            val where=tokens.joinToString(" OR ") {"instr(alias,?)>0"}
            readableDatabase.rawQuery("SELECT DISTINCT peer FROM aliases WHERE $where LIMIT 8",tokens.toTypedArray()).use { c ->
                while(c.moveToNext()) {val p=c.getString(0);if(p !in results) results.add(p)}
            }
        }
        val digits=dial(name).filter(Char::isDigit)
        if(digits.length>=4) readableDatabase.rawQuery("SELECT DISTINCT peer FROM aliases WHERE instr(peer,?)>0 LIMIT 8",arrayOf(digits)).use { c ->
            while(c.moveToNext()) {val p=c.getString(0);if(p !in results) results.add(p)}
        }
        return results
    }
    private fun conditions(f:Filter):Pair<String,List<String>> {
        val args=mutableListOf<String>()
        val tests=mutableListOf<String>()
        val peerKey=dial(f.person)
        if(f.person.isNotBlank() && peerKey.filter(Char::isDigit).length>=4 &&
            readableDatabase.rawQuery("SELECT 1 FROM people WHERE peer=? LIMIT 1",arrayOf(peerKey)).use { it.moveToFirst() }) {
            tests+="m.peer=?";args+=peerKey
        } else if(f.person.isNotBlank()) {
            tests+="(m.peer IN (SELECT peer FROM aliases WHERE alias=? OR instr(alias,?)>0) OR instr(m.peer,?)>0)"
            args+=normalized(f.person);args+=normalized(f.person);args+=peerKey
        }
        f.sent?.let {tests+=if(it)"m.sent=1" else "m.sent=0"}
        f.from?.let {tests+="ts>=?";args+=it.toString()}
        f.until?.let {tests+="ts<?";args+=it.toString()}
        val q=normalized(f.word)
        if(q.isNotEmpty()) {
            val tokens=Regex("[\\p{L}\\p{N}]+").findAll(q).map {it.value}.take(10).toList()
            if(tokens.isNotEmpty()) {
                tests+="m.id IN (SELECT docid FROM terms WHERE words MATCH ?)"
                args+=if(tokens.size==1) synonyms(tokens.first()).joinToString(" OR ") { "$it*" } else tokens.joinToString(" ") { "$it*" }
            } else {tests+="instr(m.body,?)>0";args+=q}
        }
        val where=if(tests.isEmpty()) "" else " WHERE "+tests.joinToString(" AND ")
        return where to args
    }
    fun digest(f:Filter):String {
        val (where,args)=conditions(f)
        val periods=sortedMapOf<Int,PeriodSummary>()
        val c=android.icu.util.Calendar.getInstance(android.icu.util.ULocale("fa_IR@calendar=persian"))
        readableDatabase.rawQuery("SELECT ts,sent,body FROM msg m $where ORDER BY ts DESC",args.toTypedArray()).use { rows ->
            while(rows.moveToNext()) {
                val body=rows.getString(2)
                if(blocked.containsMatchIn(body)) continue
                c.timeInMillis=rows.getLong(0)
                val code=c.get(java.util.Calendar.YEAR)*100+c.get(java.util.Calendar.MONTH)+1
                periods.getOrPut(code){PeriodSummary()}.add(body,rows.getInt(1)==1)
            }
        }
        val grouped=if(periods.size<=36) periods else {
            val years=sortedMapOf<Int,PeriodSummary>()
            for((k,v) in periods) years.getOrPut(k/100){PeriodSummary()}.merge(v)
            years
        }
        return "خلاصهٔ آماری کل بازه، بدون پیام‌های حساس • "+periods.values.sumOf {it.total}+" پیام\n"+
            grouped.entries.joinToString("\n") { (k,v) ->
                (if(k<10000) k.toString() else (k/100).toString()+"/"+(k%100))+" • "+v.describe()
            }
    }
    fun timeline(f:Filter):List<Pair<String,Int>> {
        val (where,args)=conditions(f)
        val out=mutableListOf<Pair<String,Int>>()
        readableDatabase.rawQuery("SELECT strftime('%Y-%m',ts/1000,'unixepoch','localtime'),count(*) FROM msg m $where GROUP BY 1 ORDER BY 1",args.toTypedArray()).use { c ->
            while(c.moveToNext()) out+=c.getString(0) to c.getInt(1)
        }
        return out
    }
    fun find(f:Filter,limit:Int,offset:Int=0):List<Hit> {
        val (where,args)=conditions(f)
        val hits=mutableListOf<Hit>()
        val fmt=solarFormat()
        var previous=0L
        readableDatabase.rawQuery("""SELECT m.id,m.peer,p.label,body,ts,sent FROM msg m JOIN people p ON p.peer=m.peer
            $where ORDER BY ts DESC,m.id DESC LIMIT ? OFFSET ?""", (args+limit.toString()+offset.toString()).toTypedArray()).use { c ->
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
        readableDatabase.rawQuery("""SELECT alias FROM aliases WHERE length(alias)>=2 AND instr(?, ' '||alias||' ')>0
            ORDER BY length(alias) DESC LIMIT 1""",arrayOf(q)).use { if(it.moveToFirst()) return it.getString(0) }
        val tokens=Regex("[\\p{L}\\p{N}]+").findAll(q).map {it.value}.filter {it.length>=3}.toSet()
        if(tokens.isEmpty()) return null
        var best:String?=null
        var score=0
        var tie=false
        readableDatabase.rawQuery("SELECT DISTINCT alias FROM aliases WHERE length(alias)>=3",null).use { c ->
            while(c.moveToNext()) {
                val alias=c.getString(0)
                val aTokens=Regex("[\\p{L}\\p{N}]+").findAll(alias).map {it.value}.filter {it.length>=3}.toSet()
                if(aTokens.isEmpty()) continue
                val match=aTokens.count { it in tokens }
                if(match==0) continue
                val s=match*1000
                if(s>score) {score=s;best=alias;tie=false}
                else if(s==score && alias!=best) tie=true
            }
        }
        return if(tie) null else best
    }
}
