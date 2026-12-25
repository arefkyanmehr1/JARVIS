package com.example.reminder

import android.app.*
import android.content.*
import android.media.*
import android.os.*
import android.speech.tts.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.ui.screens.normalized
import com.example.archive.startDay
import java.util.*
import org.json.JSONObject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

internal data class Reminder(val id:Int,val due:Long,val text:String,val speak:Boolean,val fired:Boolean=false)
internal object Reminders {
    val changed=MutableStateFlow(0L)
    const val CHANNEL="agenda_alert_v1"
    fun prefs(c:Context)=c.getSharedPreferences("local-agenda",0)
    fun list(c:Context)=prefs(c).all.values.mapNotNull {
        runCatching {
            val j=JSONObject(it.toString())
            Reminder(j.getInt("id"),j.getLong("due"),j.getString("text"),j.getBoolean("speak"),j.getBoolean("fired"))
        }.getOrNull()
    }.sortedBy {it.due}
    private fun write(c:Context,r:Reminder) {
        val data=JSONObject().put("id",r.id).put("due",r.due).put("text",r.text)
            .put("speak",r.speak).put("fired",r.fired)
        prefs(c).edit().putString(r.id.toString(),data.toString()).apply()
        changed.value++
    }
    fun precise(c:Context)=Build.VERSION.SDK_INT<31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    private fun alarm(c:Context,id:Int)=PendingIntent.getBroadcast(c,id,
        Intent(c,ReminderReceiver::class.java).setAction("jarvis.due").putExtra("id",id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun schedule(c:Context,r:Reminder) {
        val a=c.getSystemService(AlarmManager::class.java)
        val pi=alarm(c,r.id)
        if(precise(c)) {
            try {a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,r.due,pi);return}
            catch(_:SecurityException) { }
        }
        a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,r.due,pi)
    }
    fun file(c:Context,id:Int)=java.io.File(c.noBackupFilesDir,"alarm-$id.wav")
    suspend fun phrase(c:Context,r:Reminder):String {
        val name=(c.applicationContext as com.example.JarvisApplication).settingsRepository.getUserName().takeUnless {it=="کاربر" || it.isBlank()}.orEmpty()
        return (if(name.isBlank()) "" else "$name جان، ")+"یادت باشه، "+r.text
    }
    fun add(c:Context,due:Long,body:String,speak:Boolean,cloud:Boolean=false) {
        require(body.isNotBlank() && due>System.currentTimeMillis())
        val row=Reminder(kotlin.random.Random.nextInt(10000,Int.MAX_VALUE),due,body.trim(),speak)
        schedule(c,row)
        write(c,row)
        val app=c.applicationContext as com.example.JarvisApplication
        if(cloud && speak) app.applicationScope.launch {
            runCatching {
                val data=com.example.voice.GeminiSpeech.synthesize(app,phrase(app,row)) ?: return@launch
                if(data.size>44 && String(data,0,4)=="RIFF") {
                    val tmp=java.io.File.createTempFile(".agenda",null,c.noBackupFilesDir)
                    try {
                        tmp.writeBytes(data)
                        withContext(Dispatchers.Main) {
                            if(list(app).any { it.id==row.id && !it.fired }) tmp.renameTo(file(c,row.id))
                            changed.value++
                        }
                    } finally {tmp.delete()}
                }
            }
        }
    }
    fun delete(c:Context,id:Int) {
        c.getSystemService(AlarmManager::class.java).cancel(alarm(c,id))
        c.getSystemService(NotificationManager::class.java).cancel(id)
        file(c,id).delete()
        prefs(c).edit().remove(id.toString()).apply()
        changed.value++
    }
    fun restore(c:Context) {
        list(c).filterNot {it.fired}.forEach {r->
            if(r.due<System.currentTimeMillis()-3600000) write(c,r.copy(fired=true))
            else schedule(c,r)
        }
    }
    fun fire(c:Context,id:Int) {
        val r=list(c).firstOrNull {it.id==id && !it.fired} ?: return
        if(r.due>System.currentTimeMillis()+2000) {schedule(c,r);return}
        write(c,r.copy(fired=true))
        val nm=c.getSystemService(NotificationManager::class.java)
        if(Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(NotificationChannel(CHANNEL,"یادآورهای شخصی",NotificationManager.IMPORTANCE_HIGH))
        val open=PendingIntent.getActivity(c,id,Intent(c,MainActivity::class.java).putExtra("agenda",true),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n=NotificationCompat.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("یادآوری جارویس").setContentText(r.text).setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build()
        runCatching {nm.notify(id,n)}
        if(r.speak) runCatching {
            ContextCompat.startForegroundService(c,Intent(c,ReminderSpeech::class.java).putExtra("id",id))
        }
    }
}
class ReminderReceiver:BroadcastReceiver() {
    override fun onReceive(c:Context,i:Intent) {
        if(i.action=="jarvis.due") Reminders.fire(c,i.getIntExtra("id",0))
        else Reminders.restore(c)
    }
}

class ReminderSpeech:Service() {
    private val scope=MainScope()
    private val queue=kotlinx.coroutines.sync.Mutex()
    private var engine:TextToSpeech?=null
    override fun onBind(i:Intent?)=null
    override fun onStartCommand(i:Intent?,flags:Int,startId:Int):Int {
        val nm=getSystemService(NotificationManager::class.java)
        if(Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(NotificationChannel("speaking","خواندن یادآور",NotificationManager.IMPORTANCE_LOW))
        val n=NotificationCompat.Builder(this,"speaking").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("پخش یادآوری").setSilent(true).setOngoing(true).build()
        startForeground(744,n)
        val id=i?.getIntExtra("id",0)
        scope.launch {
            queue.lock()
            try {
                val r=Reminders.list(this@ReminderSpeech).firstOrNull {it.id==id} ?: return@launch
                val wav=Reminders.file(this@ReminderSpeech,r.id)
                if(wav.exists()) {
                    val player=MediaPlayer()
                    try {
                        val done=CompletableDeferred<Boolean>()
                        player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        player.setDataSource(wav.absolutePath)
                        player.setOnPreparedListener {it.start()}
                        player.setOnCompletionListener {done.complete(true)}
                        player.setOnErrorListener {_,_,_->done.complete(false);true}
                        player.prepareAsync()
                        if(withTimeoutOrNull(45000){done.await()}==true) return@launch
                    } catch(e:CancellationException){throw e}
                      catch(_:Exception) { }
                      finally {player.release();wav.delete()}
                }
                val phrase=Reminders.phrase(this@ReminderSpeech,r)
                val init=CompletableDeferred<Int>()
                val end=CompletableDeferred<Boolean>()
                val tts=TextToSpeech(this@ReminderSpeech) { init.complete(it) }
                engine=tts
                val ok=withTimeoutOrNull(45000) {
                    if(withTimeoutOrNull(4500){init.await()}!=TextToSpeech.SUCCESS) return@withTimeoutOrNull false
                    val voice=tts.voices.orEmpty().filter {it.locale.language=="fa" && !it.isNetworkConnectionRequired}
                        .maxByOrNull {it.quality} ?: return@withTimeoutOrNull false
                    tts.voice=voice
                    tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    tts.setOnUtteranceProgressListener(object:UtteranceProgressListener() {
                        override fun onStart(u:String?)=Unit
                        override fun onDone(u:String?) {end.complete(true)}
                        override fun onError(u:String?) {end.complete(false)}
                    })
                    if(tts.speak(phrase,TextToSpeech.QUEUE_FLUSH,null,"agenda-$id")==TextToSpeech.ERROR) false else end.await()
                }
                if(ok!=true) {
                    val warning=NotificationCompat.Builder(this@ReminderSpeech,"speaking")
                        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("صدای فارسی پخش نشد")
                        .setContentText("صدای آفلاین فارسی را در تنظیمات گفتار گوشی بررسی کن.").setAutoCancel(true).build()
                    runCatching {nm.notify(745,warning)}
                }
            } finally {
                engine?.shutdown()
                engine=null
                queue.unlock()
                stopSelfResult(startId)
            }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {scope.cancel();engine?.stop();engine?.shutdown();super.onDestroy()}
}
internal fun parseReminder(text:String,base:Long):Long? {
    val numbers=listOf("صفر","یک","دو","سه","چهار","پنج","شش","هفت","هشت","نه","ده","یازده","دوازده")
    val t=normalized(text).replace("پس فردا","پسفردا").replace(" و نیم",":30").replace(" و ربع",":15")
        .replace(Regex("""ساعت\s+(\p{L}+)""")) { match ->
            val n=numbers.indexOf(match.groupValues[1])
            if(n<0) match.value else "ساعت $n"
        }
    val c=Calendar.getInstance().apply {timeInMillis=base}
    val day=when {
        "پسفردا" in t -> 2
        "فردا" in t -> 1
        "امروز" in t -> 0
        else -> null
    }
    val weekday=listOf("یکشنبه","دوشنبه","سهشنبه","چهارشنبه","پنجشنبه","جمعه","شنبه")
        .withIndex().filter { t.replace(" ","").contains(it.value) }.maxByOrNull {it.value.length}
    if(day!=null) c.timeInMillis=startDay(day)
    else if(weekday!=null) {
        c.timeInMillis=startDay()
        val delta=(weekday.index+1-c.get(Calendar.DAY_OF_WEEK)+7)%7
        c.add(Calendar.DATE,if(delta==0)7 else delta)
    }
    val match=Regex("""(?:ساعت\s*)(\d{1,2})(?:[:٫](\d{1,2}))?|(\d{1,2}):(\d{2})""").find(t)
    if(match==null && day==null && weekday==null)return null
    val old=Calendar.getInstance().apply {timeInMillis=base}
    var h=match?.let { it.groupValues[1].ifEmpty {it.groupValues[3]}.toInt() } ?: old.get(Calendar.HOUR_OF_DAY)
    val m=match?.let {it.groupValues[2].ifEmpty {it.groupValues[4]}.toIntOrNull() ?: 0} ?: old.get(Calendar.MINUTE)
    if(h>23 || m>59) return null
    if(match!=null && h==12 && ("شب" in t || "بامداد" in t)) h=0
    if(match!=null && h in 1..11 && listOf("عصر","شب","بعدازظهر","بعد از ظهر").any {it in t}) h+=12
    c.set(Calendar.HOUR_OF_DAY,h);c.set(Calendar.MINUTE,m);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0)
    return c.timeInMillis
}
