package org.yazhi.saigai.speech

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.yazhi.saigai.BuildConfig

/** Why a staff-speech attempt produced nothing usable. */
enum class Failure {
    MIC_UNAVAILABLE,
    NOTHING_RECORDED,
    EMPTY_TRANSCRIPT,
    OFFLINE,
    REFUSED,
    SERVER,

    /** Sarvam Prism was not confident the generated sentence kept the chosen meaning. */
    MEANING_CHECK,
}

/** Why a rewrite was not shown. The transcript is always shown regardless. */
enum class SimplifyNote {
    /** The call failed or returned nothing. */
    SKIPPED,

    /** The rewrite lost, changed or invented a number, so it was discarded. */
    NUMBERS_CHANGED,

    /** Sarvam Prism was not confident the rewrite kept the original meaning. */
    MEANING_CHANGED,
}

sealed interface SpeechState {
    data object Idle : SpeechState
    data class Recording(val seconds: Int) : SpeechState
    data object Working : SpeechState
    data class Ready(
        val transcript: String,
        val simplified: String?,
        val note: SimplifyNote?,
    ) : SpeechState

    data class Failed(val kind: Failure) : SpeechState
}

/**
 * Staff speech pipeline (M3): hold to record → Saaras v4 transcript → 105B rewrite.
 *
 * Invariants:
 *  - the transcript is always kept and shown, whatever happens to the rewrite;
 *  - the rewrite is dropped if [ReplySimplifier.preservesNumbers] fails;
 *  - the rewrite is also dropped unless Sarvam Prism is confident it kept the
 *    meaning; if that check cannot run, the rewrite is dropped too (fail closed);
 *  - audio lives only in memory (no file is ever opened);
 *  - recording stops itself at [MAX_SECONDS], Sarvam's REST limit.
 */
class StaffSpeechClient(
    private val client: ProxyClient = ProxyClient(BuildConfig.PROXY_BASE_URL),
) {

    var state by mutableStateOf<SpeechState>(SpeechState.Idle)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recorder: WavRecorder? = null
    private var ticker: Job? = null
    private var languageCode = TAMIL

    var language: String
        get() = languageCode
        set(value) {
            languageCode = value
        }

    fun startRecording(): Boolean {
        if (state is SpeechState.Recording || state is SpeechState.Working) return false

        val recorder = WavRecorder()
        if (!recorder.start()) {
            state = SpeechState.Failed(Failure.MIC_UNAVAILABLE)
            return false
        }
        this.recorder = recorder
        state = SpeechState.Recording(0)

        ticker = scope.launch {
            var seconds = 0
            while (isActive && seconds < MAX_SECONDS) {
                delay(1_000)
                seconds += 1
                state = SpeechState.Recording(seconds)
            }
            if (isActive) {
                // Hard stop at the REST limit rather than sending a rejected upload.
                ticker = null
                stopAndProcess()
            }
        }
        return true
    }

    fun stopAndProcess() {
        ticker?.cancel()
        ticker = null

        val recorder = this.recorder ?: return
        this.recorder = null

        val wav = recorder.stop()
        if (wav == null) {
            state = SpeechState.Failed(Failure.NOTHING_RECORDED)
            return
        }

        state = SpeechState.Working
        scope.launch {
            try {
                val transcript = withContext(Dispatchers.IO) { client.transcribe(wav, languageCode) }
                if (transcript.isBlank()) {
                    state = SpeechState.Failed(Failure.EMPTY_TRANSCRIPT)
                    return@launch
                }
                val simplified = withContext(Dispatchers.IO) { simplifySafely(transcript) }
                state = SpeechState.Ready(transcript, simplified.text, simplified.note)
            } catch (offline: IOException) {
                state = SpeechState.Failed(Failure.OFFLINE)
            } catch (proxy: ProxyException) {
                state = SpeechState.Failed(proxy.kind.toFailure())
            }
        }
    }

    /**
     * Rewrite is best-effort. Every failure path here keeps the transcript, which
     * is why a broad catch is correct: losing the rewrite is acceptable, losing the
     * staff member's words is not.
     */
    private fun simplifySafely(transcript: String): Simplified {
        val languageName = if (languageCode.startsWith("ta")) "Tamil" else "English"
        return try {
            val raw = ReplySimplifier.normalise(
                client.simplify(transcript, ReplySimplifier.systemPrompt(languageName))
            )
            when {
                raw.isBlank() -> Simplified(null, SimplifyNote.SKIPPED)
                !ReplySimplifier.preservesNumbers(transcript, raw) ->
                    Simplified(null, SimplifyNote.NUMBERS_CHANGED)
                // Numbers are checked first because that needs no network. Prism then
                // catches what the number guard cannot: "after food" -> "before food".
                !client.checkMeaning(ReplySimplifier.CHECK_REWRITE, transcript, raw) ->
                    Simplified(null, SimplifyNote.MEANING_CHANGED)
                else -> Simplified(raw, null)
            }
        } catch (error: Exception) {
            Simplified(null, SimplifyNote.SKIPPED)
        }
    }

    fun reset() {
        ticker?.cancel()
        ticker = null
        recorder?.cancel()
        recorder = null
        state = SpeechState.Idle
    }

    fun dispose() {
        reset()
        scope.cancel()
    }

    private data class Simplified(val text: String?, val note: SimplifyNote?)

    private fun ProxyException.Kind.toFailure(): Failure = when (this) {
        ProxyException.Kind.OFFLINE -> Failure.OFFLINE
        ProxyException.Kind.REFUSED -> Failure.REFUSED
        ProxyException.Kind.SERVER -> Failure.SERVER
        ProxyException.Kind.BAD_RESPONSE -> Failure.SERVER
    }

    private companion object {
        const val MAX_SECONDS = 30
        const val TAMIL = "ta-IN"
    }
}
