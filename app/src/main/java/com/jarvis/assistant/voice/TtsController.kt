package com.jarvis.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Wraps Android Text-to-Speech. Uses whatever offline voices the device has installed. */
@Singleton
class TtsController @Inject constructor(@ApplicationContext private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: (() -> Unit)? = null

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    /** Increments on every spoken word, so the orb's waveform can pulse in time with speech. */
    private val _wordTick = MutableStateFlow(0)
    val wordTick: StateFlow<Int> = _wordTick.asStateFlow()

    private val _voices = MutableStateFlow<List<Voice>>(emptyList())
    val voices: StateFlow<List<Voice>> = _voices.asStateFlow()

    fun init() {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.setOnUtteranceProgressListener(progress)
                _voices.value = runCatching { tts?.voices?.filter { !it.isNetworkConnectionRequired }?.sortedBy { it.name } }.getOrNull().orEmpty()
                pending?.invoke()
                pending = null
            }
        }
    }

    fun speak(text: String, languageTag: String, rate: Float, pitch: Float, voiceName: String) {
        val action = {
            val engine = tts
            if (engine != null && ready) {
                val locale = Locale.forLanguageTag(languageTag)
                val voice = _voices.value.firstOrNull { it.name == voiceName }
                if (voice != null) engine.voice = voice
                else if (engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) engine.language = locale
                else engine.language = Locale.forLanguageTag("en-IN")
                engine.setSpeechRate(rate)
                engine.setPitch(pitch)
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-${System.nanoTime()}")
            }
        }
        if (ready) action() else { pending = action; init() }
    }

    fun stop() {
        tts?.stop()
        _speaking.value = false
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        ready = false
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) { _speaking.value = true }
        override fun onDone(utteranceId: String?) { _speaking.value = false }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) { _speaking.value = false }
        override fun onError(utteranceId: String?, errorCode: Int) { _speaking.value = false }
        override fun onStop(utteranceId: String?, interrupted: Boolean) { _speaking.value = false }
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) { _wordTick.value = _wordTick.value + 1 }
    }
}
