package com.example.archive

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Telephony
import android.os.SystemClock
import androidx.work.*
import com.example.JarvisApplication
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.TimeUnit

object Imports {
    const val JOB="archive-import"
    val progress=MutableStateFlow("")
    val revision=MutableStateFlow(0L)
    fun prefs(c:Context)=c.getSharedPreferences("sms-index",0)
    fun enabled(c:Context)=prefs(c).getBoolean("enabled",false)
    fun queue(c:Context,more:Boolean=false) {
        if(!enabled(c)) return
        val request=OneTimeWorkRequestBuilder<SmsImport>().build()
        WorkManager.getInstance(c).enqueueUniqueWork(JOB,if(more) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP,request)
    }
    fun start(c:Context) {
        prefs(c).edit().putBoolean("enabled",true).putBoolean("shown",true).apply()
        prefs(c).edit().putLong("rescan",0L).apply()
        progress.value="در صف دریافت…"
        queue(c)
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("archive-refresh",ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Refresh>(30,TimeUnit.MINUTES).build())
    }
    fun pause(c:Context) {
        prefs(c).edit().putBoolean("enabled",false).apply()
        WorkManager.getInstance(c).cancelUniqueWork(JOB)
        WorkManager.getInstance(c).cancelUniqueWork("archive-refresh")
        progress.value="دریافت متوقف شد • امکان ادامه وجود دارد"
    }
}
class Refresh(c:Context,p:WorkerParameters):CoroutineWorker(c,p) {
    override suspend fun doWork():ListenableWorker.Result {
        Imports.queue(applicationContext)
        return ListenableWorker.Result.success()
    }
}
class SmsImport(c:Context,p:WorkerParameters):CoroutineWorker(c,p) {
    override suspend fun doWork():ListenableWorker.Result=withContext(Dispatchers.IO) {
        val app=applicationContext as JarvisApplication
        if(!Imports.enabled(app)) return@withContext ListenableWorker.Result.success()
        val db=app.index
        val prefs=Imports.prefs(app)
        val start=SystemClock.elapsedRealtime()
        try {
            val resolver=app.contentResolver
            val labels=mutableMapOf<String,MutableSet<String>>()
            if(app.checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED)
            resolver.query(Phone.CONTENT_URI,arrayOf(Phone.NUMBER,Phone.DISPLAY_NAME),null,null,null)?.use {
                while(it.moveToNext()) {
                    val n=it.getString(0) ?: continue
                    val name=it.getString(1) ?: n
                    if(name.length<2) continue
                    val key=dial(n)
                    labels.getOrPut(key){LinkedHashSet()} += name
                    val digits=n.filter(Char::isDigit)
                    if(digits.isNotEmpty() && digits!=key) labels.getOrPut(digits){LinkedHashSet()} += name
                }
            }
            db.relabelAll(labels)
            val primary=labels.mapValues { it.value.firstOrNull().orEmpty() }
            val batch=ArrayList<Row>(400)
            val before=db.count()
            var partial=false
            val scan=prefs.getLong("rescan",-1L)
            val fullScan=scan>=0 || System.currentTimeMillis()-prefs.getLong("lastFull",0L)>604800000L
            val minId=if(scan>=0) 0L else if(fullScan) 0L else db.lastId()
            val cursor=resolver.query(Telephony.Sms.CONTENT_URI,arrayOf("_id","address","body","date","type"),
                "type IN (1,2) AND _id>?",arrayOf(minId.toString()),"_id ASC") ?: error("null cursor")
            cursor.use {
                val base=if(fullScan)0L else before
                val total=(base+cursor.count).coerceAtLeast(1)
                while(cursor.moveToNext()) {
                    ensureActive()
                    batch.add(Row(cursor.getLong(0),dial(cursor.getString(1) ?: "ناشناس"),
                        cursor.getString(2).orEmpty(),cursor.getLong(3),cursor.getInt(4)==2))
                    if(batch.size>=400) {
                        db.append(batch,primary,true)
                        batch.clear()
                        if(scan>=0) prefs.edit().putLong("rescan",cursor.getLong(0)).apply()
                        val done=base+cursor.position+1
                        Imports.progress.value="دریافت $done از $total • ${done*100/total}٪"
                        if(SystemClock.elapsedRealtime()-start>100000L) {partial=true;break}
                    }
                }
                ensureActive()
                db.append(batch,primary,true)
            }
            if(partial) {Imports.queue(app,true);return@withContext ListenableWorker.Result.success()}
            if(db.pending() || db.count()!=before || !prefs.getBoolean("ready",false) || prefs.getLong("last",0L)!=db.lastId() ||
                System.currentTimeMillis()-prefs.getLong("refresh",0L)>86400000L) {
                Imports.progress.value="تفکیک مخاطب‌ها و تحلیل روزهای گفتگو…"
                db.analyze(primary)
                prefs.edit().putBoolean("ready",true).putLong("last",db.lastId()).putLong("refresh",System.currentTimeMillis()).apply()
            }
            prefs.edit().remove("rescan").putLong("lastFull",System.currentTimeMillis()).apply()
            val status="${db.count()} پیام • آرشیو به‌روز شد"
            prefs.edit().putString("status",status).apply()
            Imports.progress.value=status
            Imports.revision.value=System.currentTimeMillis()
            ListenableWorker.Result.success()
        } catch(e:CancellationException) {throw e}
          catch(e:Exception) {
            Imports.progress.value=when(e) {
                is SecurityException->"دسترسی خواندن پیامک و مخاطبان را بررسی کن"
                is android.database.sqlite.SQLiteFullException->"فضای گوشی کافی نیست"
                else->"دریافت ناقص است • برای ادامه دوباره بزن"
            }
            ListenableWorker.Result.failure()
        }
    }
}
