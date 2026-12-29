package dev.njzy.purevideo

import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.model.Kind
import dev.njzy.purevideo.core.model.SourceInstance
import dev.njzy.purevideo.core.source.Failure
import dev.njzy.purevideo.core.source.youtube.YouTube
import dev.njzy.purevideo.core.source.youtube.youtubeVideoHeights
import dev.njzy.purevideo.core.source.youtube.youtubeTarget
import dev.njzy.purevideo.core.source.youtube.withYouTubeHeight
import dev.njzy.purevideo.core.source.youtube.youtubeFeedPage
import dev.njzy.purevideo.core.source.youtube.youtubeDetailCover
import dev.njzy.purevideo.core.source.youtube.youtubeProgress
import dev.njzy.purevideo.ui.buildAllBrowseNavTabs
import org.junit.Assert.*
import org.junit.Test

class YouTubeTest {
    private val signed = SourceInstance(Kind.YOUTUBE, "YouTube", secret = "msc:fixture", accountScope = "channel")

    @Test fun detailUsesHighResolutionArtworkOnlyForVideoIds() {
        assertEquals("https://i.ytimg.com/vi/aqz-KE-bpKQ/maxresdefault.jpg", youtubeDetailCover("aqz-KE-bpKQ"))
        assertEquals("", youtubeDetailCover("channel:abc"))
        assertEquals("", youtubeDetailCover("../video?id"))
    }

    @Test fun youtubeRequiresAProtocolAccount() {
        for (secret in listOf("", "msc:", "msc: ", "fixture")) {
            val invalid = SourceInstance(Kind.YOUTUBE, "YouTube", secret = secret, accountScope = "channel")
            assertThrows(Failure::class.java) { YouTube(invalid) }
        }
        assertFalse(YouTube.isConnected(SourceInstance(Kind.YOUTUBE, "YouTube", secret = "msc:fixture")))
        assertFalse(YouTube.isConnected(SourceInstance(Kind.BILI, "B", secret = "msc:fixture", accountScope = "channel")))
        assertTrue(YouTube.isConnected(signed))
    }

    @Test fun signedAccountShowsHomeAndPersonalCenter() {
        assertTrue(signed.caps.search)
        assertFalse(signed.caps.serverProgress || signed.caps.files || signed.caps.comments)
        val tabs = buildAllBrowseNavTabs(signed, emptyList())
        assertEquals(listOf("home", "me"), tabs.map { it.id })
        assertEquals(listOf("推荐", "我的"), tabs.map { it.name })
    }

    @Test fun resumeUsesSecondsBeforePercentageAndRestartsCompletedVideos() {
        assertEquals(32000L, youtubeProgress(120000L, 32, 10))
        assertEquals(30000L, youtubeProgress(120000L, -1, 25))
        assertEquals(0L, youtubeProgress(120000L, 120, 50))
        assertEquals(0L, youtubeProgress(120000L, 119, 100))
        assertEquals(0L, youtubeProgress(0L, -1, 25))
    }

    @Test fun accountHistoryCanPlayAndPageWithoutLocalRecords() {
        val item = Entry("abcdefghijk", "first", progress = 12000)
        val history = youtubeFeedPage("history", listOf(item, item)) { youtubeFeedPage("history", emptyList()) }
        assertEquals("play", history.sections.single().action)
        assertEquals(listOf(item), history.sections.single().entries)
        assertTrue(history.next)
        assertFalse(history.loadNextPage!!.invoke().next)
        assertEquals("detail", youtubeFeedPage("home", listOf(item)).sections.single().action)
    }

    @Test fun subscriptionFiltersRemainUsableForEmptyFeeds() {
        val updates = youtubeFeedPage("subscriptions", emptyList())
        val channels = youtubeFeedPage("channels", emptyList())
        assertEquals("subscriptions", updates.selectedFilterId)
        assertEquals("channels", channels.selectedFilterId)
        assertEquals(listOf("subscriptions", "channels"), updates.filters.map { it.id })
        assertEquals(updates.filters, channels.filters)
    }

    @Test fun malformedVideoIdsFailBeforeContactingTheService() {
        val youtube = YouTube(signed)
        val invalid = Entry("abcdefghij/", "invalid")
        assertThrows(Failure::class.java) { youtube.page(invalid.id, invalid) }
        assertThrows(Failure::class.java) { youtube.play(invalid, emptyList(), 1080) }
    }

    @Test fun qualityBelongsToOneVideoAndReusesTheCurrentManifest() {
        val heights = youtubeVideoHeights(listOf(1080, 2160, 0, 720, 1080, 4320))
        assertEquals(listOf(2160, 1080, 720), heights)
        val video = Entry("abcdefghijk", "one")
        val queue = listOf(video, Entry("abcdefghijl", "two"))
        val target = youtubeTarget(signed, video, queue, heights, 2160) { error("Should stay lazy") }
        val lower = target.withYouTubeHeight(1080)
        assertEquals(2160, target.selectedVideoQn)
        assertEquals(1080, lower.selectedVideoQn)
        assertSame(target.mediaSourceFactory, lower.mediaSourceFactory)
        assertSame(queue, lower.episodeQueue)
        assertEquals(target.key, lower.key)
        assertSame(lower, lower.withYouTubeHeight(1440))
        assertThrows(Failure::class.java) { youtubeTarget(signed, video, queue, emptyList(), 2160) { error("invalid") } }
    }
}
