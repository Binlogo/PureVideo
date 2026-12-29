package dev.njzy.purevideo.core.source.youtube

import androidx.media3.common.C
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.source.SampleStream
import com.google.android.exoplayer2.FormatHolder as LegacyHolder
import com.google.android.exoplayer2.decoder.DecoderInputBuffer as LegacyBuffer
import com.google.android.exoplayer2.source.SampleStream as LegacyStream
import org.junit.Assert.*
import org.junit.Test

class SabrSampleStreamTest {
    private var reads = 0
    private val stream = SabrSampleStream(object : LegacyStream {
        override fun isReady() = true
        override fun maybeThrowError() = Unit
        override fun skipData(positionUs: Long) = 0
        override fun readData(holder: LegacyHolder, buffer: LegacyBuffer, required: Boolean): Int {
            buffer.timeUs = ++reads * 1000L
            buffer.addFlag(C.BUFFER_FLAG_KEY_FRAME)
            buffer.ensureSpaceForWrite(1)
            buffer.data!!.put(reads.toByte())
            return C.RESULT_BUFFER_READ
        }
    })

    private fun read(flags: Int = 0): DecoderInputBuffer {
        val buffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
        assertEquals(C.RESULT_BUFFER_READ, stream.readData(FormatHolder(), buffer, flags))
        return buffer
    }

    @Test fun peekingWithoutDataStillPreservesPayloadForConsumer() {
        assertNull(read(SampleStream.FLAG_PEEK or SampleStream.FLAG_OMIT_SAMPLE_DATA).data)
        assertEquals(1000L, read(SampleStream.FLAG_PEEK).timeUs)
        val first = read()
        assertTrue(first.isKeyFrame)
        assertEquals(1, first.data!!.get(0).toInt())
        assertEquals(2000L, read().timeUs)
    }

    @Test fun skipAndSeekDiscardOnlyStalePeekedSamples() {
        read(SampleStream.FLAG_PEEK)
        assertEquals(0, stream.skipData(1000))
        assertEquals(1, stream.skipData(1001))
        assertEquals(2000L, read(SampleStream.FLAG_PEEK).timeUs)
        stream.onSeek()
        assertEquals(3000L, read().timeUs)
    }
}
