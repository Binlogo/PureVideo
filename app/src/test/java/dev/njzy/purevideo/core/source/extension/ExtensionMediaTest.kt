package dev.njzy.purevideo.core.source.extension

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.extractor.*
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class ExtensionMediaTest {
    private fun input(write: DataOutputStream.() -> Unit): ExtractorInput {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use(write)
        val stream = bytes.toByteArray().inputStream()
        return DefaultExtractorInput({ b, offset, n -> stream.read(b, offset, n) }, 0, bytes.size().toLong())
    }

    private val reader = ExtensionPackets()
    private val seek = PositionHolder()

    @Test fun invalidPacketsNeverReachTheDecoder() {
        for (tag in listOf(0, 3, 4, 5)) {
            reader.seek(0, 0)
            assertThrows(IOException::class.java) {
                reader.read(input { writeInt(0x50565332); writeByte(tag) }, seek)
            }
        }
        reader.seek(0, 0)
        assertThrows(IOException::class.java) { reader.read(input { writeInt(0) }, seek) }
    }

    @Test fun hdrMetadataAndTimestampSeekSurviveReopen() {
        var video: Format? = null
        var map: SeekMap? = null
        reader.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int) = object : TrackOutput by DiscardingTrackOutput() {
                override fun format(format: Format) { if (id == 0) video = format }
            }
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) { map = seekMap }
        })
        val stream = input {
            writeInt(0x50565332)
            for (tag in 1..2) {
                writeByte(tag)
                val mime = if (tag == 1) "video/av01" else "audio/mp4a-latm"
                writeInt(mime.length)
                writeBytes(mime)
                writeLong(180_000_000)
                writeInt(3840)
                writeInt(2160)
                writeFloat(60f)
                writeInt(48000)
                writeInt(2)
                writeInt(1000000)
                writeInt(-1)
                writeInt(0)
                writeBoolean(tag == 1)
                if (tag == 1) {
                    writeInt(C.COLOR_SPACE_BT2020)
                    writeInt(C.COLOR_RANGE_LIMITED)
                    writeInt(C.COLOR_TRANSFER_ST2084)
                    writeInt(10)
                    writeInt(10)
                    writeInt(2)
                    write(byteArrayOf(4, 5))
                }
                writeInt(0)
            }
            writeByte(3)
            writeLong(0)
            writeBoolean(true)
            writeInt(Int.MAX_VALUE)
        }
        repeat(2) { assertEquals(Extractor.RESULT_CONTINUE, reader.read(stream, seek)) }
        val color = checkNotNull(video?.colorInfo)
        assertEquals(C.COLOR_TRANSFER_ST2084, color.colorTransfer)
        assertEquals(C.COLOR_SPACE_BT2020, color.colorSpace)
        assertArrayEquals(byteArrayOf(4, 5), color.hdrStaticInfo)
        val point = checkNotNull(map).getSeekPoints(120_000_000).first
        assertEquals(120_000_000L, point.position)
        assertThrows(IOException::class.java) { reader.read(stream, seek) }
        reader.seek(point.position, point.timeUs)
        assertThrows(IOException::class.java) {
            reader.read(input { writeInt(0x50565332); writeByte(3) }, seek)
        }
    }
}
