package com.periovoice.ai

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.periovoice.core.Json
import com.periovoice.core.Vocab
import java.io.IOException
import java.util.Locale
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Offline speech recognition (Vosk), limited to the dental vocabulary. Audio is never stored or sent anywhere. */
class Listener(private val c: Context) {
    var partial: (String) -> Unit = {}
    var heard: (String, Int) -> Unit = { _, _ -> }
    var failed: (String) -> Unit = {}
    private var wanted: (() -> Unit)? = null
    private var model: Model? = null
    private var loaded = ""
    private var service: SpeechService? = null
    private var recognizer: Recognizer? = null
    private var loading = false
    val live get() = service != null

    /** [name] is a folder in assets: model-en-in or model-en-us. */
    fun start(name: String, ready: () -> Unit) {
        if (live) return
        wanted = ready
        if (loading) return
        if (model != null && loaded == name) { begin(); return }
        loading = true
        model?.close(); model = null
        StorageService.unpack(c, name, "speech", { m: Model -> loading = false; model = m; loaded = name; begin() },
            { e: IOException -> loading = false; failed("The speech model could not be opened: ${e.message}") })
    }

    private fun begin() {
        val ready = wanted ?: return // stopped while the model was loading
        try {
            val r = Recognizer(model, RATE, Json.write(Vocab.GRAMMAR + "[unk]"))
            r.setWords(true)
            recognizer = r
            service = SpeechService(r, RATE).also { it.startListening(events) }
            ready()
        } catch (e: Exception) { stop(); failed("The microphone could not be started. Another app may be using it.") }
    }

    fun pause(on: Boolean) { service?.setPause(on) }

    fun stop() {
        wanted = null
        service?.let { it.stop(); it.shutdown() }; service = null
        recognizer?.close(); recognizer = null
    }

    fun close() { stop(); if (!loading) { model?.close(); model = null } }

    private val events = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            val t = (Json.parse(hypothesis ?: return) as? Map<*, *>)?.get("partial") as? String ?: return
            if (t != "" && live) partial(t.replace("[unk]", "…"))
        }

        override fun onResult(hypothesis: String?) {
            if (!live) return
            val m = Json.parse(hypothesis ?: return) as? Map<*, *> ?: return
            val text = m["text"] as? String ?: return
            if (text == "") return
            // The least certain word decides, because one wrong digit is a wrong reading.
            val sure = (m["result"] as? List<*>)?.mapNotNull { ((it as? Map<*, *>)?.get("conf") as? Number)?.toDouble() }?.minOrNull() ?: 1.0
            heard(text, (sure * 100).toInt())
        }

        override fun onFinalResult(hypothesis: String?) {}
        override fun onError(exception: Exception?) { if (live) { stop(); failed("Listening stopped: ${exception?.message ?: "unknown error"}") } }
        override fun onTimeout() {}
    }

    private companion object { const val RATE = 16000f }
}

/** Reads entries back with the phone's own text-to-speech voice. */
class Speaker(c: Context, private val busy: (Boolean) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var id = 0
    private val done = Runnable { busy(false) }
    private val tts = TextToSpeech(c) { ok -> main.post { ready = ok == TextToSpeech.SUCCESS; if (ready) setUp() } }

    private fun setUp() {
        if (tts.setLanguage(Locale("en", "IN")) < 0) tts.setLanguage(Locale.US)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = finished(utteranceId)
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) = finished(utteranceId)
        })
    }

    // A short gap lets the room go quiet, so the app does not hear its own voice.
    private fun finished(u: String?) { main.post { if (u == id.toString()) { main.removeCallbacks(done); main.postDelayed(done, 250) } } }

    fun say(text: String, rate: Float) {
        if (!ready || text == "") return
        id++
        busy(true)
        tts.setSpeechRate(rate)
        val spoken = text.replace(Regex("-(?=\\d)"), "minus ").replace(Regex(" mm\\b"), " millimetres")
        if (tts.speak(spoken, TextToSpeech.QUEUE_FLUSH, Bundle(), id.toString()) != TextToSpeech.SUCCESS) busy(false)
        else { main.removeCallbacks(done); main.postDelayed(done, 2500L + spoken.length * 130) }
    }

    fun quiet() { tts.stop(); main.removeCallbacks(done); busy(false) }
    fun close() { main.removeCallbacks(done); tts.shutdown() }
}
