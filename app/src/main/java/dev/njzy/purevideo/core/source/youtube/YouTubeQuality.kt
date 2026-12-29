package dev.njzy.purevideo.core.source.youtube

import androidx.media3.exoplayer.source.MediaSource
import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.model.PlaybackTarget
import dev.njzy.purevideo.core.model.SourceInstance
import dev.njzy.purevideo.core.source.Failure

internal fun youtubeVideoHeights(heights: List<Int>) =
    heights.filter { it in 1..2160 }.distinct().sortedDescending()

internal fun youtubeTarget(
    source: SourceInstance,
    entry: Entry,
    queue: List<Entry>,
    heights: List<Int>,
    preferredHeight: Int,
    factory: (Int) -> MediaSource,
): PlaybackTarget {
    val height = heights.firstOrNull { it <= preferredHeight } ?: heights.lastOrNull()
        ?: throw Failure("当前视频没有可用的 AV1 格式")
    return PlaybackTarget(
        source, entry, "youtube://${entry.id}",
        episodeQueue = queue,
        selectedVideoQn = height,
        videoHeights = heights,
        mediaSourceFactory = factory,
    )
}

internal fun PlaybackTarget.withYouTubeHeight(height: Int): PlaybackTarget {
    if (height == selectedVideoQn || height !in videoHeights) return this
    return youtubeTarget(source, item, episodeQueue, videoHeights, height, mediaSourceFactory ?: return this)
}
