package org.yazhi.saigai.tts

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import org.yazhi.saigai.model.LanguageMode
import org.yazhi.saigai.model.Phrase

enum class SpeakerStatus {
    INITIALISING,
    READY,
    TAMIL_VOICE_MISSING,
    UNAVAILABLE,
}

/**
 * Speech output for Quick Cards.
 *
 * v1.0 spoke everything through Android's on-device TTS. M2 adds bundled
 * `bulbul:v4-flash` clips ([CardAudio]) and prefers them, so a device without a
 * Tamil voice pack still speaks Tamil. Device TTS remains the fallback for any
 * card whose clip is missing — that path is why [SpeakerStatus.TAMIL_VOICE_MISSING]
 * can still surface.
 *
 * "Both" plays Tamil then English, sequenced on playback completion rather than
 * by queueing two racing requests.
 */
class PhraseSpeaker(private val appContext: Context) {

    var status by mutableStateOf(SpeakerStatus.INITIALISING)
        private set

    private var tts: TextToSpeech? = null
    private var media: MediaPlayer? = null
    private val queue = ArrayDeque<Utterance>()
    private var tamilAvailable = false
    private var bundledAvailable = false

    private val tamil = Locale("ta", "IN")
    private val english = Locale("en", "IN")

    /** One thing to say: a bundled clip when available, otherwise device TTS. */
    private class Utterance(val assetPath: String?, val text: String, val locale: Locale)

    fun start() {
        if (tts != null) return
        bundledAvailable = CardAudio.hasAny(appContext)
        tts = TextToSpeech(appContext) { initStatus -> onInitialised(initStatus) }
    }

    fun stop() {
        queue.clear()
        releaseMedia()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun onInitialised(initStatus: Int) {
        val engine = tts ?: return
        if (initStatus != TextToSpeech.SUCCESS) {
            // Bundled clips do not need the engine at all.
            status = if (bundledAvailable) SpeakerStatus.READY else SpeakerStatus.UNAVAILABLE
            return
        }
        tamilAvailable = engine.isLanguageAvailable(tamil) >= TextToSpeech.LANG_AVAILABLE
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                playNext()
            }

            @Suppress("OVERRIDE_DEPRECATION")
            override fun onError(utteranceId: String?) {
                playNext()
            }
        })
        status = when {
            bundledAvailable || tamilAvailable -> SpeakerStatus.READY
            else -> SpeakerStatus.TAMIL_VOICE_MISSING
        }
    }

    fun speak(phrase: Phrase, mode: LanguageMode) {
        queue.clear()
        releaseMedia()
        tts?.stop()

        val tamilBundled = CardAudio.isBundled(appContext, phrase.id, CardAudio.TAMIL)
        val englishBundled = CardAudio.isBundled(appContext, phrase.id, CardAudio.ENGLISH)

        // Tamil is skipped only when neither a bundled clip nor a device voice can
        // produce it; the UI already surfaces tts_tamil_missing in that case.
        if (mode.showsTamil() && (tamilBundled || tamilAvailable)) {
            queue.addLast(
                Utterance(
                    assetPath = if (tamilBundled) CardAudio.assetPath(phrase.id, CardAudio.TAMIL) else null,
                    text = phrase.ta,
                    locale = tamil,
                )
            )
        }
        if (mode.showsEnglish() || queue.isEmpty()) {
            queue.addLast(
                Utterance(
                    assetPath = if (englishBundled) CardAudio.assetPath(phrase.id, CardAudio.ENGLISH) else null,
                    text = phrase.en,
                    locale = english,
                )
            )
        }

        playNext()
    }

    private fun playNext() {
        val next = queue.removeFirstOrNull() ?: return
        val assetPath = next.assetPath
        if (assetPath != null && playAsset(assetPath)) return
        // No usable clip: speak it with the device engine instead of going silent.
        val engine = tts ?: return
        engine.language = next.locale
        engine.speak(next.text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    private fun playAsset(assetPath: String): Boolean {
        val player = MediaPlayer()
        return try {
            appContext.assets.openFd(assetPath).use { descriptor ->
                player.setDataSource(
                    descriptor.fileDescriptor,
                    descriptor.startOffset,
                    descriptor.length,
                )
                player.setOnCompletionListener {
                    releaseMedia()
                    playNext()
                }
                player.setOnErrorListener { _, _, _ ->
                    releaseMedia()
                    playNext()
                    true
                }
                player.prepare()
                player.start()
            }
            media = player
            true
        } catch (error: Exception) {
            player.release()
            false
        }
    }

    private fun releaseMedia() {
        val current = media ?: return
        media = null
        runCatching { current.stop() }
        runCatching { current.release() }
    }

    private companion object {
        const val UTTERANCE_ID = "saigai-phrase"
    }
}
