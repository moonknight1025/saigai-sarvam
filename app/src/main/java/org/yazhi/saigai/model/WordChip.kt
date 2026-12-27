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
    val texts: Map<String, String>,
) {
    fun text(packId: String): String = texts[packId] ?: texts[FALLBACK] ?: texts.values.first()

    private companion object {
        const val FALLBACK = "en"
    }
}

object WordCatalog {

    private const val CATALOG_VERSION = 2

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
            val textsObject = entry.getJSONObject("texts")
            val texts = textsObject.keys().asSequence().associateWith { key ->
                textsObject.getString(key)
            }
            WordChip(id = entry.getString("id"), texts = texts)
        }
    }
}
