package org.yazhi.saigai.speech

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream

/**
 * Captures mono 16 kHz PCM16 into memory and returns a complete WAV file.
 *
 * Design note v1.1: no audio is stored. This class never opens a file — the
 * recording lives in a ByteArray and is handed straight to the proxy, then dropped.
 *
 * 16 kHz mono PCM16 is the format Sarvam's REST STT documents as preferred.
 */
class WavRecorder {

    private var record: AudioRecord? = null
    private var worker: Thread? = null
    @Volatile private var running = false
    private val pcm = ByteArrayOutputStream()

    fun start(): Boolean {
        if (running) return false
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        if (minBuffer <= 0) return false

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL,
                ENCODING,
                maxOf(minBuffer * 2, 8192),
            )
        } catch (security: SecurityException) {
            return false
        } catch (invalid: IllegalArgumentException) {
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }

        synchronized(pcm) { pcm.reset() }
        record = recorder
        running = true
        recorder.startRecording()
        worker = Thread({ pump(recorder) }, "saigai-audio").also { it.start() }
        return true
    }

    private fun pump(recorder: AudioRecord) {
        val chunk = ByteArray(3200)
        while (running) {
            val read = recorder.read(chunk, 0, chunk.size)
            if (read > 0) {
                synchronized(pcm) { pcm.write(chunk, 0, read) }
            }
        }
    }

    /** Stops capture and returns a WAV file, or null when nothing was captured. */
    fun stop(): ByteArray? {
        running = false
        worker?.join(500)
        worker = null
        release()
        val raw = synchronized(pcm) { pcm.toByteArray() }
        return if (raw.isEmpty()) null else withWavHeader(raw)
    }

    /** Stops capture and discards everything. */
    fun cancel() {
        running = false
        worker?.join(250)
        worker = null
        release()
        synchronized(pcm) { pcm.reset() }
    }

    private fun release() {
        record?.let { recorder ->
            runCatching { recorder.stop() }
            recorder.release()
        }
        record = null
    }

    private fun withWavHeader(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size + WAV_HEADER_BYTES)
        out.write("RIFF".toByteArray())
        out.le32(36 + data.size)
        out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray())
        out.le32(16) // PCM chunk size
        out.le16(1) // PCM
        out.le16(1) // mono
        out.le32(SAMPLE_RATE)
        out.le32(SAMPLE_RATE * BYTES_PER_SAMPLE) // byte rate
        out.le16(BYTES_PER_SAMPLE) // block align
        out.le16(BITS_PER_SAMPLE)
        out.write("data".toByteArray())
        out.le32(data.size)
        out.write(data)
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.le32(value: Int) {
        write(
            byteArrayOf(
                (value and 0xFF).toByte(),
                ((value shr 8) and 0xFF).toByte(),
                ((value shr 16) and 0xFF).toByte(),
                ((value shr 24) and 0xFF).toByte(),
            )
        )
    }

    private fun ByteArrayOutputStream.le16(value: Int) {
        write(
            byteArrayOf(
                (value and 0xFF).toByte(),
                ((value shr 8) and 0xFF).toByte(),
            )
        )
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        const val BITS_PER_SAMPLE = 16
        const val BYTES_PER_SAMPLE = BITS_PER_SAMPLE / 8
        const val WAV_HEADER_BYTES = 44
    }
}
