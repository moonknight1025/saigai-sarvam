package org.yazhi.saigai.speech

/**
 * Prompt and safety guard for the "simplify the staff reply" step (M3).
 *
 * Design note v1.1 requires that numbers, doses and amounts are never altered by
 * the rewrite. A language model cannot be trusted to honour that just because the
 * prompt asks, so the output is checked against the transcript and thrown away if
 * any numeric token changed. The caller then shows the original instead.
 */
object ReplySimplifier {

    /** Prism question kinds the proxy accepts on /v1/check. */
    const val CHECK_REWRITE = "rewrite"
    const val CHECK_CHIPS = "chips"

    /**
     * English name of a shipped pack language code, so the 105B prompt asks for a
     * rewrite in the selected language rather than only Tamil/English.
     */
    fun languageName(languageCode: String): String = when (languageCode.substringBefore('-')) {
        "ta" -> "Tamil"
        "hi" -> "Hindi"
        "kn" -> "Kannada"
        "te" -> "Telugu"
        "ml" -> "Malayalam"
        "bn" -> "Bengali"
        "mr" -> "Marathi"
        "gu" -> "Gujarati"
        "pa" -> "Punjabi"
        "od" -> "Odia"
        else -> "English"
    }

    private val NUMERIC = Regex("""\d+(?:[.,]\d+)?""")
    private val WHITESPACE = Regex("""\s+""")

    fun numericTokens(text: String): List<String> =
        NUMERIC.findAll(text).map { it.value }.toList()

    /**
     * True when [simplified] keeps every number from [transcript] and invents none.
     *
     * Deliberately strict equality rather than "contains": dropping a number is as
     * dangerous as changing one, and an extra number is worse still. When the guard
     * trips, the caller falls back to the untouched transcript.
     */
    fun preservesNumbers(transcript: String, simplified: String): Boolean =
        numericTokens(transcript).toSet() == numericTokens(simplified).toSet()

    /**
     * Picks the translated sentence only when it is usable: non-blank and still
     * carrying exactly the numbers of the sentence it came from. Otherwise the
     * original sentence is kept — the same number guard as the 105B rewrite.
     */
    fun translatedOrOriginal(original: String, translated: String): String {
        val candidate = normalise(translated)
        return if (candidate.isNotBlank() && preservesNumbers(original, candidate)) {
            candidate
        } else {
            original
        }
    }

    /** Collapses newlines and repeated whitespace so a rewrite stays one line. */
    fun normalise(text: String): String = text.replace(WHITESPACE, " ").trim()

    fun systemPrompt(languageName: String): String = """
        You rewrite ONE sentence of hospital or bank counter speech into short, simple $languageName for a Deaf reader.

        Rules:
        1. Reply with the rewritten sentence only. No explanation, no quotes, no preamble.
        2. Copy every number, dose, amount, date, time and proper name EXACTLY. Never round, convert, translate or reformat them.
        3. Do not add advice, diagnosis, causes or facts that are not already in the input.
        4. Use short sentences and everyday words.
        5. Keep the result under 25 words.
    """.trimIndent()
}
