package com.example.voice

import android.annotation.SuppressLint
import android.media.*
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlin.math.max

internal fun matchesWake(text:String, phrase:String) =
    phrase.isNotBlank() && text.startsWith(phrase,true) &&
        (text.length==phrase.length || text[phrase.length] in " ،,؟")

internal class VoiceFault(val reason:String):Exception(reason)

internal object Mic {
    @SuppressLint("MissingPermission")
    suspend fun phrase(waitMs:Long, wake:Boolean, onLevel:(Float)->Unit,
                       onSpeech:(ShortArray)->Unit={}):List<ShortArray> = withContext(Dispatchers.IO) {
        val min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        if(min<=0) throw VoiceFault("ورودی میکروفون آماده نیست")
        val mic=AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,
            AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,max(min*2,6400))
        try {
            mic.startRecording()
            if(mic.recordingState!=AudioRecord.RECORDSTATE_RECORDING) throw VoiceFault("میکروفون در دسترس نیست")
            val frames=mutableListOf<ShortArray>()
            val pre=ArrayDeque<ShortArray>()
            var floor=75.0
            var quiet=0
            var voiced=0
            var index=0
            val deadline=SystemClock.elapsedRealtime()+waitMs
            while(isActive) {
                if(frames.isEmpty() && SystemClock.elapsedRealtime()>deadline) break
                val f=ShortArray(WakePattern.N)
                val read=mic.read(f,0,f.size)
                if(read<=0) throw VoiceFault("دسترسی به میکروفون قطع شد")
                val rms=WakePattern.rms(f)
                if(index++%4==0) onLevel((rms/2800).toFloat().coerceIn(0f,1f))
                val active=rms>max(100.0,floor*(if(frames.isEmpty()) 2.65 else 1.8))
                if(frames.isEmpty()) {
                    floor=.96*floor+.04*rms.coerceAtMost(floor*3)
                    pre.addLast(f)
                    if(pre.size>10) pre.removeFirst()
                    voiced=if(active) voiced+1 else 0
                    if(voiced<3) continue
                    frames.addAll(pre)
                    frames.forEach(onSpeech)
                } else {
                    frames.add(f)
                    onSpeech(f)
                    quiet=if(active) 0 else quiet+1
                    if(quiet >= (if(wake) 13 else 36) || frames.size >= (if(wake) 150 else 1500)) break
                }
            }
            frames
        } finally {
            runCatching { mic.stop() }
            mic.release()
            onLevel(0f)
        }
    }
}
