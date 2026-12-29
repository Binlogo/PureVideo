package dev.njzy.purevideo.core.source.youtube;

import androidx.media3.common.*;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.LoadingInfo;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.source.*;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.upstream.Allocator;
import com.google.android.exoplayer2.source.sabr.DefaultSabrChunkSource;
import com.google.android.exoplayer2.source.sabr.SabrMediaSource;
import com.google.android.exoplayer2.source.sabr.manifest.SabrManifest;
import com.google.android.exoplayer2.source.sabr.manifest.SabrManifestParser;
import com.google.android.exoplayer2.trackselection.FixedTrackSelection;
import com.google.android.exoplayer2.upstream.DefaultAllocator;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSourceFactory;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import java.io.IOException;

// shortcut: one clear VOD period, fixed AV1 + AAC, revisit before adaptive playback.
final class YouTubeMediaSource extends BaseMediaSource {
    private final SabrMediaSource source;
    private final int height;
    private Object uid;
    private final com.google.android.exoplayer2.source.MediaSource.SourceInfoRefreshListener listener =
            (s, timeline, manifest) -> {
                uid = timeline.getUidOfPeriod(0);
                refreshSourceInfo(new SinglePeriodTimeline(
                        timeline.getPeriod(0, new com.google.android.exoplayer2.Timeline.Period()).durationUs,
                        true, false, false, null, getMediaItem()));
            };

    YouTubeMediaSource(MediaItemFormatInfo info, int height) throws IOException {
        com.google.android.exoplayer2.util.Log.setLogLevel(com.google.android.exoplayer2.util.Log.LOG_LEVEL_OFF);
        SabrManifest manifest = new SabrManifestParser().parse(info);
        if (manifest == null || manifest.dynamic || manifest.getPeriodCount() != 1) throw new IOException("Expected a single SABR VOD period");
        this.height = height;
        DefaultHttpDataSourceFactory http = new DefaultHttpDataSourceFactory("PureVideo", 15000, 30000, false);
        source = new SabrMediaSource.Factory(new DefaultSabrChunkSource.Factory(http), null)
                .createMediaSource(manifest);
    }

    @Override public MediaItem getMediaItem() { return MediaItem.EMPTY; }
    @Override protected void prepareSourceInternal(TransferListener t) { source.prepareSource(listener, null); }
    @Override protected void releaseSourceInternal() { source.releaseSource(listener); }
    @Override public void maybeThrowSourceInfoRefreshError() throws IOException { source.maybeThrowSourceInfoRefreshError(); }
    @Override public MediaPeriod createPeriod(MediaPeriodId id, Allocator a, long start) {
        return new Period(source.createPeriod(new com.google.android.exoplayer2.source.MediaSource.MediaPeriodId(
                uid, id.windowSequenceNumber), new DefaultAllocator(true, 65536), start), height);
    }
    @Override public void releasePeriod(MediaPeriod p) { source.releasePeriod(((Period)p).input); }

    static Format convert(com.google.android.exoplayer2.Format f) {
        Format.Builder b = new Format.Builder().setId(f.id).setSampleMimeType(f.sampleMimeType)
                .setContainerMimeType(f.containerMimeType).setCodecs(f.codecs).setAverageBitrate(f.bitrate)
                .setWidth(f.width).setHeight(f.height).setFrameRate(f.frameRate)
                .setChannelCount(f.channelCount).setSampleRate(f.sampleRate)
                .setInitializationData(f.initializationData).setMaxInputSize(f.maxInputSize);
        if (f.colorInfo != null) b.setColorInfo(new ColorInfo.Builder().setColorSpace(f.colorInfo.colorSpace)
                .setColorRange(f.colorInfo.colorRange).setColorTransfer(f.colorInfo.colorTransfer)
                .setHdrStaticInfo(f.colorInfo.hdrStaticInfo).build());
        return b.build();
    }

    private static final class Period implements MediaPeriod, com.google.android.exoplayer2.source.MediaPeriod.Callback {
        final com.google.android.exoplayer2.source.MediaPeriod input;
        final int height;
        final FixedTrackSelection[] picks = new FixedTrackSelection[2];
        TrackGroupArray groups = TrackGroupArray.EMPTY;
        Callback callback;
        IOException failure;
        SabrSampleStream[] streams = new SabrSampleStream[0];

        Period(com.google.android.exoplayer2.source.MediaPeriod input, int height) {
            this.input = input;
            this.height = height;
        }
        @Override public void prepare(Callback cb, long position) {
            callback = cb;
            input.prepare(this, position);
        }
        @Override public void onPrepared(com.google.android.exoplayer2.source.MediaPeriod p) {
            com.google.android.exoplayer2.source.TrackGroupArray all = p.getTrackGroups();
            for (int i = 0; i < all.length; i++) {
                com.google.android.exoplayer2.source.TrackGroup g = all.get(i);
                for (int j = 0; j < g.length; j++) {
                    com.google.android.exoplayer2.Format f = g.getFormat(j);
                    if (f.drmInitData != null) continue;
                    if (f.height == height && MimeTypes.VIDEO_AV1.equals(f.sampleMimeType) && picks[0] == null)
                        picks[0] = new FixedTrackSelection(g, j);
                    if (MimeTypes.AUDIO_AAC.equals(f.sampleMimeType) && picks[1] == null)
                        picks[1] = new FixedTrackSelection(g, j);
                }
            }
            if (picks[0] == null || picks[1] == null) {
                failure = new IOException("Missing SABR tracks");
                return;
            }
            groups = new TrackGroupArray(new TrackGroup("v", convert(picks[0].getSelectedFormat())),
                    new TrackGroup("a", convert(picks[1].getSelectedFormat())));
            callback.onPrepared(this);
        }
        @Override public void onContinueLoadingRequested(com.google.android.exoplayer2.source.MediaPeriod p) {
            loading = false;
            callback.onContinueLoadingRequested(this);
        }
        @Override public void maybeThrowPrepareError() throws IOException {
            if (failure != null) throw failure;
            input.maybeThrowPrepareError();
        }
        @Override public TrackGroupArray getTrackGroups() { return groups; }
        @Override public long selectTracks(ExoTrackSelection[] selections, boolean[] retain, SampleStream[] out,
                                           boolean[] reset, long position) {
            FixedTrackSelection[] selected = new FixedTrackSelection[out.length];
            com.google.android.exoplayer2.source.SampleStream[] old = new com.google.android.exoplayer2.source.SampleStream[out.length];
            for (int i = 0; i < out.length; i++) {
                if (out[i] != null) old[i] = ((SabrSampleStream) out[i]).input;
                if (selections[i] != null) selected[i] = picks[groups.indexOf(selections[i].getTrackGroup())];
            }
            long result = input.selectTracks(selected, retain, old, reset, position);
            streams = new SabrSampleStream[out.length];
            for (int i = 0; i < out.length; i++) {
                SabrSampleStream previous = (SabrSampleStream) out[i];
                if (old[i] != null) {
                    boolean retained = previous != null && previous.input == old[i] && !reset[i];
                    streams[i] = retained ? previous : new SabrSampleStream(old[i]);
                }
                out[i] = streams[i];
            }
            return result;
        }
        @Override public void discardBuffer(long t, boolean key) { input.discardBuffer(t, key); }
        @Override public long readDiscontinuity() { return input.readDiscontinuity(); }
        @Override public long seekToUs(long t) {
            for (SabrSampleStream stream : streams) if (stream != null) stream.onSeek();
            return input.seekToUs(t);
        }
        @Override public long getAdjustedSeekPositionUs(long t, SeekParameters p) {
            return input.getAdjustedSeekPositionUs(t, new com.google.android.exoplayer2.SeekParameters(
                    p.toleranceBeforeUs, p.toleranceAfterUs));
        }
        @Override public long getBufferedPositionUs() { return input.getBufferedPositionUs(); }
        @Override public long getNextLoadPositionUs() { return input.getNextLoadPositionUs(); }
        boolean loading;
        @Override public boolean continueLoading(LoadingInfo i) {
            boolean started = input.continueLoading(i.playbackPositionUs);
            loading |= started;
            return started;
        }
        @Override public boolean isLoading() { return loading; }
        @Override public void reevaluateBuffer(long t) { input.reevaluateBuffer(t); }
    }
}
