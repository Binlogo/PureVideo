package dev.njzy.purevideo.core.source.youtube

import com.liskovsoft.mediaserviceinterfaces.ContentService
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.model.Page
import dev.njzy.purevideo.core.model.Section
import dev.njzy.purevideo.core.source.Failure
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class YouTubeFeedTest {
    @Test fun detailMergesGroupsIntoOneOrderedRecommendationRow() {
        fun group(vararg ids: String) = stub<MediaGroup> { getter ->
            check(getter == "getMediaItems")
            ids.map { id ->
                stub<MediaItem> { method ->
                    when (method) {
                        "getVideoId", "getTitle" -> id
                        "isLive", "isUpcoming" -> false
                        "getDurationMs" -> 0L
                        "getPercentWatched", "getStartTimeSeconds" -> 0
                        else -> null
                    }
                }
            }
        }

        val current = "abcdefghijk"
        val first = "lmnopqrstuv"
        val second = "12345678901"
        val groups = listOf(group(current, first), group(), group(first, second, current))
        val row = requireNotNull(relatedSection(groups, current))
        assertEquals("推荐", row.name)
        assertEquals(listOf(first, second), row.entries.map { it.id })
        assertEquals("detail", row.action)
        assertFalse(row.grid)
        assertNull(relatedSection(listOf(group(current, "invalid")), current))
        assertNull(relatedSection(null, current))
    }

    @Test fun homeSwapSkipsDuplicatesAndContinuesFromTheReplacement() = runBlocking {
        val old = Entry("abcdefghijk", "old")
        val fresh = Entry("lmnopqrstuv", "new")
        val last = youtubeFeedPage("home", listOf(Entry("12345678901", "last")))
        val current = youtubeFeedPage("home", listOf(old)) {
            youtubeFeedPage("home", listOf(old)) {
                youtubeFeedPage("home", listOf(old, fresh)) { last }
            }
        }
        val page = nextYouTubeRecommendations(current) { error("unexpected reload") }
        assertEquals(listOf(fresh), page.sections.single().entries)
        assertSame(last, page.loadNextPage?.invoke())
    }

    @Test fun exhaustedHomeReloadsOnceAndDoesNotReplaceWithEmptyOrRepeatedResults() {
        val old = Entry("abcdefghijk", "old")
        val fresh = Entry("lmnopqrstuv", "new")
        val current = youtubeFeedPage("home", listOf(old))
        val replacement = runBlocking {
            nextYouTubeRecommendations(current) { youtubeFeedPage("home", listOf(old, fresh)) }
        }
        assertEquals(listOf(fresh), replacement.sections.single().entries)
        for (entries in listOf(emptyList(), listOf(old))) {
            var calls = 0
            assertThrows(Failure::class.java) {
                runBlocking {
                    nextYouTubeRecommendations(current) {
                        calls++
                        youtubeFeedPage("home", entries)
                    }
                }
            }
            assertEquals(1, calls)
        }
    }

    @Test fun homeSwapStopsAtFailureOrAfterThreeDuplicateBatches() {
        val old = Entry("abcdefghijk", "old")
        val failed = youtubeFeedPage("home", listOf(old)) { throw Failure("offline") }
        assertThrows(Failure::class.java) {
            runBlocking { nextYouTubeRecommendations(failed) { error("unexpected reload") } }
        }
        var calls = 0
        fun repeated(): Page = youtubeFeedPage("home", listOf(old)) { calls++; repeated() }
        assertThrows(Failure::class.java) {
            runBlocking { nextYouTubeRecommendations(repeated()) { error("unexpected reload") } }
        }
        assertEquals(3, calls)
    }

    @Test fun pagingRechecksAccountAndStopsAtRepeatedCursor() {
        val group = stub<MediaGroup> { method ->
            when (method) {
                "getNextPageKey" -> "same"
                "getMediaItems" -> emptyList<Any>()
                else -> error(method)
            }
        }
        var requests = 0
        val service = stub<ContentService> { method ->
            check(method == "getHistory" || method == "continueGroup")
            requests++
            group
        }
        var signedIn = true
        val feed = YouTubeFeed {
            if (!signedIn) throw Failure("signed out")
            service
        }
        val more = checkNotNull(feed.first("me", "").loadNextPage)
        signedIn = false
        assertThrows(Failure::class.java) { more() }
        assertEquals(1, requests)
        signedIn = true
        val last = more()
        assertEquals(2, requests)
        assertFalse(last.next)
        assertNull(last.loadNextPage)
    }

    @Test fun channelFilterUsesChannelServiceEvenWhenEmpty() {
        val group = stub<MediaGroup> { null }
        val service = stub<ContentService> { method ->
            check(method == "getSubscribedChannelsByName")
            group
        }
        val page = YouTubeFeed { service }.first("me", "channels")
        assertEquals("channels", page.selectedFilterId)
        assertFalse(page.next)
    }

    @Test fun personalSectionsKeepIndependentRoutingAndActions() {
        val history = youtubeFeedPage("history", emptyList())
        val later = youtubeFeedPage("watchLater", emptyList())
        assertEquals("history", history.selectedFilterId)
        assertEquals("play", history.sections.single().action)
        assertEquals("watchLater", later.selectedFilterId)
        assertEquals("稍后再看", later.sections.single().name)
        assertEquals("detail", later.sections.single().action)
        assertTrue(later.filters.isEmpty())
        assertTrue(youtubeFeedPage("home", emptyList()).selectedFilterId.isBlank())
    }

    @Test fun profileImagesOnlyUseTrustedYouTubeHosts() {
        val url = "https://yt3.googleusercontent.com/example"
        assertEquals(url, youtubeAvatar(url))
        assertEquals("", youtubeAvatar("https://yt3.ggpht.com.invalid/example"))
        assertEquals("", youtubeAvatar(null))
    }

    @Test fun playbackQueueKeepsHeroFirstAndRejectsUnrelatedPages() {
        val current = Entry("abcdefghijk", "current")
        val next = Entry("lmnopqrstuv", "next")
        val channel = Entry("channel:key", "channel", folder = true)
        val page = Page(listOf(Section("related", listOf(next, current, channel, next))), hero = current)
        assertEquals(listOf(current, next), page.youtubeQueue(current))
        assertTrue(page.youtubeQueue(Entry("12345678901", "other")).isEmpty())
    }

    private inline fun <reified T> stub(crossinline answer: (String) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            answer(method.name)
        } as T
}
