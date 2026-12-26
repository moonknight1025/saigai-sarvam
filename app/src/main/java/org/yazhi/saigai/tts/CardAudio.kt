package org.yazhi.saigai.tts

import android.content.Context

/**
 * Bundled speech for Quick Cards (M2).
 *
 * Each card ships with a Tamil and an English clip synthesized once by
 * `scripts/generate_card_audio.py` with Sarvam `bulbul:v4-flash`, and stored as
 * `assets/audio/<phrase_id>_<lang>.mp3`.
 *
 * Why this exists: device Tamil voices are not guaranteed. On the reference
 * emulator the engine had to download a Tamil voice pack before it could speak,
 * which is exactly the situation a counter demo cannot afford. Bundled clips make
 * Quick Cards speak identically with the radio off.
 */
object CardAudio {

    private const val DIR = "audio"
    const val TAMIL = "ta"
    const val ENGLISH = "en"

    /** Asset path for one card, matching the generator's naming. */
    fun assetPath(phraseId: String, lang: String): String =
        "$DIR/${phraseId.replace('-', '_')}_$lang.mp3"

    /** True when this card's clip is actually packaged in the APK. */
    fun isBundled(context: Context, phraseId: String, lang: String): Boolean =
        runCatching { context.assets.openFd(assetPath(phraseId, lang)).close() }.isSuccess

    /** True when at least one bundled clip is present, so speech never needs TTS. */
    fun hasAny(context: Context): Boolean =
        runCatching { context.assets.list(DIR)?.isNotEmpty() == true }.getOrDefault(false)
}
