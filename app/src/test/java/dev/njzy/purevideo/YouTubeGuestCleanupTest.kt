package dev.njzy.purevideo

import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.storage.youtubeGuestKeysToRemove
import org.junit.Assert.*
import org.junit.Test

class YouTubeGuestCleanupTest {
    private val guest = SourceInstance(Kind.YOUTUBE, "YouTube · 游客", id = "old")
    private val signed = SourceInstance(Kind.YOUTUBE, "YouTube", secret = "msc:fixture", accountScope = "channel", id = "old")
    private val video = Entry("abcdefghijk", "sample", version = "1")
    private val guestKey = PlaybackTarget(guest, video, "").key
    private val signedKey = PlaybackTarget(signed, video, "").key
    private val row = History(video.id, video.version, "", video.name, "", guestKey, 1000, "")

    @Test fun guestCleanupIncludesOnlyIndexedProgressAndMatchingSelection() {
        val removed = youtubeGuestKeysToRemove("old", guest, "old") { listOf(row) }
        assertEquals(setOf("server.old", "history.old", "last", guestKey), removed)
        assertFalse(signedKey in removed)
        assertEquals(setOf("server.old", "history.old"), youtubeGuestKeysToRemove("old", guest, "other") { emptyList() })
    }

    @Test fun unrelatedOrAmbiguousSourcesAreUntouched() {
        for (source in listOf(
            null, signed, SourceInstance(Kind.BILI, "guest", id = "old"),
            SourceInstance(Kind.YOUTUBE, "signed", accountScope = "channel", id = "old"),
            SourceInstance(Kind.YOUTUBE, "partial", secret = "msc:fixture", id = "old"),
            SourceInstance(Kind.YOUTUBE, "guest", id = "other"),
        )) {
            assertTrue(youtubeGuestKeysToRemove("old", source, "old") { error("Unexpected history lookup") }.isEmpty())
        }
    }

    @Test fun unreadableOrMixedHistoryPreservesTheEntireRecord() {
        assertTrue(youtubeGuestKeysToRemove("old", guest, "old") { null }.isEmpty())
        for (foreignKey in listOf(signedKey, "global.cinema.prefs", "server.other")) {
            assertTrue(youtubeGuestKeysToRemove("old", guest, "old") { listOf(row, row.copy(key = foreignKey)) }.isEmpty())
        }
    }
}
