package org.yazhi.saigai.speech

import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.yazhi.saigai.BuildConfig

sealed interface WordState {
    data object Idle : WordState
    data object Composing : WordState

    /** A sentence was generated and is waiting for the user's explicit confirmation. */
    data class Ready(val sentence: String) : WordState
    data class Speaking(val sentence: String) : WordState
    data class Failed(val kind: Failure) : WordState
}

/**
 * Word chips → one short sentence → speak (M4).
 *
 * The brief is explicit: the user must confirm before Bulbul speaks. So composing
 * and speaking are separate calls — nothing is synthesized until [confirmAndSpeak],
 * and the confirmed sentence is the only thing sent to TTS. Before the user even
 * sees it, Sarvam Prism must agree the sentence says only the chosen meanings.
 */
class WordSentenceClient(
    private val client: ProxyClient = ProxyClient(BuildConfig.PROXY_BASE_URL),
) {

    var state by mutableStateOf<WordState>(WordState.Idle)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var lastWords: List<String> = emptyList()
    private var lastLanguage = "ta-IN"

    fun compose(meanings: List<String>, languageCode: String) {
        if (meanings.isEmpty() || state is WordState.Composing) return
        lastWords = meanings
        lastLanguage = languageCode
        state = WordState.Composing

        scope.launch {
            try {
                // 105B composes in English, then Mayura translates the one sentence
                // into the selected pack language — one path for all 11 packs instead
                // of asking the chat model to speak ten languages on its own.
                val raw = withContext(Dispatchers.IO) {
                    client.simplify(meanings.joinToString(", "), wordPrompt())
                }
                val english = ReplySimplifier.normalise(raw)
                if (english.isBlank()) {
                    state = WordState.Failed(Failure.SERVER)
                    return@launch
                }
                // Sarvam Prism checks the English sentence says only the chosen
                // meanings, with no added claims, before it is translated or shown.
                // A failed or unreachable check means the sentence is not used.
                val faithful = withContext(Dispatchers.IO) {
                    client.checkMeaning(ReplySimplifier.CHECK_CHIPS, meanings.joinToString(", "), english)
                }
                if (!faithful) {
                    state = WordState.Failed(Failure.MEANING_CHECK)
                    return@launch
                }
                val sentence = if (languageCode == ENGLISH) {
                    english
                } else {
                    val translated = withContext(Dispatchers.IO) {
                        client.translate(english, ENGLISH, languageCode)
                    }
                    ReplySimplifier.translatedOrOriginal(english, translated)
                }
                state = WordState.Ready(sentence)
            } catch (offline: IOException) {
                state = WordState.Failed(Failure.OFFLINE)
            } catch (proxy: ProxyException) {
                state = WordState.Failed(
                    when (proxy.kind) {
                        ProxyException.Kind.OFFLINE -> Failure.OFFLINE
                        ProxyException.Kind.REFUSED -> Failure.REFUSED
                        else -> Failure.SERVER
                    }
                )
            }
        }
    }

    /** Returns false when there is nothing confirmed to speak. */
    fun confirmAndSpeak(languageCode: String = lastLanguage, speaker: String = ENGLISH_SPEAKER): Boolean {
        val ready = state as? WordState.Ready ?: return false
        state = WordState.Speaking(ready.sentence)

        scope.launch {
            try {
                val audio = withContext(Dispatchers.IO) {
                    client.synthesize(ready.sentence, languageCode, speaker)
                }
                play(audio, ready.sentence)
            } catch (error: Exception) {
                state = WordState.Failed(Failure.SERVER)
            }
        }
        return true
    }

    fun retry() {
        if (lastWords.isNotEmpty()) compose(lastWords, lastLanguage)
    }

    fun discard() {
        stopPlayback()
        state = WordState.Idle
    }

    fun dispose() {
        stopPlayback()
        scope.cancel()
    }

    private fun play(audio: ByteArray, sentence: String) {
        stopPlayback()
        val media = MediaPlayer()
        player = media
        try {
            media.setDataSource(ByteArrayMediaDataSource(audio))
            media.setOnCompletionListener {
                stopPlayback()
                state = WordState.Ready(sentence)
            }
            media.setOnErrorListener { _, _, _ ->
                stopPlayback()
                state = WordState.Failed(Failure.SERVER)
                true
            }
            media.prepare()
            media.start()
        } catch (error: Exception) {
            stopPlayback()
            state = WordState.Failed(Failure.SERVER)
        }
    }

    private fun stopPlayback() {
        val current = player ?: return
        player = null
        runCatching { current.stop() }
        runCatching { current.release() }
    }

    private fun wordPrompt(): String = """
        A Deaf user communicates by tapping word chips.

        Convey exactly the selected meanings as ONE short sentence in English.

        Rules:
        1. Output only the sentence. No quotes, no explanation, no preamble.
        2. Use only the selected meanings. Do not invent details, advice or greetings.
        3. Keep it under 15 words.
        4. Never claim that anything cures, prevents, treats or guarantees an outcome. If the chips are "pain" and "medicine", say that the person needs medicine for the pain — never that the medicine cures the pain. Express only a need or a request.
    """.trimIndent()

    private companion object {
        const val ENGLISH = "en-IN"
        const val ENGLISH_SPEAKER = "ishita_en_customer"
    }
}
