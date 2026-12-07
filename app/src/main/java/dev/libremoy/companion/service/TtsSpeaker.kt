package dev.libremoy.companion.service

import android.content.Context
import android.speech.tts.TextToSpeech
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TtsSpeaker @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null

    fun speak(text: String) {
        if (text.isBlank()) return
        if (tts == null) {
            pendingText = text
            tts = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.getDefault()
                    ready = true
                    pendingText?.let {
                        tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "libremoy_tts")
                        pendingText = null
                    }
                }
            }
        } else if (ready) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "libremoy_tts")
        } else {
            pendingText = text
        }
    }
}
