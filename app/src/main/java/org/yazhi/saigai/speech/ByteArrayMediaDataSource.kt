package org.yazhi.saigai.speech

import android.media.MediaDataSource

/**
 * Lets MediaPlayer read generated speech straight from memory (API 23+).
 *
 * M4 asks Bulbul to speak a sentence the user just confirmed. Writing that MP3 to
 * a cache file would mean transient audio on disk for no reason, so it is fed from
 * the byte array instead.
 */
class ByteArrayMediaDataSource(private val data: ByteArray) : MediaDataSource() {

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= data.size) return -1
        val available = (data.size - position).toInt()
        val count = minOf(size, available)
        System.arraycopy(data, position.toInt(), buffer, offset, count)
        return count
    }

    override fun getSize(): Long = data.size.toLong()

    override fun close() = Unit
}
