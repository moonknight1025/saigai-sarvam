package org.yazhi.saigai.speech

import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** A refused or failed call to the Saigai proxy, with a reason the UI can name. */
class ProxyException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind {
        /** No route to the proxy at all: airplane mode, dead Wi-Fi, DNS failure. */
        OFFLINE,

        /** The proxy answered but refused: quota, bad input, disabled. */
        REFUSED,

        /** The proxy or Sarvam failed upstream. */
        SERVER,

        /** Reached something that did not speak our protocol. */
        BAD_RESPONSE,
    }
}

/** What one /v1/doc/result call reported: "pending", "completed" or "failed". */
data class DocumentResult(
    val status: String,
    val text: String,
    val partial: Boolean,
    val truncated: Boolean,
)

/**
 * Minimal client for the Saigai proxy (M3).
 *
 * Uses HttpURLConnection and org.json — both already on the platform — so the app
 * gains no third-party networking dependency. The app holds no Sarvam key; the
 * proxy does, and this class only ever talks to [baseUrl].
 */
class ProxyClient(private val baseUrl: String) {

    fun transcribe(wav: ByteArray, languageCode: String): String {
        val boundary = "----saigai${System.nanoTime()}"
        val connection = open("/v1/stt")
        try {
            connection.setRequestProperty(
                "content-type",
                "multipart/form-data; boundary=$boundary",
            )
            connection.doOutput = true
            connection.outputStream.use { out ->
                writeField(out, boundary, "language_code", languageCode)
                writeFile(out, boundary, "file", "clip.wav", "audio/wav", wav)
                out.write("--$boundary--\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
            }
            val body = readBody(connection)
            return JSONObject(body).optString("transcript", "")
        } finally {
            connection.disconnect()
        }
    }

    fun simplify(text: String, systemPrompt: String): String {
        val payload = JSONObject().apply {
            put("model", "sarvam-105b-conversations")
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", text))
                },
            )
            put("max_tokens", 200)
        }.toString()

        val connection = open("/v1/chat")
        try {
            connection.setRequestProperty("content-type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val body = readBody(connection)
            return JSONObject(body).optString("content", "")
        } finally {
            connection.disconnect()
        }
    }

    /** Mayura translation of one short sentence into the selected pack language. */
    fun translate(text: String, sourceLanguageCode: String, targetLanguageCode: String): String {
        val payload = JSONObject().apply {
            put("input", text)
            put("source_language_code", sourceLanguageCode)
            put("target_language_code", targetLanguageCode)
        }.toString()

        val connection = open("/v1/translate")
        try {
            connection.setRequestProperty("content-type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val body = readBody(connection)
            return JSONObject(body).optString("translated_text", "")
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Sarvam Prism meaning check. [kind] is "rewrite" (staff speech) or "chips"
     * (word-chip sentence); the question itself lives in the proxy. Returns true
     * only when Prism is confident the [candidate] keeps the meaning of [source].
     * Throws on any failure, and callers treat a throw as "not checked" — which
     * means the generated text is not used.
     */
    fun checkMeaning(kind: String, source: String, candidate: String): Boolean {
        val payload = JSONObject().apply {
            put("kind", kind)
            put("source", source)
            put("candidate", candidate)
        }.toString()
        val body = postJson("/v1/check", payload)
        val json = JSONObject(body)
        if (!json.has("pass")) throw ProxyException(ProxyException.Kind.BAD_RESPONSE, "no_decision")
        return json.getBoolean("pass")
    }

    /**
     * Starts a Sarvam Vision read of one photo or PDF; returns the job id.
     * [languageCode] is an optional hint; null leaves Sarvam Vision on Indic.
     */
    fun startDocumentRead(bytes: ByteArray, mimeType: String, languageCode: String?): String {
        val boundary = "----saigai${System.nanoTime()}"
        val filename = if (mimeType == "application/pdf") "slip.pdf" else "slip.jpg"
        val connection = open("/v1/doc/parse")
        try {
            connection.setRequestProperty("content-type", "multipart/form-data; boundary=$boundary")
            connection.doOutput = true
            connection.outputStream.use { out ->
                if (languageCode != null) writeField(out, boundary, "language_code", languageCode)
                writeFile(out, boundary, "file", filename, mimeType, bytes)
                out.write("--$boundary--\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
            }
            val jobId = JSONObject(readBody(connection)).optString("job_id", "")
            if (jobId.isBlank()) throw ProxyException(ProxyException.Kind.BAD_RESPONSE, "no_job")
            return jobId
        } finally {
            connection.disconnect()
        }
    }

    /** One wait for a document read. The proxy itself waits up to ~12 s per call. */
    fun documentResult(jobId: String): DocumentResult {
        val body = postJson("/v1/doc/result", JSONObject().put("job_id", jobId).toString())
        val json = JSONObject(body)
        return DocumentResult(
            status = json.optString("status", "pending"),
            text = json.optString("text", ""),
            partial = json.optBoolean("partial", false),
            truncated = json.optBoolean("truncated", false),
        )
    }

    private fun postJson(path: String, payload: String): String {
        val connection = open(path)
        try {
            connection.setRequestProperty("content-type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            return readBody(connection)
        } finally {
            connection.disconnect()
        }
    }

    /** Bulbul MP3 for a sentence the user has confirmed (M4). */
    fun synthesize(text: String, languageCode: String, speaker: String): ByteArray {
        val payload = JSONObject().apply {
            put("text", text)
            put("language_code", languageCode)
            put("speaker", speaker)
        }.toString()

        val connection = open("/v1/tts")
        try {
            connection.setRequestProperty("content-type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                readBody(connection) // throws with the mapped reason
                throw ProxyException(ProxyException.Kind.BAD_RESPONSE, "http_$code")
            }
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(path: String): HttpURLConnection =
        (URL("${baseUrl.trimEnd('/')}$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("accept", "application/json")
        }

    private fun readBody(connection: HttpURLConnection): String {
        val code = connection.responseCode
        val ok = code in 200..299
        val stream: InputStream = if (ok) {
            connection.inputStream
        } else {
            connection.errorStream ?: connection.inputStream
        }
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        if (ok) return text

        val reason = runCatching { JSONObject(text).optString("error") }.getOrDefault("")
        val kind = when {
            code == HttpURLConnection.HTTP_UNAUTHORIZED ||
                code == HttpURLConnection.HTTP_FORBIDDEN ||
                code == 429 -> ProxyException.Kind.REFUSED
            code >= 500 -> ProxyException.Kind.SERVER
            else -> ProxyException.Kind.BAD_RESPONSE
        }
        throw ProxyException(kind, reason.ifBlank { "http_$code" })
    }

    private fun writeField(out: OutputStream, boundary: String, name: String, value: String) {
        out.write("--$boundary\r\n".toByteArray(Charsets.US_ASCII))
        out.write("Content-Disposition: form-data; name=\"$name\"\r\n\r\n".toByteArray(Charsets.US_ASCII))
        out.write(value.toByteArray(Charsets.UTF_8))
        out.write("\r\n".toByteArray(Charsets.US_ASCII))
    }

    private fun writeFile(
        out: OutputStream,
        boundary: String,
        name: String,
        filename: String,
        contentType: String,
        bytes: ByteArray,
    ) {
        out.write("--$boundary\r\n".toByteArray(Charsets.US_ASCII))
        out.write(
            "Content-Disposition: form-data; name=\"$name\"; filename=\"$filename\"\r\n"
                .toByteArray(Charsets.US_ASCII),
        )
        out.write("Content-Type: $contentType\r\n\r\n".toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.write("\r\n".toByteArray(Charsets.US_ASCII))
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 60_000
    }
}
