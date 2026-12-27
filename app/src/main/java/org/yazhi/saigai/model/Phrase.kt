package org.yazhi.saigai.model

import android.content.Context
import org.json.JSONObject
import org.yazhi.saigai.R

/**
 * Quick Cards categories. Design doc §4: Hospital, Bank, Emergency, General.
 * The `key` matches the `category` field in res/raw/phrases.json and is validated
 * by scripts/check_m1.py.
 */
enum class PhraseCategory(val key: String) {
    HOSPITAL("hospital"),
    BANK("bank"),
    EMERGENCY("emergency"),
    GENERAL("general");

    companion object {
        fun fromKey(key: String): PhraseCategory =
            entries.firstOrNull { it.key == key }
                ?: throw IllegalArgumentException("Unknown phrase category: $key")
    }
}

/**
 * One Quick Card.
 *
 * Wording lives per language pack (M5) rather than in fixed `ta`/`en` fields, so
 * adding a language is a data change plus audio, not a code change. [id] stays
 * language-neutral and is the audio filename stem.
 */
data class Phrase(
    val id: String,
    val category: PhraseCategory,
    val texts: Map<String, String>,
) {
    fun text(packId: String): String = texts[packId] ?: texts[FALLBACK] ?: texts.values.first()

    private companion object {
        const val FALLBACK = "en"
    }
}

object PhraseCatalog {

    private const val CATALOG_VERSION = 2

    fun load(context: Context): List<Phrase> {
        val json = context.resources.openRawResource(R.raw.phrases).use { stream ->
            stream.bufferedReader().readText()
        }
        return parse(json)
    }

    /**
     * Catalog parser, deliberately free of Android APIs so it can be unit-tested on
     * the JVM (see PhraseCatalogTest). [load] is the only Android-aware part.
     */
    fun parse(json: String): List<Phrase> {
        val root = JSONObject(json)
        val declaredVersion = root.optInt("version", -1)
        require(declaredVersion == CATALOG_VERSION) {
            "phrases.json version $declaredVersion does not match catalog version $CATALOG_VERSION"
        }
        val array = root.getJSONArray("phrases")
        return (0 until array.length()).map { index ->
            val entry = array.getJSONObject(index)
            val textsObject = entry.getJSONObject("texts")
            val texts = textsObject.keys().asSequence().associateWith { key ->
                textsObject.getString(key)
            }
            require(texts.isNotEmpty()) { "phrase ${entry.getString("id")} has no wording" }
            Phrase(
                id = entry.getString("id"),
                category = PhraseCategory.fromKey(entry.getString("category")),
                texts = texts,
            )
        }
    }

    fun byCategory(phrases: List<Phrase>, category: PhraseCategory): List<Phrase> =
        phrases.filter { it.category == category }

    fun byId(phrases: List<Phrase>, id: String?): Phrase? =
        id?.let { wanted -> phrases.firstOrNull { it.id == wanted } }
}
