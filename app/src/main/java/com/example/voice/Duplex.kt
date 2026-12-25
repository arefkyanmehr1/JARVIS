package com.example.voice

import android.annotation.SuppressLint
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.*
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Explicit, timed foreground sessions only. Never used to detect a wake phrase. */
internal object Duplex {
    private val client=OkHttpClient.Builder().connectTimeout(7,TimeUnit.SECONDS).readTimeout(0,TimeUnit.SECONDS).build()
    @SuppressLint("MissingPermission")
    suspend fun run(key:String,instruction:String,ready:()->Unit) = coroutineScope {
        val packets=Channel<String>(128)
        val request=Request.Builder().url("wss://generativelanguage.googleapis.com/v1beta/interactions/live")
            .header("x-goog-api-key",key).build()
        val socket=client.newWebSocket(request,object:WebSocketListener() {
            override fun onOpen(ws:WebSocket,res:Response) {
                val config=JSONObject("""{"event_type":"interaction.create","model":"gemini-live-duplex-1",
                    "store":false,"generation_config":{"speech_config":[{"voice":"Fola"}],
                    "audio_config":{"input_stream":"audio/pcm;rate=16000"}}}""")
                ws.send(config.put("system_instruction",instruction).toString())
            }
            override fun onMessage(ws:WebSocket,text:String) { if(!packets.trySend(text).isSuccess) ws.cancel() }
            override fun onMessage(ws:WebSocket,bytes:ByteString)=onMessage(ws,bytes.utf8())
            override fun onFailure(ws:WebSocket,t:Throwable,response:Response?) {
                packets.close(VoiceFault("اتصال Duplex برقرار نشد • Live 1 را امتحان کن"))
            }
            override fun onClosing(ws:WebSocket,code:Int,reason:String) {
                ws.close(1000,null);packets.close(VoiceFault("مکالمهٔ هم‌زمان بسته شد"))
            }
        })
        try {
            val ack=withTimeoutOrNull(9000) { JSONObject(packets.receive()).optString("event_type") }
            if(ack!="interaction.created" && ack!="interaction.connected")
                throw VoiceFault("Duplex آماده نشد • مدل Live 1 را انتخاب کن")
            val mic=AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,maxOf(12800,AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)))
            val echo=runCatching { AcousticEchoCanceler.create(mic.audioSessionId)?.apply { setEnabled(true) } }.getOrNull()
            try {
                val track=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(AudioFormat.Builder()
                    .setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(maxOf(12000,AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT))).build()
                try {
                    track.play()
                    mic.startRecording()
                    ready()
                    withTimeoutOrNull(180000L) {
                        val sender=launch(Dispatchers.IO) {
                            val buf=ByteArray(3200)
                            while(isActive) {
                                val n=mic.read(buf,0,buf.size)
                                if(n<=0) throw VoiceFault("میکروفون Duplex قطع شد")
                                WakeService.level.value=(0 until n/2 step 12).maxOfOrNull { kotlin.math.abs(buf[it*2+1].toInt())/128f } ?: 0f
                                val data=Base64.encodeToString(buf,0,n,Base64.NO_WRAP)
                                if(!socket.send("""{"event_type":"input.audio.append","data":"$data"}""") || socket.queueSize()>96000)
                                    throw VoiceFault("شبکه برای مکالمهٔ هم‌زمان کند است")
                            }
                        }
                        try {
                            while(isActive) {
                                val event=JSONObject(packets.receive())
                                when(event.optString("event_type")) {
                                    "output.audio.append" -> {
                                        val pcm=Base64.decode(event.getString("data"),Base64.DEFAULT)
                                        var pos=0
                                        while(pos<pcm.size) {
                                            ensureActive()
                                            val n=track.write(pcm,pos,minOf(2400,pcm.size-pos))
                                            if(n<=0) throw VoiceFault("خطای پخش Duplex")
                                            pos+=n
                                        }
                                    }
                                    "interaction.completed" -> break
                                    "error","interaction.failed" -> throw VoiceFault("جلسهٔ Duplex خطا داد")
                                }
                            }
                        } finally { sender.cancelAndJoin() }
                    }
                } finally { runCatching { track.pause(); track.flush() };track.release() }
            } finally { echo?.release();runCatching { mic.stop() };mic.release() }
        } finally {
            socket.send("""{"event_type":"interaction.complete"}""")
            socket.close(1000,null)
            packets.cancel()
        }
    }
}
