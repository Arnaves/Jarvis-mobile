
package com.jarvis.launcher.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Deep male voice preference with subtle futuristic delivery. */
class Speaker(context: Context) {

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private var ready = false
    private var tts: TextToSpeech? = null

    private val main = android.os.Handler(
        android.os.Looper.getMainLooper()
    )

    private val callbacks =
        ConcurrentHashMap<String, () -> Unit>()

    // JARVIS voice tuning
    private val deepPitch = 0.82f
    private val speechSpeed = 0.94f

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                configure()
            }
        }
    }

    private fun configure() {
        val t = tts ?: return

        val english = Locale.UK

        if (t.isLanguageAvailable(english) >=
            TextToSpeech.LANG_AVAILABLE
        ) {
            t.language = english
        }

        val voices: Set<Voice> =
            runCatching { t.voices }.getOrNull().orEmpty()

        val preferred = voices
            .filter {
                it.locale.language == "en" &&
                !it.isNetworkConnectionRequired &&
                !it.name.contains("female", true)
            }
            .sortedWith(
                compareByDescending<Voice> {
                    it.name.contains("male", true)
                }.thenByDescending {
                    it.locale.country == "GB"
                }.thenByDescending {
                    it.quality
                }
            )
            .firstOrNull()

        preferred?.let {
            runCatching { t.voice = it }
        }

        applyVoiceSettings()

        t.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {

                override fun onStart(id: String?) {
                    _speaking.value = true
                }

                override fun onDone(id: String?) {
                    _speaking.value = false
                    fire(id)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    _speaking.value = false
                    fire(id)
                }

                override fun onStop(
                    id: String?,
                    interrupted: Boolean
                ) {
                    _speaking.value = false
                    fire(id)
                }
            }
        )
    }

    private fun applyVoiceSettings() {
        val t = tts ?: return
        t.setPitch(deepPitch)
        t.setSpeechRate(speechSpeed)
    }

    private fun fire(id: String?) {
        val callback = id?.let {
            callbacks.remove(it)
        } ?: return

        main.post(callback)
    }

    fun speak(
        text: String,
        onDone: (() -> Unit)? = null
    ) {
        val clean = text
            .replace(Regex("[*_#`>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (!ready || clean.isEmpty()) {
            onDone?.let { main.post(it) }
            return
        }

        val id = "jarvis-${System.nanoTime()}"

        if (onDone != null) {
            callbacks[id] = onDone
        }

        val pending = callbacks.keys.filter {
            it != id
        }

        val result = tts?.speak(
            clean,
            TextToSpeech.QUEUE_FLUSH,
            null,
            id
        )

        pending.forEach { fire(it) }

        if (result != TextToSpeech.SUCCESS) {
            fire(id)
        }
    }

    fun enqueue(text: String) {
        val clean = text
            .replace(Regex("[*_#`>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (!ready || clean.isEmpty()) return

        tts?.speak(
            clean,
            TextToSpeech.QUEUE_ADD,
            null,
            "jarvis-${System.nanoTime()}"
        )
    }

    fun setLanguage(tag: String) {
        val t = tts ?: return
        if (!ready) return

        val loc = if (tag.isBlank()) {
            Locale.UK
        } else {
            Locale.forLanguageTag(tag)
        }

        if (t.isLanguageAvailable(loc) >=
            TextToSpeech.LANG_AVAILABLE
        ) {
            t.language = loc
            applyVoiceSettings()
        }
    }

    fun stop() {
        tts?.stop()
        _speaking.value = false
        callbacks.keys.toList().forEach {
            fire(it)
        }
    }
}
