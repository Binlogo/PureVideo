package dev.njzy.purevideo.core.source.extension

import android.content.ContentProviderClient
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.*
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InterruptedIOException

internal fun extensionMedia(client: ExtensionClient, videoId: String, scope: String, height: Int): MediaSource {
    val uri = Uri.Builder().scheme("content").authority(client.authority)
        .appendPath("v1").appendPath(videoId).appendQueryParameter("height", height.toString()).build()
    return ProgressiveMediaSource.Factory(
        DataSource.Factory { ExtensionPipe(client, scope) },
        ExtractorsFactory { arrayOf(ExtensionPackets()) },
    ).setLoadErrorHandlingPolicy(object : DefaultLoadErrorHandlingPolicy() {
        // Only SeekMap offsets are timestamps. Let Cinema reconnect at the playhead on errors:
        // Media3's incremental retries would reopen at a byte count inside a compressed sample.
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET
    }).createMediaSource(MediaItem.fromUri(uri))
}

private class ExtensionPipe(private val client: ExtensionClient, private val scope: String) : BaseDataSource(false) {
    // Keep the producer process associated with playback until the pipe closes.
    private var provider: ContentProviderClient? = null
    private var stream: BufferedInputStream? = null
    private var uri: Uri? = null
    override fun getUri() = uri

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val request = dataSpec.uri.buildUpon()
            .appendQueryParameter("startUs", dataSpec.position.toString())
            .appendQueryParameter("scope", scope).build()
        try {
            val connection = client.connect()
            provider = connection
            val fd = connection.openFile(request, "r") ?: throw IOException()
            stream = BufferedInputStream(CancellablePipe(fd), 65536)
        } catch (_: Exception) {
            provider?.close()
            provider = null
            throw IOException("扩展连接失败")
        }
        uri = dataSpec.uri
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val count = checkNotNull(stream).read(buffer, offset, length)
        if (count > 0) bytesTransferred(count)
        return count
    }

    override fun close() {
        val input = stream ?: return
        stream = null
        uri = null
        try {
            input.close()
        } finally {
            provider?.close()
            provider = null
            transferEnded()
        }
    }
}

// FileInputStream.read can block past a cancelled seek while the other process waits for the CDN.
private class CancellablePipe(descriptor: ParcelFileDescriptor) : ParcelFileDescriptor.AutoCloseInputStream(descriptor) {
    private val descriptors = arrayOf(StructPollfd().apply {
        fd = descriptor.fileDescriptor
        events = OsConstants.POLLIN.toShort()
    })

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val deadline = SystemClock.elapsedRealtime() + 35_000
        try {
            while (Os.poll(descriptors, 250) == 0) {
                if (Thread.interrupted()) throw InterruptedIOException()
                if (SystemClock.elapsedRealtime() >= deadline) throw IOException("扩展响应超时")
            }
        } catch (e: ErrnoException) {
            throw IOException(e)
        }
        return super.read(buffer, offset, length)
    }
}

internal class ExtensionPackets : Extractor {
    private lateinit var output: ExtractorOutput
    private lateinit var tracks: Array<TrackOutput>
    private var formats = 0
    private var newStream = true
    private val header = ParsableByteArray(36)

    override fun sniff(input: ExtractorInput) = true
    override fun release() {}
    override fun seek(position: Long, timeUs: Long) {
        formats = 0
        newStream = true
    }

    override fun init(out: ExtractorOutput) {
        output = out
        tracks = arrayOf(out.track(0, C.TRACK_TYPE_VIDEO), out.track(1, C.TRACK_TYPE_AUDIO))
    }

    private fun take(input: ExtractorInput, n: Int): ParsableByteArray {
        header.setPosition(0)
        input.readFully(header.data, 0, n)
        return header
    }

    private fun size(value: Int, max: Int): Int {
        if (value !in 0..max) throw IOException("Invalid packet size")
        return value
    }

    private fun bytes(input: ExtractorInput, max: Int): ByteArray {
        val n = size(take(input, 4).readInt(), max)
        return ByteArray(n).also { input.readFully(it, 0, n) }
    }

    private fun format(input: ExtractorInput, index: Int) {
        val mime = bytes(input, 96).decodeToString()
        if (if (index == 0) !MimeTypes.isVideo(mime) else !MimeTypes.isAudio(mime)) {
            throw IOException("Unexpected track MIME type")
        }
        val data = take(input, 36)
        val duration = data.readLong()
        val builder = Format.Builder().setSampleMimeType(mime)
            .setWidth(data.readInt()).setHeight(data.readInt()).setFrameRate(data.readFloat())
            .setSampleRate(data.readInt()).setChannelCount(data.readInt()).setAverageBitrate(data.readInt())
            .setMaxInputSize(data.readInt().coerceIn(Format.NO_VALUE, MAX_SAMPLE_BYTES))
        builder.setCodecs(bytes(input, 256).decodeToString().ifEmpty { null })
        if (take(input, 1).readUnsignedByte() == 1) {
            val color = take(input, 20)
            builder.setColorInfo(ColorInfo.Builder().setColorSpace(color.readInt()).setColorRange(color.readInt())
                .setColorTransfer(color.readInt()).setLumaBitdepth(color.readInt()).setChromaBitdepth(color.readInt())
                .setHdrStaticInfo(bytes(input, 4096).takeIf { it.isNotEmpty() }).build())
        }
        val init = List(size(take(input, 4).readInt(), 8)) { bytes(input, 65536) }
        tracks[index].format(builder.setInitializationData(init).build())
        val previous = formats
        formats = formats or (1 shl index)
        if (previous != 3 && formats == 3) {
            output.endTracks()
            output.seekMap(object : SeekMap {
                override fun isSeekable() = duration > 0
                override fun getDurationUs() = duration
                override fun getSeekPoints(timeUs: Long) = SeekMap.SeekPoints(SeekPoint(timeUs, timeUs))
            })
        }
    }

    override fun read(input: ExtractorInput, seek: PositionHolder): Int {
        if (newStream) {
            if (take(input, 4).readInt() != 0x50565332) throw IOException("Unknown stream version")
            newStream = false
        }
        val tag = take(input, 1).readUnsignedByte()
        if (tag == 0 && formats == 3) return Extractor.RESULT_END_OF_INPUT
        if (tag !in 1..4) throw IOException("Invalid packet type")
        val i = (tag - 1) % 2
        if (tag <= 2) {
            format(input, i)
        } else {
            if (formats and (1 shl i) == 0) throw IOException("Missing track format")
            val data = take(input, 13)
            val time = data.readLong()
            val flag = if (data.readUnsignedByte() == 1) C.BUFFER_FLAG_KEY_FRAME else 0
            val n = size(data.readInt(), MAX_SAMPLE_BYTES)
            var remaining = n
            while (remaining > 0) remaining -= tracks[i].sampleData(input, remaining, false)
            tracks[i].sampleMetadata(time, flag, n, 0, null)
        }
        return Extractor.RESULT_CONTINUE
    }

    private companion object {
        const val MAX_SAMPLE_BYTES = 16 * 1024 * 1024
    }
}
