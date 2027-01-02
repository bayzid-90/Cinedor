package com.example.data.remote

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec

/**
 * Some servers answer "from here to the end" with only the next few MB ("Content-Range: bytes 0-2097151/2414667149").
 * The player would take the end of that piece for the end of the film. Here the next piece is asked for until the
 * whole file has come. Answers that are complete, and requests for a certain part, go through as they are.
 */
@UnstableApi
class WholeFile(private val upstream: DataSource) : DataSource by upstream {
    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = WholeFile(upstream.createDataSource())
    }

    private var asked: DataSpec? = null
    private var at = 0L
    /** The size of the whole file, when the answer was only a piece of it; otherwise unset. */
    private var size = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        asked = dataSpec
        at = dataSpec.position
        size = C.LENGTH_UNSET.toLong()
        val length = upstream.open(dataSpec)
        if (dataSpec.length != C.LENGTH_UNSET.toLong()) return length
        val whole = upstream.responseHeaders.entries.firstOrNull { it.key.equals("Content-Range", true) }
            ?.value?.firstOrNull()?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: return length
        if (length == C.LENGTH_UNSET.toLong() || at + length >= whole) return length
        size = whole
        return whole - at
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        var n = upstream.read(buffer, offset, length)
        if (n == C.RESULT_END_OF_INPUT && at < size) {
            upstream.close()
            upstream.open(asked!!.buildUpon().setPosition(at).build())
            n = upstream.read(buffer, offset, length)
        }
        if (n > 0) at += n
        return n
    }
}
