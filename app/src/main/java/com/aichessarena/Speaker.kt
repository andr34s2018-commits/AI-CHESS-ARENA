package com.aichessarena

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** Membacakan dialog AI; speak() baru selesai setelah suaranya selesai. */
class Speaker(context: Context) {
    private var ready = false
    private val pending = ConcurrentHashMap<String, () -> Unit>()
    private val tts = TextToSpeech(context) { ready = it == TextToSpeech.SUCCESS }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) = finish(id)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = finish(id)
            override fun onStop(id: String, interrupted: Boolean) = finish(id)
        })
    }

    private fun finish(id: String) { pending.remove(id)?.invoke() }

    suspend fun speak(text: String, white: Boolean) {
        val clean = text.replace(Regex("[*_`#~\\p{So}]"), "").trim()
        // Mesin TTS butuh sesaat untuk siap setelah aplikasi dibuka.
        withTimeoutOrNull(3_000) { while (!ready) kotlinx.coroutines.delay(100) }
        if (!ready || clean.isEmpty()) return
        val id = UUID.randomUUID().toString()
        withTimeoutOrNull(60_000) {
            suspendCancellableCoroutine<Unit> { c ->
                pending[id] = { if (c.isActive) c.resume(Unit) }
                c.invokeOnCancellation { pending.remove(id); tts.stop() }
                tts.language = Locale("id", "ID")
                tts.setPitch(if (white) 1.2f else 0.75f)
                if (tts.speak(clean.take(500), TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) finish(id)
            }
        }
    }

    fun stop() { tts.stop() }
    fun shutdown() = tts.shutdown()
}
