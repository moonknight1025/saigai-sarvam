package org.yazhi.saigai.tts

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import org.yazhi.saigai.model.LanguagePack
import org.yazhi.saigai.model.Phrase

enum class SpeakerStatus {
    INITIALISING,
    READY,

    /** No bundled clip and no device voice for the selected pack. */
    VOICE_MISSING,
    UNAVAILABLE,
}

/**
 * Speech output for Quick Cards.
 *
 * Prefers the bundled `bulbul:v4-flash` clip for the selected pack (M2), so a card
 * speaks with the radio off and without a downloaded device voice. Device TTS is the
 * fallback for any card whose clip is missing, which is the only path that can still
 * report [SpeakerStatus.VOICE_MISSING].
 *
 * Since M5 the language comes from the pack, not a three-way toggle: adding a
 * language adds a pack, and this class needs no change.
 */
class PhraseSpeaker(private val appContext: Context) {

    var status by mutableStateOf(SpeakerStatus.INITIALISING)
        private set

    private var tts: TextToSpeech? = null
    private var media: MediaPlayer? = null
    private val queue = ArrayDeque<Utterance>()
    private var bundledAvailable = false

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
        status = if (bundledAvailable) SpeakerStatus.READY else SpeakerStatus.VOICE_MISSING
    }

    fun speak(phrase: Phrase, pack: LanguagePack) {
        queue.clear()
        releaseMedia()
        tts?.stop()

        val locale = Locale.forLanguageTag(pack.code)
        val bundled = CardAudio.isBundled(appContext, phrase.id, pack.id)
        val engineHasVoice = tts?.isLanguageAvailable(locale)?.let {
            it >= TextToSpeech.LANG_AVAILABLE
        } ?: false

        // Prefer the bundled clip; fall back to a device voice; stay silent only when
        // neither exists, which the UI reports rather than pretending to speak.
        if (bundled || engineHasVoice) {
            queue.addLast(
                Utterance(
                    assetPath = if (bundled) CardAudio.assetPath(phrase.id, pack.id) else null,
                    text = phrase.text(pack.id),
                    locale = locale,
                )
            )
        }
        playNext()
    }

    private fun playNext() {
        val next = queue.removeFirstOrNull() ?: return
        val assetPath = next.assetPath
        if (assetPath != null && playAsset(assetPath)) return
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
