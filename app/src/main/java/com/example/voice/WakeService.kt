package com.example.voice

import android.app.*
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.JarvisApplication
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

class WakeService: Service() {
    companion object { val running = MutableStateFlow(false) }
    private val scope = MainScope()
    private val controller by lazy { VoiceAssistantController(application as JarvisApplication,scope) }
    private val lockedReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context:android.content.Context, intent:Intent) {
            controller.stop()
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancelChildren()
            if (intent.action == Intent.ACTION_USER_PRESENT && running.value) controller.start(currentPhrase)
        }
    }
    private var currentPhrase = ""
    override fun onCreate() {
        super.onCreate()
        androidx.core.content.ContextCompat.registerReceiver(this, lockedReceiver,
            android.content.IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun onBind(intent:Intent?) = null
    override fun onStartCommand(intent:Intent?, flags:Int, id:Int):Int {
        val phrase = intent?.getStringExtra("phrase").orEmpty().trim()
        if(phrase.isEmpty() || Build.VERSION.SDK_INT < 31) { stopSelf(); return START_NOT_STICKY }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("wake","فراخوان صوتی",NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 92, Intent(this,WakeService::class.java),PendingIntent.FLAG_IMMUTABLE)
        startForeground(729,NotificationCompat.Builder(this,"wake")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("جارویس • میکروفون فعال است")
            .setContentText("فراخوان محلی • فقط هنگام باز بودن قفل").setOngoing(true)
            .addAction(android.R.drawable.ic_delete,"توقف",stop).build())
        currentPhrase = phrase
        running.value = true
        controller.onIdle = { fatal ->
            if(fatal) stopSelf() else scope.launch { delay(550); controller.start(phrase) }
        }
        controller.start(phrase)
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        unregisterReceiver(lockedReceiver)
        running.value=false
        controller.stop()
        scope.cancel()
        super.onDestroy()
    }
}
