package dev.njzy.purevideo.core.source.youtube

import dev.njzy.purevideo.core.model.Kind
import dev.njzy.purevideo.core.model.PlaybackTarget
import dev.njzy.purevideo.core.storage.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** One cinema session. Use the monotonic playback clock, independent of surface changes. */
internal class YouTubeHistory(
    private val send: (Long) -> Unit,
) {
    companion object {
        fun forPlayback(target: PlaybackTarget, vault: Vault, reports: CoroutineScope): YouTubeHistory? {
            val source = target.source
            val videoId = target.item.id
            if (source.kind != Kind.YOUTUBE || target.isLive || target.isPreview ||
                !YouTube.isConnected(source) || !youtubeVideoId.matches(videoId)
            ) return null

            return YouTubeHistory { position ->
                reports.launch {
                    if (!vault.hasSource(source.id)) return@launch
                    runCatching { SmartTubeAdapter.reportPosition(source, videoId, position) }
                }
            }
        }
    }

    private var lastPosition: Long? = null
    private var nextReport = 0L
    private var pauseDeadline: Long? = null
    private var seeking = false

    fun onSeek() {
        seeking = true
    }

    fun tick(now: Long, position: Long, playing: Boolean, ready: Boolean) {
        if (playing) pauseDeadline = null
        else if (pauseDeadline == null) pauseDeadline = now + 10_000L
        if (!ready || (!seeking && now < (pauseDeadline ?: nextReport))) return
        seeking = false
        if (!playing) pauseDeadline = Long.MAX_VALUE
        nextReport = now + 240_000L
        report(position)
    }

    fun report(position: Long) {
        val ms = position.coerceAtLeast(3_000L)
        if (lastPosition == ms) return
        lastPosition = ms
        send(ms)
    }
}
