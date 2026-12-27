package org.yazhi.saigai.model

import android.content.Context
import org.json.JSONObject
import org.yazhi.saigai.R

/**
 * One language pack (M5).
 *
 * A pack is the whole experience for a language: screen text (Android resources),
 * phrase and word wording (`phrases.json` / `words.json`), the Bulbul `speaker`
 * used for generated audio, and the audio assets themselves.
 *
 * [reviewed] is honest metadata, not decoration: only English has been read by a
 * competent reader. Tamil is still pending from M0, and Hindi/Kannada/Telugu were
 * added during the hackathon and have never been checked by a native speaker.
 */
data class LanguagePack(
    val id: String,
    val code: String,
    val label: String,
    val speaker: String,
    val reviewed: Boolean,
)

object LanguagePacks {

    private const val VERSION = 1

    fun load(context: Context): List<LanguagePack> {
        val json = context.resources.openRawResource(R.raw.packs).use { stream ->
            stream.bufferedReader().readText()
        }
        return parse(json)
    }

    /** Android-free so it can be unit-tested; [load] is the only Android-aware part. */
    fun parse(json: String): List<LanguagePack> {
        val root = JSONObject(json)
        val version = root.optInt("version", -1)
        require(version == VERSION) { "packs.json version $version != $VERSION" }
        val array = root.getJSONArray("packs")
        return (0 until array.length()).map { index ->
            val entry = array.getJSONObject(index)
            LanguagePack(
                id = entry.getString("id"),
                code = entry.getString("code"),
                label = entry.getString("label"),
                speaker = entry.getString("speaker"),
                reviewed = entry.optBoolean("reviewed", false),
            )
        }
    }

    fun byId(packs: List<LanguagePack>, id: String?): LanguagePack =
        packs.firstOrNull { it.id == id } ?: packs.first()
}
