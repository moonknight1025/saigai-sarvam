package org.yazhi.saigai.sign

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON form of the recorded samples. Split out because it is pure string ↔ data, so
 * it can be unit-tested on the JVM without an Android Context.
 */
object SignSampleJson {

    private const val VERSION = 1

    fun parse(json: String): List<SignSample> {
        val root = JSONObject(json)
        val array = root.optJSONArray("samples") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val entry = array.optJSONObject(index) ?: return@mapNotNull null
            val label = entry.optString("label")
            val values = entry.optJSONArray("features") ?: return@mapNotNull null
            if (label.isBlank() || values.length() == 0) return@mapNotNull null
            SignSample(
                label = label,
                features = (0 until values.length()).map { values.getDouble(it).toFloat() },
            )
        }
    }

    fun write(samples: List<SignSample>): String {
        val array = JSONArray()
        samples.forEach { sample ->
            array.put(
                JSONObject().apply {
                    put("label", sample.label)
                    put("features", JSONArray().apply { sample.features.forEach { put(it.toDouble()) } })
                },
            )
        }
        return JSONObject().apply {
            put("version", VERSION)
            put("review_status", "recorded-in-app-unvalidated-isl")
            put("samples", array)
        }.toString(2)
    }
}

/**
 * Where recorded samples live.
 *
 * Samples are captured on the device and kept in app storage — they are the user's
 * own hand data and are never uploaded. A read-only `assets/signs.json` may ship
 * pre-recorded samples for a demo; both are merged so a shipped baseline plus local
 * recordings work together.
 */
class SignStore(private val context: Context) {

    private val file: File get() = File(context.filesDir, "signs.json")

    fun load(): List<SignSample> {
        val bundled = runCatching {
            context.assets.open(ASSET)
                .bufferedReader()
                .use { SignSampleJson.parse(it.readText()) }
        }.getOrDefault(emptyList())

        val recorded = runCatching {
            if (file.isFile) SignSampleJson.parse(file.readText()) else emptyList()
        }.getOrDefault(emptyList())

        // A baseline sample that was later re-recorded identically must not be counted
        // twice; dedupe keeps the on-screen sample count honest.
        return (bundled + recorded).distinct()
    }

    /**
     * JSON of only the user's own in-app recordings — what an export should share,
     * not the shipped baseline. Null when nothing has been recorded.
     */
    fun recordedJson(): String? {
        val recorded = loadRecorded()
        return if (recorded.isEmpty()) null else SignSampleJson.write(recorded)
    }

    fun append(sample: SignSample): List<SignSample> {
        val existing = loadRecorded() + sample
        runCatching { file.writeText(SignSampleJson.write(existing)) }
        return load()
    }

    fun clearRecorded(): List<SignSample> {
        runCatching { if (file.isFile) file.delete() }
        return load()
    }

    private fun loadRecorded(): List<SignSample> = runCatching {
        if (file.isFile) SignSampleJson.parse(file.readText()) else emptyList()
    }.getOrDefault(emptyList())

    private companion object {
        const val ASSET = "signs.json"
    }
}
