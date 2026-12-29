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
        /** Plain-language bullets in the pack language; empty when none passed the guards. */
        val summary: List<String>,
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
                        withContext(Dispatchers.IO) { analyse(text, targetLanguage) }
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
     * Both the translation and the bullet summary are best effort: the original is
     * already in hand, so any failure here just means that piece is left out.
     */
    private fun analyse(original: String, targetLanguage: String): SlipState.Ready {
        val summary = summarise(original, targetLanguage)
        val translated = translateIfSafe(original, targetLanguage)
        return SlipState.Ready(
            original = original,
            translated = translated,
            translationDropped = targetLanguage != ENGLISH && translated == null,
            summary = summary,
        )
    }

    private fun translateIfSafe(original: String, targetLanguage: String): String? {
        if (targetLanguage == ENGLISH || original.length > MAX_TRANSLATE_CHARS) return null
        return try {
            val raw = client.translate(original, AUTO, targetLanguage)
            SlipText.translationIfSafe(original, raw)
        } catch (error: Exception) {
            null
        }
    }

    /**
     * 105B turns the machine-read text into 2-5 English bullets; every number is
     * kept, then Mayura puts the bullets in the pack language. Both steps pass the
     * same strict number guard against the original slip text.
     */
    private fun summarise(original: String, targetLanguage: String): List<String> {
        if (original.length > MAX_SUMMARY_INPUT_CHARS) return emptyList()
        return try {
            val raw = client.simplify(original, SUMMARY_PROMPT)
            val english = SlipText.summaryIfSafe(original, raw)
            if (english.isEmpty() || targetLanguage == ENGLISH) {
                english
            } else {
                // Translate bullet by bullet: Mayura collapses newlines, and keeping
                // one call per bullet preserves the list layout.
                val translated = english.map { bullet ->
                    client.translate(bullet, ENGLISH, targetLanguage).trim()
                }
                if (translated.any { it.isBlank() }) {
                    emptyList()
                } else {
                    SlipText.summaryIfSafe(original, translated.joinToString("\n"))
                }
            }
        } catch (error: Exception) {
            emptyList()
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

        /** Leaves room for the summary prompt inside the proxy's 4,000-char prompt cap. */
        const val MAX_SUMMARY_INPUT_CHARS = 3000

        const val SUMMARY_PROMPT = """Summarize ONE prescription, bank slip or receipt for a Deaf reader as short bullet points in English.

Rules:
1. If this is a prescription, the bullets must be about the prescribed medicines and their dosage: medicine name, strength, how many tablets/doses, how often, when (before/after food) and for how many days. Put the medicine and its dosage in the same bullet where possible.
2. If this is a bank slip, receipt or form instead, list the key amounts, dates, reference numbers and what each line means.
3. NEVER describe how the slip looks: no mention of handwriting, ink, print, paper, layout, image quality, scan, photo, stamp, signature or "the document/prescription says". Only report facts a Deaf reader needs to act on.
4. Output 2 to 5 bullet points, one per line, each starting with "- ". No heading, no preamble, no explanation.
5. Keep every number, dose, amount, date, time and name EXACTLY as printed. Write quantities as digits as they appear; never round, convert, spell out or drop one. Include the patient/reference details needed so every printed number still appears somewhere in the bullets.
6. Do not add advice, diagnosis, causes or facts that are not in the slip.
7. Use short everyday words; each bullet under 15 words."""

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

    private const val MAX_BULLETS = 5

    /**
     * Bullet lines from a summary, or an empty list when the summary lost, changed
     * or invented any number on the slip (the same guard as the translation).
     */
    fun summaryIfSafe(original: String, raw: String): List<String> {
        val bullets = parseBullets(raw).filterNot { isAppearanceBullet(it) }
        if (bullets.isEmpty()) return emptyList()
        return if (ReplySimplifier.preservesNumbers(original, bullets.joinToString("\n"))) {
            bullets
        } else {
            emptyList()
        }
    }

    private val APPEARANCE = Regex(
        """\b(handwrit\w*|written by hand|hand-written|ink|paper|printed|printing|print|photograph\w*|photo\w*|scan\w*|blurry|blurred|illegible|legible|letterhead|layout|font|typeface|looks? like|appears? to be|signature|stamp)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * True for bullets that describe how the slip looks rather than what it says.
     * Prescription summaries must be about medicines and dosage, not paper or
     * handwriting; these lines are dropped before the number guard runs.
     */
    fun isAppearanceBullet(line: String): Boolean = APPEARANCE.containsMatchIn(line)

    /** Splits model output into clean bullet strings: strips "-", "•", "1." etc. */
    fun parseBullets(raw: String): List<String> =
        raw.lines()
            .map { line ->
                line.trim()
                    .removePrefix("-")
                    .removePrefix("•")
                    .removePrefix("*")
                    .trim()
                    .replace(Regex("^\\d+[.)]\\s*"), "")
                    .trim()
            }
            .filter { it.isNotEmpty() }
            .take(MAX_BULLETS)
}
