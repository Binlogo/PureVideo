package dev.njzy.purevideo

import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.model.Kind
import dev.njzy.purevideo.core.model.SourceInstance
import dev.njzy.purevideo.core.source.Failure
import dev.njzy.purevideo.core.source.extension.*
import dev.njzy.purevideo.ui.buildAllBrowseNavTabs
import dev.njzy.purevideo.ui.buildSourcePortalItems
import dev.njzy.purevideo.ui.extensionPortalItems
import dev.njzy.purevideo.player.resolveCinemaBufferConfig
import org.junit.Assert.*
import org.junit.Test

class ExtensionTest {
    private val provider = ExtensionDescriptor("org.example.video", "f".repeat(64), "Video",
        setOf("search", "shuffle", "history", "samples"))
    private val signed = connected(provider.features)
    private fun connected(features: Set<String>) = SourceInstance(Kind.EXTENSION, provider.name, root = provider.root,
        accountScope = "a".repeat(64), extensionFeatures = features)

    @Test fun onlySamplePipesReduceForwardBufferWithoutChangingRewindOrStartup() {
        for (heap in listOf(128L, 576L)) {
            val ordinary = resolveCinemaBufferConfig(false, heap shl 20)
            val pipe = resolveCinemaBufferConfig(false, heap shl 20, samplePipe = true)
            assertEquals(50_000, ordinary.maxBufferMs)
            assertEquals(ordinary.copy(maxBufferMs = 30_000), pipe)
            assertTrue(pipe.minBufferMs < pipe.maxBufferMs)
        }
        assertEquals(resolveCinemaBufferConfig(true), resolveCinemaBufferConfig(true, samplePipe = true))
    }

    @Test fun directMediaOnlyReadsTheProvidingPackageOrHttps() {
        val authority = provider.authority
        assertTrue(validDirectMedia("content://$authority/media/clip", authority))
        assertTrue(validDirectMedia("https://media.example.org/video.mp4", authority))
        assertFalse(validDirectMedia("content://other/media/clip", authority))
        assertFalse(validDirectMedia("content://$authority/media/../private", authority))
        assertFalse(validDirectMedia("file:///secret", authority))
    }

    @Test fun accountlessSourceDoesNotInheritAccountFeatures() {
        val source = SourceInstance(Kind.EXTENSION, "Demo", provider.root, accountScope = "public")
        assertTrue(ExtensionSource.isConnected(source))
        assertFalse(source.caps.search)
        assertEquals(listOf("home"), buildAllBrowseNavTabs(source, emptyList()).map { it.id })
        assertNotEquals(provider.root, provider.copy(digest = "0".repeat(64)).root)
    }

    @Test fun extensionRequiresAProtocolAccount() {
        for (scope in listOf("", "guest", "old", "a".repeat(65))) {
            val invalid = SourceInstance(Kind.EXTENSION, "Extension", root = provider.root, accountScope = scope)
            assertThrows(Failure::class.java) { ExtensionSource(invalid) }
        }
        assertFalse(ExtensionSource.isConnected(SourceInstance(Kind.EXTENSION, "Extension", secret = "legacy", accountScope = signed.accountScope)))
        assertFalse(ExtensionSource.isConnected(SourceInstance(Kind.BILI, "B", root = signed.root, accountScope = signed.accountScope)))
        assertTrue(ExtensionSource.isConnected(signed))
    }

    @Test fun signedAccountShowsHomeAndPersonalCenter() {
        assertTrue(signed.caps.search)
        assertFalse(signed.caps.serverProgress || signed.caps.files || signed.caps.comments)
        val tabs = buildAllBrowseNavTabs(signed, emptyList())
        assertEquals(listOf("home", "me"), tabs.map { it.id })
        assertEquals(listOf("推荐", "我的"), tabs.map { it.name })
    }

    @Test fun personalRailFollowsAdvertisedFeaturesInHostOrder() {
        val partial = connected(setOf("watchLater", "subscriptions"))
        assertEquals(listOf("subscriptions", "watchLater"), partial.personalRail().map { it.id })
        assertEquals(listOf("首页", "我的"), buildAllBrowseNavTabs(partial, emptyList()).map { it.name })
        assertEquals("watchLater", connected(setOf("watchLater")).personalRail().single().id)
    }

    @Test fun sameNamedPluginAndAndroidExtensionKeepDistinctPortalEntries() {
        val android = extensionPortalItems(listOf(provider)).single()
        val plugin = android.copy(id = "plugin:${provider.packageName}")
        val entries = buildSourcePortalItems(listOf(plugin, android, android))
        assertEquals(listOf(plugin, android), entries.takeLast(2))
    }

    @Test fun portalOnlyOffersInstalledExtensions() {
        val normal = buildSourcePortalItems()
        val expanded = buildSourcePortalItems(extensionPortalItems(listOf(provider)))
        assertEquals(normal, expanded.dropLast(1))
        assertTrue(expanded.last().isPlugin)
        assertEquals("连接扩展", expanded.last().sheetName)
        assertEquals(Kind.EXTENSION, expanded.last().kind)
    }

    @Test fun accountHistoryCanPlayAndPageWithoutLocalRecords() {
        val item = Entry("abcdefghijk", "first", progress = 12000)
        val history = extensionFeedPage("history", listOf(item, item)) { extensionFeedPage("history", emptyList()) }
        assertEquals("play", history.sections.single().action)
        assertEquals(listOf(item), history.sections.single().entries)
        assertTrue(history.next)
        assertFalse(history.loadNextPage!!.invoke().next)
        assertEquals("detail", extensionFeedPage("home", listOf(item)).sections.single().action)
    }

    @Test fun subscriptionFiltersRemainUsableForEmptyFeeds() {
        val updates = extensionFeedPage("subscriptions", emptyList())
        val channels = extensionFeedPage("channels", emptyList())
        assertEquals("subscriptions", updates.selectedFilterId)
        assertEquals("channels", channels.selectedFilterId)
        assertEquals(listOf("subscriptions", "channels"), updates.filters.map { it.id })
        assertEquals(updates.filters, channels.filters)
    }

    @Test fun malformedVideoIdsFailBeforeContactingTheService() {
        val extension = ExtensionSource(signed)
        val invalid = Entry("abcdefghij/", "invalid")
        assertThrows(Failure::class.java) { extension.page(invalid.id, invalid) }
        assertThrows(Failure::class.java) { extension.play(invalid, emptyList(), 1080) }
    }

    @Test fun qualityBelongsToOneVideoAndReusesTheCurrentManifest() {
        val heights = extensionVideoHeights(listOf(1080, 2160, 0, 720, 1080, 4320))
        assertEquals(listOf(2160, 1080, 720), heights)
        val video = Entry("abcdefghijk", "one")
        val queue = listOf(video, Entry("abcdefghijl", "two"))
        val target = extensionTarget(signed, video, queue, heights, 2160) { error("Should stay lazy") }
        val lower = target.withExtensionHeight(1080)
        assertEquals(2160, target.selectedVideoQn)
        assertEquals(1080, lower.selectedVideoQn)
        assertSame(target.mediaSourceFactory, lower.mediaSourceFactory)
        assertSame(queue, lower.episodeQueue)
        assertEquals(target.key, lower.key)
        assertSame(lower, lower.withExtensionHeight(1440))
        assertThrows(Failure::class.java) { extensionTarget(signed, video, queue, emptyList(), 2160) { error("invalid") } }
    }
}
