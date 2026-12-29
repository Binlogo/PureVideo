package dev.njzy.purevideo.core.source.extension

import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.model.Page
import dev.njzy.purevideo.core.model.Section
import dev.njzy.purevideo.core.source.Failure
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ExtensionFeedTest {
    @Test fun detailMergesValidUniqueRecommendationsAndRetainsProgress() {
        val entry = Entry("abcdefghijk", "first", progress = 12000)
        val data = org.json.JSONObject("""{"hero":{"id":"abcdefghijk","name":"detail","tags":["a"]},
            "entries":[{"id":"abcdefghijk","name":"current"},{"id":"lmnopqrstuv","name":"next"},
            {"id":"lmnopqrstuv","name":"repeat"},{"id":"../bad","name":"invalid"}]}""")
        val page = extensionDetailPage(data, entry)
        assertEquals(12000L, page.hero!!.progress)
        assertEquals("detail", page.hero!!.name)
        assertEquals("lmnopqrstuv", page.sections.single().entries.single().id)
        assertThrows(Failure::class.java) { extensionDetailPage(data, Entry("lmnopqrstuv", "other")) }
    }

    @Test fun homeSwapSkipsDuplicatesAndContinuesFromTheReplacement() = runBlocking {
        val old = Entry("abcdefghijk", "old")
        val fresh = Entry("lmnopqrstuv", "new")
        val last = extensionFeedPage("home", listOf(Entry("12345678901", "last")))
        val current = extensionFeedPage("home", listOf(old)) {
            extensionFeedPage("home", listOf(old)) {
                extensionFeedPage("home", listOf(old, fresh)) { last }
            }
        }
        val page = nextExtensionRecommendations(current) { error("unexpected reload") }
        assertEquals(listOf(fresh), page.sections.single().entries)
        assertSame(last, page.loadNextPage?.invoke())
    }

    @Test fun exhaustedHomeReloadsOnceAndDoesNotReplaceWithEmptyOrRepeatedResults() {
        val old = Entry("abcdefghijk", "old")
        val fresh = Entry("lmnopqrstuv", "new")
        val current = extensionFeedPage("home", listOf(old))
        val replacement = runBlocking {
            nextExtensionRecommendations(current) { extensionFeedPage("home", listOf(old, fresh)) }
        }
        assertEquals(listOf(fresh), replacement.sections.single().entries)
        for (entries in listOf(emptyList(), listOf(old))) {
            var calls = 0
            assertThrows(Failure::class.java) {
                runBlocking {
                    nextExtensionRecommendations(current) {
                        calls++
                        extensionFeedPage("home", entries)
                    }
                }
            }
            assertEquals(1, calls)
        }
    }

    @Test fun homeSwapStopsAtFailureOrAfterThreeDuplicateBatches() {
        val old = Entry("abcdefghijk", "old")
        val failed = extensionFeedPage("home", listOf(old)) { throw Failure("offline") }
        assertThrows(Failure::class.java) {
            runBlocking { nextExtensionRecommendations(failed) { error("unexpected reload") } }
        }
        var calls = 0
        fun repeated(): Page = extensionFeedPage("home", listOf(old)) { calls++; repeated() }
        assertThrows(Failure::class.java) {
            runBlocking { nextExtensionRecommendations(repeated()) { error("unexpected reload") } }
        }
        assertEquals(3, calls)
    }

    @Test fun pagingStopsAtRepeatedCursorAndRetainsTab() {
        val data = org.json.JSONObject("""{"entries":[],"cursor":"same"}""")
        val first = extensionPage(data, "channels", "") { cursor ->
            extensionPage(data, "channels", cursor) { error("repeated") }
        }
        assertEquals("channels", first.selectedFilterId)
        assertNull(first.loadNextPage!!.invoke().loadNextPage)
    }

    @Test fun personalSectionsKeepIndependentRoutingAndActions() {
        val history = extensionFeedPage("history", emptyList())
        val later = extensionFeedPage("watchLater", emptyList())
        assertEquals("history", history.selectedFilterId)
        assertEquals("play", history.sections.single().action)
        assertEquals("watchLater", later.selectedFilterId)
        assertEquals("稍后再看", later.sections.single().name)
        assertEquals("detail", later.sections.single().action)
        assertTrue(later.filters.isEmpty())
        assertTrue(extensionFeedPage("home", emptyList()).selectedFilterId.isBlank())
    }

    @Test fun artworkRejectsCredentialsAndLocalSchemes() {
        val url = "https://images.example.org/example"
        assertEquals(url, extensionArtwork(url))
        assertEquals("", extensionArtwork("https://user@images.example.org/example"))
        assertEquals("", extensionArtwork(null))
        assertFalse(validHttps("file:///private"))
        assertFalse(validHttps("content://app/data"))
    }

    @Test fun playbackQueueKeepsHeroFirstAndRejectsUnrelatedPages() {
        val current = Entry("abcdefghijk", "current")
        val next = Entry("lmnopqrstuv", "next")
        val channel = Entry("channel:key", "channel", folder = true)
        val page = Page(listOf(Section("related", listOf(next, current, channel, next))), hero = current)
        assertEquals(listOf(current, next), page.extensionQueue(current))
        assertTrue(page.extensionQueue(Entry("12345678901", "other")).isEmpty())
    }
}
