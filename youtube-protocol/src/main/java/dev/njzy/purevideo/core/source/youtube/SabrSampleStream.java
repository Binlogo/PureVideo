package dev.njzy.purevideo.core.source.youtube;

import androidx.media3.common.C;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.exoplayer.FormatHolder;
import androidx.media3.exoplayer.source.SampleStream;
import java.io.IOException;

// Legacy reads consume samples. Media3 may peek repeatedly before consuming or skipping one.
final class SabrSampleStream implements SampleStream {
    final com.google.android.exoplayer2.source.SampleStream input;
    private final com.google.android.exoplayer2.FormatHolder holder = new com.google.android.exoplayer2.FormatHolder();
    private final com.google.android.exoplayer2.decoder.DecoderInputBuffer sample =
            new com.google.android.exoplayer2.decoder.DecoderInputBuffer(
                    com.google.android.exoplayer2.decoder.DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL);
    private boolean pending;

    SabrSampleStream(com.google.android.exoplayer2.source.SampleStream input) {
        this.input = input;
    }

    void onSeek() {
        pending = false;
    }

    @Override public boolean isReady() {
        return pending || input.isReady();
    }

    @Override public void maybeThrowError() throws IOException {
        input.maybeThrowError();
    }

    @Override public int skipData(long positionUs) {
        if (pending && (sample.isEndOfStream() || sample.timeUs >= positionUs)) return 0;
        int consumed = pending ? 1 : 0;
        pending = false;
        return consumed + input.skipData(positionUs);
    }

    @Override public int readData(FormatHolder format, DecoderInputBuffer output, int flags) {
        boolean requireFormat = (flags & FLAG_REQUIRE_FORMAT) != 0;
        if (!pending) {
            sample.clear();
            int result = input.readData(holder, sample, requireFormat);
            if (result == C.RESULT_FORMAT_READ) format.format = YouTubeMediaSource.convert(holder.format);
            if (result != C.RESULT_BUFFER_READ) return result;
            if (sample.isEncrypted()) throw new IllegalStateException("Encrypted SABR sample");
            sample.flip();
            pending = true;
        } else if (requireFormat && holder.format != null) {
            format.format = YouTubeMediaSource.convert(holder.format);
            return C.RESULT_FORMAT_READ;
        }

        output.timeUs = sample.timeUs;
        if (sample.isEndOfStream()) {
            output.addFlag(C.BUFFER_FLAG_END_OF_STREAM);
        } else {
            if (sample.isKeyFrame()) output.addFlag(C.BUFFER_FLAG_KEY_FRAME);
            if ((flags & FLAG_OMIT_SAMPLE_DATA) == 0 && sample.data != null) {
                output.ensureSpaceForWrite(sample.data.remaining());
                output.data.put(sample.data.duplicate());
            }
        }
        pending = (flags & FLAG_PEEK) != 0;
        return C.RESULT_BUFFER_READ;
    }
}
