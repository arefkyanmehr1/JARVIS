package com.example.voice

import android.media.*
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.*
import okio.ByteString
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

internal class LiveSession(key:String, model:String, instruction:String, private val sms:VoiceSms?,voice:String): AutoCloseable {
    companion object {
        private val client=OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS)
            .readTimeout(0,TimeUnit.SECONDS).pingInterval(15,TimeUnit.SECONDS).build()
    }
    private val events=Channel<String>(256)
    private val setup=JSONObject("""{
        "setup":{
            "model":"models/$model",
            "generationConfig":{"responseModalities":["AUDIO"],
                "speechConfig":{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"$voice"}}}},
            "systemInstruction":{"parts":[{}]},
            "inputAudioTranscription":{},"outputAudioTranscription":{},
            "realtimeInputConfig":{"automaticActivityDetection":{"disabled":true}}
        }
    }""").apply {
        if(sms!=null) getJSONObject("setup").put("tools",VoiceSms.definition)
        getJSONObject("setup").getJSONObject("systemInstruction").getJSONArray("parts")
            .getJSONObject(0).put("text",instruction)
    }
    private val socket=client.newWebSocket(Request.Builder()
        .url("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key="+Uri.encode(key))
        .build(),object:WebSocketListener() {
        override fun onOpen(webSocket:WebSocket,response:Response) { webSocket.send(setup.toString()) }
        override fun onMessage(webSocket:WebSocket,bytes:ByteString) = onMessage(webSocket,bytes.utf8())
        override fun onMessage(webSocket:WebSocket,text:String) {
            if(!events.trySend(text).isSuccess) webSocket.cancel()
        }
        override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?) {
            events.close(VoiceFault(when(response?.code) {
                400,401,403 -> "کلید یا مجوز Gemini Live را بررسی کن"
                429 -> "سهمیهٔ Gemini Live تمام شده"
                else -> "ارتباط زنده برقرار نشد. اینترنت و دسترسی به Gemini را بررسی کن"
            }))
        }
        override fun onClosed(webSocket:WebSocket,code:Int,reason:String) {
            events.close(VoiceFault(when {
                reason.contains("quota",true) || code==1013 -> "محدودیت سهمیهٔ Gemini Live"
                code==1008 -> "دسترسی مدل یا کلید Gemini Live تأیید نشد"
                else -> "جلسهٔ صوتی بسته شد ($code)"
            }))
        }
        override fun onClosing(webSocket:WebSocket,code:Int,reason:String) { webSocket.close(1000,null); onClosed(webSocket,code,reason) }
    })

    suspend fun ready() {
        val first=withTimeoutOrNull(8000) { JSONObject(events.receive()) } ?: throw VoiceFault("مهلت اتصال زنده تمام شد")
        if(!first.has("setupComplete")) throw VoiceFault("مدل صوتی درخواست اتصال را نپذیرفت")
    }
    private fun input(json:String) {
        if(!socket.send("""{"realtimeInput":$json}""")) throw VoiceFault("اتصال صوتی قطع شد")
    }
    private var started=false
    fun frame(f:ShortArray) {
        if(!started) {input("""{"activityStart":{}}""");started=true}
        val buf=ByteBuffer.allocate(f.size*2).order(ByteOrder.LITTLE_ENDIAN)
        buf.asShortBuffer().put(f)
        val b64=Base64.encodeToString(buf.array(),Base64.NO_WRAP)
        input("""{"audio":{"data":"$b64","mimeType":"audio/pcm;rate=16000"}}""")
    }

    suspend fun response(speaking:()->Unit,level:(Float)->Unit):Pair<String,String> = withContext(Dispatchers.IO) {
        input("""{"activityEnd":{}}""")
        started=false
        val user=StringBuilder()
        val answer=StringBuilder()
        var track:AudioTrack?=null
        var written=0L
        var waitingForToolAudio=false
        var nudged=false
        try {
            withTimeout(90000L) {
                while(true) {
                    val event=withTimeoutOrNull(if(waitingForToolAudio) 18000L else if(written==0L) 12000L else 8000L) { events.receive() }
                        ?: throw VoiceFault("پاسخ صوتی به‌موقع نرسید")
                    val packet=JSONObject(event)
                    if(packet.has("error") || packet.has("goAway")) throw VoiceFault("جلسهٔ Gemini Live پایان یافت")
                    val calls=packet.optJSONObject("toolCall")?.optJSONArray("functionCalls")
                    if(calls!=null && sms!=null) {
                        val reply=sms.answer(calls)
                        if(!sms.allowed()) throw VoiceFault("برای پیامک قفل گوشی را باز کن")
                        if(!socket.send(reply)) throw VoiceFault("اتصال هنگام جست‌وجو قطع شد")
                        waitingForToolAudio=true
                    }
                    val content=packet.optJSONObject("serverContent") ?: continue
                    content.optJSONObject("inputTranscription")?.let { user.append(it.optString("text")) }
                    content.optJSONObject("outputTranscription")?.let { answer.append(it.optString("text")) }
                    val parts=content.optJSONObject("modelTurn")?.optJSONArray("parts")
                    if(parts!=null) for(i in 0 until parts.length()) {
                        val data=parts.getJSONObject(i).optJSONObject("inlineData") ?: continue
                        if(!data.optString("mimeType").startsWith("audio/pcm")) continue
                        val pcm=Base64.decode(data.getString("data"), Base64.DEFAULT)
                        if(pcm.isEmpty()) continue
                        waitingForToolAudio=false
                        if(track==null) {
                            track=AudioTrack.Builder()
                                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                                .setAudioFormat(AudioFormat.Builder().setSampleRate(24000)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                                .setBufferSizeInBytes(maxOf(12000,AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT)))
                                .setTransferMode(AudioTrack.MODE_STREAM).build()
                            track!!.play()
                            speaking()
                        }
                        var off=0
                        while(off<pcm.size) {
                            ensureActive()
                            val count=track!!.write(pcm,off,minOf(2400,pcm.size-off))
                            if(count<=0) throw VoiceFault("پخش صدا متوقف شد")
                            off+=count
                            written+=count/2
                        }
                        level((pcm.indices.step(16).maxOfOrNull { kotlin.math.abs(pcm[(it+1).coerceAtMost(pcm.lastIndex)].toInt()) } ?: 0)/128f)
                    }
                    if(content.optBoolean("turnComplete")) {
                        if(waitingForToolAudio && !nudged) {
                            nudged=true
                            input("""{"text":"نتیجهٔ همین جست‌وجو را حالا مستقیم و با صدا به کاربر بگو."}""")
                        } else break
                    }
                }
                if(written==0L) throw VoiceFault("مدل صوتی صدایی برنگرداند")
                withTimeoutOrNull(2500) { while(track!!.playbackHeadPosition.toLong()<written) delay(25) }
                delay(140)
            }
            user.toString().trim() to answer.toString().trim()
        } finally {
            runCatching { track?.pause(); track?.flush() }
            track?.release()
            level(0f)
        }
    }
    override fun close() { socket.cancel(); events.cancel() }
}
