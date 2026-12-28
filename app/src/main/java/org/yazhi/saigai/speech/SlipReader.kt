package org.yazhi.saigai.speech

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.yazhi.saigai.BuildConfig

sealed interface SlipState {
    data object Idle : SlipState
    data object Reading : SlipState

    /**
     * [original] is always what Sarvam Vision read and is always shown. [translated]
     * is shown beside it only when Mayura kept every number; otherwise it is null.
     */
    data class Ready(
        val original: String,
        val translated: String?,
        val translationDropped: Boolean,
    ) : SlipState

    data object Empty : SlipState
    data class Failed(val kind: Failure) : SlipState
}

/**
 * Read a slip (prescription, bank form, receipt) the staff member hands over.
 *
 * Photo → Sarvam Vision (Document AI) reads the text → Mayura translates it into
 * the reader's pack language → the same number guard as every other Sarvam step.
 *
 * Invariants:
 *  - only the photo the user picks is sent, through the proxy; nothing is kept;
 *  - the machine-read original is always shown, so a dose is never hidden behind
 *    a translation;
 *  - a translation that loses, changes or invents a number is dropped.
 */
class SlipReader(
    private val client: ProxyClient = ProxyClient(BuildConfig.PROXY_BASE_URL),
) {

    var state by mutableStateOf<SlipState>(SlipState.Idle)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun read(resolver: ContentResolver, uri: Uri, targetLanguage: String) {
        if (state is SlipState.Reading) return
        state = SlipState.Reading

        scope.launch {
            try {
                val jpeg = withContext(Dispatchers.IO) { loadAsJpeg(resolver, uri) }
                if (jpeg == null) {
                    state = SlipState.Failed(Failure.NOTHING_RECORDED)
                    return@launch
                }
                val jobId = withContext(Dispatchers.IO) {
                    client.startDocumentRead(jpeg, "image/jpeg", languageCode = null)
                }

                var done: DocumentResult? = null
                var waits = 0
                while (done == null && waits < MAX_WAITS) {
                    val next = withContext(Dispatchers.IO) { client.documentResult(jobId) }
                    if (next.status != "pending") done = next
                    waits += 1
                }

                val finished = done
                state = when {
                    finished == null || finished.status == "failed" -> SlipState.Failed(Failure.SERVER)
                    finished.text.isBlank() -> SlipState.Empty
                    else -> {
                        val text = finished.text
                        withContext(Dispatchers.IO) { translate(text, targetLanguage) }
                    }
                }
            } catch (offline: IOException) {
                state = SlipState.Failed(Failure.OFFLINE)
            } catch (proxy: ProxyException) {
                state = SlipState.Failed(
                    when (proxy.kind) {
                        ProxyException.Kind.OFFLINE -> Failure.OFFLINE
                        ProxyException.Kind.REFUSED -> Failure.REFUSED
                        else -> Failure.SERVER
                    }
                )
            }
        }
    }

    /**
     * Translation is best effort: the original is already in hand, so any failure
     * here just means the original is shown alone.
     */
    private fun translate(original: String, targetLanguage: String): SlipState.Ready {
        if (targetLanguage == ENGLISH || original.length > MAX_TRANSLATE_CHARS) {
            return SlipState.Ready(original, null, translationDropped = targetLanguage != ENGLISH)
        }
        return try {
            val raw = client.translate(original, AUTO, targetLanguage)
            val kept = SlipText.translationIfSafe(original, raw)
            SlipState.Ready(original, kept, translationDropped = kept == null)
        } catch (error: Exception) {
            SlipState.Ready(original, null, translationDropped = true)
        }
    }

    fun dispose() {
        scope.cancel()
    }

    private companion object {
        const val ENGLISH = "en-IN"
        const val AUTO = "auto"

        /** The proxy waits ~12 s per call, so this is roughly a minute in total. */
        const val MAX_WAITS = 5

        /** Matches the proxy's /v1/translate cap. */
        const val MAX_TRANSLATE_CHARS = 1000

        /** Long edge of the uploaded photo: enough for print, far under the 4 MB cap. */
        const val MAX_EDGE_PX = 1600
        const val JPEG_QUALITY = 85

        /** Decodes the picked image at a modest size and re-encodes it as JPEG. */
        fun loadAsJpeg(resolver: ContentResolver, uri: Uri): ByteArray? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE_PX) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return null

            val longEdge = maxOf(decoded.width, decoded.height)
            val bitmap = if (longEdge > MAX_EDGE_PX) {
                val scale = MAX_EDGE_PX.toFloat() / longEdge
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true,
                ).also { if (it !== decoded) decoded.recycle() }
            } else {
                decoded
            }

            return ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                bitmap.recycle()
                out.toByteArray()
            }
        }
    }
}

/** Pure text rules for the slip reader, kept apart so they run as JVM unit tests. */
object SlipText {
    /**
     * The translation, or null when it must not be shown: blank, or any number on
     * the slip was lost, changed or invented. A slip is mostly numbers (doses,
     * amounts, dates), so this is the same strict guard as the staff rewrite.
     */
    fun translationIfSafe(original: String, translated: String): String? {
        val candidate = translated.trim()
        return if (candidate.isNotBlank() && ReplySimplifier.preservesNumbers(original, candidate)) {
            candidate
        } else {
            null
        }
    }
}
