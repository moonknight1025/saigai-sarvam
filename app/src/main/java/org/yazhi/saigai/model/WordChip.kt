package org.yazhi.saigai.model

import android.content.Context
import org.json.JSONObject
import org.yazhi.saigai.R

/**
 * One word chip. The [id] is a neutral meaning key (PAIN, HEAD) so a language pack
 * supplies only the words — the same chip works in every language (M5).
 */
data class WordChip(
    val id: String,
    val ta: String,
    val en: String,
) {
    fun label(mode: LanguageMode): String = when (mode) {
        LanguageMode.ENGLISH -> en
        else -> ta
    }
}

object WordCatalog {

    private const val CATALOG_VERSION = 1

    fun load(context: Context): List<WordChip> {
        val json = context.resources.openRawResource(R.raw.words).use { stream ->
            stream.bufferedReader().readText()
        }
        return parse(json)
    }

    /** Android-free so it is unit-testable; mirrors PhraseCatalog. */
    fun parse(json: String): List<WordChip> {
        val root = JSONObject(json)
        val version = root.optInt("version", -1)
        require(version == CATALOG_VERSION) {
            "words.json version $version does not match catalog version $CATALOG_VERSION"
        }
        val array = root.getJSONArray("words")
        return (0 until array.length()).map { index ->
            val entry = array.getJSONObject(index)
            WordChip(
                id = entry.getString("id"),
                ta = entry.getString("ta"),
                en = entry.getString("en"),
            )
        }
    }
}
