package com.example.voice

import android.app.KeyguardManager
import android.content.*
import android.media.MediaPlayer
import android.os.*
import android.speech.*
import android.speech.tts.*
import com.example.*
import com.example.data.repository.AiResult
import kotlinx.coroutines.*
import java.io.File
import java.util.Locale

class VoiceAssistantController(private val app: JarvisApplication, private val scope: CoroutineScope) {
    data class State(val status:String="آماده", val userText:String="", val assistantText:String="", val busy:Boolean=false)
    private var state = State()
    var onState: (State)->Unit = {}
    var onIdle: (Boolean)->Unit = {}
    private var recognizer: SpeechRecognizer? = null
    private var job: Job? = null
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var generation = 0
    private var file: File? = null
    private var background = false
    private fun locked() = background && app.getSystemService(KeyguardManager::class.java).isDeviceLocked
    private fun emit(next: State) { state = next; onState(next) }

    fun start(wake:String? = null) {
        stop()
        background = wake != null
        val token = generation
        emit(State(if (background) "منتظر فراخوان" else "گوش می‌دم…", busy=true))
        try {
            val engine = if (wake != null && Build.VERSION.SDK_INT >= 31)
                SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
            else SpeechRecognizer.createSpeechRecognizer(app)
            recognizer = engine
            engine.setRecognitionListener(object: RecognitionListener {
                override fun onReadyForSpeech(params:Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB:Float) {}
                override fun onBufferReceived(buffer:ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType:Int,params:Bundle?) {}
                override fun onError(error:Int) {
                    if(token != generation) return
                    val normal = error == 6 || error == 7
                    finish(if(normal) "صدایی دریافت نشد" else "تشخیص گفتار در دسترس نیست ($error)", !normal)
                }
                override fun onPartialResults(partialResults:Bundle?) {
                    if(token == generation && !background) emit(state.copy(userText=words(partialResults)))
                }
                override fun onResults(results:Bundle?) {
                    if(token != generation) return
                    val raw = words(results)
                    if (locked() || raw.isEmpty() || (wake != null && !matchesWake(raw,wake))) {
                        finish("آماده"); return
                    }
                    val text = if(wake == null) raw else raw.drop(wake.length).trimStart(' ', '،', ',','؟')
                    if(text.isBlank()) {
                        start("")
                        return
                    }
                    emit(State("دارم فکر می‌کنم…",text,busy=true))
                    job = scope.launch {
                        try {
                            when(val result = app.converse(text,true)) {
                                is AiResult.Error -> finish(result.message)
                                is AiResult.Success -> {
                                    if(locked()) { finish("گوشی قفل است"); return@launch }
                                    emit(state.copy(status="آماده‌سازی صدا…",assistantText=result.text))
                                    val audio = if(app.getSharedPreferences("voice",0).getBoolean("cloud",false))
                                        runCatching { GeminiSpeech.synthesize(app,result.text) }.getOrNull() else null
                                    ensureActive()
                                    if (locked()) finish("گوشی قفل است")
                                    else if(audio == null || !play(audio,token)) local(result.text, token)
                                }
                            }
                        } catch(e:CancellationException) { throw e }
                          catch(_:Exception) { finish("پاسخ آماده نشد") }
                    }
                }
            })
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, !background)
            })
        } catch(_:Exception) { finish("دسترسی یا موتور تشخیص گفتار را بررسی کن", true) }
    }
    private fun words(b:Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()

    private suspend fun play(bytes:ByteArray, token:Int):Boolean = runCatching {
        val f = File.createTempFile("speech", ".wav",app.cacheDir)
        file = f
        withContext(Dispatchers.IO) { f.writeBytes(bytes) }
        val p = MediaPlayer()
        player = p
        p.setDataSource(f.absolutePath)
        p.setOnPreparedListener { if(token == generation && !locked()) it.start() else if(token==generation) finish("قفل") }
        p.setOnCompletionListener { if(token == generation) finish("آماده") }
        p.setOnErrorListener { _,_,_ -> if(token == generation) local(state.assistantText,token); true }
        p.prepareAsync()
        emit(state.copy(status="صدای Gemini"))
        true
    }.getOrElse { currentCoroutineContext().ensureActive(); false }

    private fun local(text:String, token:Int) {
        emit(state.copy(status="صدای گوشی"))
        tts = TextToSpeech(app) { status -> scope.launch {
            if(token != generation) return@launch
            val engine = tts ?: return@launch
            if(locked() || status != TextToSpeech.SUCCESS || engine.setLanguage(Locale("fa","IR")) < 0) {
                finish("صدای فارسی گوشی آماده نیست"); return@launch
            }
            engine.setOnUtteranceProgressListener(object: UtteranceProgressListener() {
                override fun onStart(id:String?) {}
                override fun onDone(id:String?) { scope.launch { if(token == generation) finish("آماده") } }
                override fun onError(id:String?) { scope.launch { if(token == generation) finish("خطای پخش") } }
            })
            if(engine.speak(text.take(3900),TextToSpeech.QUEUE_FLUSH,null,"voice") == TextToSpeech.ERROR) finish("خطای پخش")
        } }
    }
    private fun finish(status:String, fatal:Boolean=false) {
        stop()
        emit(state.copy(status=status))
        onIdle(fatal)
    }
    fun stop() {
        generation++
        job?.cancel()
        recognizer?.destroy(); recognizer=null
        player?.release(); player=null
        file?.delete(); file=null
        tts?.stop(); tts?.shutdown(); tts=null
        emit(state.copy(status="آماده",busy=false))
    }
}

internal fun matchesWake(text:String, phrase:String):Boolean =
    phrase.isEmpty() || (text.startsWith(phrase,true) &&
        (text.length == phrase.length || text[phrase.length] in " ،,؟"))
