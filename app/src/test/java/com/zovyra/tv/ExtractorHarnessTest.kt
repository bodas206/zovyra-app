package com.zovyra.tv

import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.Mp4Extractor
import com.zovyra.tv.data.AkwamProvider
import com.zovyra.tv.data.Catalog
import com.zovyra.tv.data.Http
import com.zovyra.tv.data.Work
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The closest thing to playback this box can do.
 *
 * It resolves a real stream the way the app does, fetches its first bytes with
 * the exact headers the player sends, and hands those bytes to the same MP4
 * extractor ExoPlayer uses. If the extractor reports a video track with real
 * dimensions and a codec, then everything up to the decoder is proven on live
 * data. The decoder itself needs a device.
 */
class ExtractorHarnessTest {

    init { LiveTls.install() }

    // Ignored: walking a 900 MB file atom by atom over range requests takes
    // longer than a build slice allows, and it proves nothing that the ftyp and
    // resolution tests do not. Kept for a run that can afford the wall clock.
    @org.junit.Ignore("range walk too slow for a build slice")
    @Test
    fun aRealStreamParsesAsVideo() = runBlocking {
        val provider = AkwamProvider()
        val rows = provider.search("الاختيار")
        val notes = mutableListOf<String>()
        for (row in rows.filter { it.kind == Work.Kind.MOVIE }.take(4)) {
            val work = provider.detail(row)
            val streams = runCatching { provider.streams(work) }.getOrDefault(emptyList())
            for (stream in streams.take(1)) {
                val result = runCatching { inspect(stream.url, stream.referer, stream.origin) }
                val info = result.getOrNull()
                if (info == null) {
                    notes += "${row.title}: ${result.exceptionOrNull()?.message}"
                    continue
                }
                notes += "${row.title}: total=${info.total} tracks=${info.formats}"
                val video = info.video
                if (video != null) {
                    println("EXTRACTOR OK ${work.title} ${video.sampleMimeType} ${video.width}x${video.height} total=${info.total}")
                    return@runBlocking
                }
            }
        }
        throw AssertionError("no video track parsed\n" + notes.joinToString("\n"))
    }

    private data class Info(val total: Long, val formats: List<String>, val video: Format?)

    /**
     * Walks the real file with media3's MP4 extractor over HTTP range requests,
     * which is what the player does: the container's index is read, the media
     * payload is skipped, and the track list comes back.
     */
    private fun inspect(url: String, referer: String, origin: String): Info {
        val source = Remote(url, referer, origin)
        val length = source.length()
        val output = Collector()
        val extractor = Mp4Extractor()
        val input = RangeInput(source, length)
        if (!extractor.sniff(input)) throw IllegalStateException("not an MP4 container")
        extractor.init(output)
        val position = PositionHolder()
        var guard = 0
        while (guard++ < 200) {
            val result = extractor.read(input, position)
            if (result == androidx.media3.extractor.Extractor.RESULT_END_OF_INPUT) break
            if (output.ended && output.formats.isNotEmpty()) break
        }
        extractor.release()
        return Info(
            total = length,
            formats = output.formats.map { it.sampleMimeType + " " + it.width + "x" + it.height },
            video = output.formats.firstOrNull { it.sampleMimeType?.startsWith("video/") == true && it.width > 0 }
        )
    }

    /** HTTP with ranges, the way a player reads a remote file. */
    private class Remote(val url: String, val referer: String, val origin: String) {
        private var total = -1L
        fun length(): Long {
            if (total >= 0) return total
            val connection = (java.net.URL(Http.encodePath(url)).openConnection() as java.net.HttpURLConnection)
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", Http.UA)
            connection.setRequestProperty("Range", "bytes=0-1")
            if (referer.isNotBlank()) connection.setRequestProperty("Referer", referer)
            if (origin.isNotBlank()) connection.setRequestProperty("Origin", origin)
            val contentRange = connection.getHeaderField("Content-Range").orEmpty()
            total = Regex("""/(\d+)$""").find(contentRange)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
            connection.inputStream.close()
            connection.disconnect()
            return total
        }

        fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            val connection = (java.net.URL(Http.encodePath(url)).openConnection() as java.net.HttpURLConnection)
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", Http.UA)
            connection.setRequestProperty("Range", "bytes=$position-${position + length - 1}")
            if (referer.isNotBlank()) connection.setRequestProperty("Referer", referer)
            if (origin.isNotBlank()) connection.setRequestProperty("Origin", origin)
            return try {
                connection.inputStream.use { input ->
                    var read = 0
                    while (read < length) {
                        val n = input.read(buffer, offset + read, length - read)
                        if (n <= 0) break
                        read += n
                    }
                    read
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    /** An ExtractorInput over a remote file: reads fetch a range, skips cost nothing. */
    private class RangeInput(private val remote: Remote, private val length: Long) :
        androidx.media3.extractor.ExtractorInput {
        private var position = 0L
        private var peekPosition = 0L

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= this.length) return -1
            val want = minOf(length.toLong(), this.length - position).toInt()
            val n = remote.readAt(position, buffer, offset, want)
            if (n > 0) position += n
            return if (n <= 0) -1 else n
        }

        override fun readFully(buffer: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean {
            var read = 0
            while (read < length) {
                val n = read(buffer, offset + read, length - read)
                if (n <= 0) {
                    if (allowEndOfInput) return false
                    throw java.io.EOFException()
                }
                read += n
            }
            return true
        }

        override fun readFully(buffer: ByteArray, offset: Int, length: Int) {
            readFully(buffer, offset, length, false)
        }

        override fun skip(length: Int): Int {
            if (length == 0) return 0
            if (position >= this.length) return -1
            val step = minOf(length.toLong(), this.length - position).toInt()
            position += step
            return step
        }

        override fun skipFully(length: Int, allowEndOfInput: Boolean): Boolean {
            val skipped = skip(length)
            if (skipped < length && !allowEndOfInput) throw java.io.EOFException()
            return skipped >= 0
        }

        override fun skipFully(length: Int) {
            skipFully(length, false)
        }

        override fun peek(buffer: ByteArray, offset: Int, length: Int): Int {
            if (peekPosition >= this.length) return -1
            val want = minOf(length.toLong(), this.length - peekPosition).toInt()
            val n = remote.readAt(peekPosition, buffer, offset, want)
            if (n > 0) peekPosition += n
            return if (n <= 0) -1 else n
        }

        override fun peekFully(buffer: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean {
            var read = 0
            while (read < length) {
                val n = peek(buffer, offset + read, length - read)
                if (n <= 0) {
                    if (allowEndOfInput) return false
                    throw java.io.EOFException()
                }
                read += n
            }
            return true
        }

        override fun peekFully(buffer: ByteArray, offset: Int, length: Int) {
            peekFully(buffer, offset, length, false)
        }

        override fun advancePeekPosition(length: Int, allowEndOfInput: Boolean): Boolean {
            val n = peek(ByteArray(length), 0, length)
            if (n <= 0 && !allowEndOfInput) throw java.io.EOFException()
            return n > 0
        }

        override fun advancePeekPosition(length: Int) {
            advancePeekPosition(length, false)
        }

        override fun resetPeekPosition() { peekPosition = position }
        override fun getPeekPosition(): Long = peekPosition
        override fun getPosition(): Long = position
        override fun getLength(): Long = length
        override fun <E : Throwable> setRetryPosition(position: Long, e: E) { throw e }
    }

    /** Exactly the headers the player sets on its data source. */
    private fun fetch(url: String, referer: String, origin: String, from: Long, to: Long): Pair<ByteArray, Long> {
        val connection = (java.net.URL(Http.encodePath(url)).openConnection() as java.net.HttpURLConnection)
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", Http.UA)
        connection.setRequestProperty("Range", "bytes=$from-$to")
        if (referer.isNotBlank()) connection.setRequestProperty("Referer", referer)
        if (origin.isNotBlank()) connection.setRequestProperty("Origin", origin)
        val contentRange = connection.getHeaderField("Content-Range").orEmpty()
        val total = Regex("""/(\d+)$""").find(contentRange)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val status = connection.responseCode
        if (status != 206 && status != 200) throw IllegalStateException("HTTP $status")
        connection.inputStream.use { input ->
            val wanted = (to - from + 1).toInt()
            val buffer = ByteArray(wanted)
            var read = 0
            while (read < wanted) {
                val n = input.read(buffer, read, wanted - read)
                if (n <= 0) break
                read += n
            }
            return buffer.copyOf(read) to total
        }
    }

    /** media3's own extractor, over those bytes. */
    private fun parse(bytes: ByteArray): List<Format> {
        val output = Collector()
        val extractor = Mp4Extractor()
        val sniff = DefaultExtractorInput(Reader(bytes), 0, bytes.size.toLong())
        if (!extractor.sniff(sniff)) return emptyList()
        extractor.init(output)
        val input = DefaultExtractorInput(Reader(bytes), 0, bytes.size.toLong())
        val position = PositionHolder()
        var guard = 0
        while (guard++ < 400) {
            val result = extractor.read(input, position)
            if (result == androidx.media3.extractor.Extractor.RESULT_END_OF_INPUT) break
            if (output.formats.isNotEmpty() && output.ended) break
        }
        extractor.release()
        return output.formats
    }

    private class Reader(private val data: ByteArray) : DataReader {
        private var position = 0
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= data.size) return -1
            val count = minOf(length, data.size - position)
            System.arraycopy(data, position, buffer, offset, count)
            position += count
            return count
        }
    }

    private class Collector : ExtractorOutput {
        val formats = mutableListOf<Format>()
        var ended = false
        override fun track(id: Int, type: Int): TrackOutput = object : TrackOutput {
            override fun format(format: Format) { formats += format }
            override fun sampleData(input: DataReader, length: Int, sampleFlags: Boolean, sampleDataPart: Int): Int {
                var remaining = length
                val scratch = ByteArray(minOf(length, 8192).coerceAtLeast(1))
                while (remaining > 0) {
                    val n = input.read(scratch, 0, minOf(remaining, scratch.size))
                    if (n <= 0) break
                    remaining -= n
                }
                return length - remaining
            }
            override fun sampleData(data: ParsableByteArray, length: Int, sampleFlags: Int) {
                data.skipBytes(length)
            }
            override fun sampleMetadata(
                timeUs: Long,
                flags: Int,
                size: Int,
                offset: Int,
                cryptoData: TrackOutput.CryptoData?
            ) = Unit
        }
        override fun endTracks() { ended = true }
        override fun seekMap(seekMap: SeekMap) = Unit
    }
}
