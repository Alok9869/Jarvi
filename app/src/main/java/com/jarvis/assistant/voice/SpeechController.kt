package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ListenState {
    data object Idle : ListenState
    data class Listening(val partial: String = "") : ListenState
    data class Result(val text: String) : ListenState
    data class Error(val message: String) : ListenState
}

/**
 * Push-to-talk speech recognition using the device's own recogniser. The microphone is only
 * used between [start] and the end of the utterance; nothing records in the background.
 * Offline recognition is requested; whether it works offline depends on the device's
 * installed speech packs.
 */
@Singleton
class SpeechController @Inject constructor(@ApplicationContext private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow<ListenState>(ListenState.Idle)
    val state: StateFlow<ListenState> = _state.asStateFlow()

    /** Normalised microphone level 0..1 for the orb's listening waves. */
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /** Must be called on the main thread. */
    fun start(languageTag: String) {
        if (!isAvailable()) {
            _state.value = ListenState.Error("Speech recognition isn't available on this device. Type your command instead.")
            return
        }
        stop()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        _state.value = ListenState.Listening()
        try {
            r.startListening(intent)
        } catch (e: Exception) {
            _state.value = ListenState.Error("Couldn't start listening: ${e.message}")
            release()
        }
    }

    fun stop() {
        recognizer?.stopListening()
        release()
        if (_state.value is ListenState.Listening) _state.value = ListenState.Idle
        _level.value = 0f
    }

    fun consume() { _state.value = ListenState.Idle }

    private fun release() {
        recognizer?.destroy()
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            // rmsdB is roughly -2..10 on most devices.
            val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _level.value = _level.value * 0.5f + norm * 0.5f
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { _level.value = 0f }
        override fun onError(error: Int) {
            _level.value = 0f
            _state.value = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ListenState.Error("I didn't hear anything. Tap the mic and try again.")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> ListenState.Error("Microphone permission is needed for voice commands.")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    ListenState.Error("Offline speech isn't installed for this language. Type the command, or download the offline speech pack in your phone's settings.")
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> ListenState.Error("The recogniser is busy. Try again in a moment.")
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    ListenState.Error("This language isn't available for speech recognition on your device.")
                else -> ListenState.Error("Speech recognition stopped (code $error).")
            }
            release()
        }
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            _level.value = 0f
            _state.value = if (text.isBlank()) ListenState.Error("I didn't catch that.") else ListenState.Result(text)
            release()
        }
        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) _state.value = ListenState.Listening(text)
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
