package dev.njzy.purevideo

import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.model.digest
import dev.njzy.purevideo.core.model.historyKey
import dev.njzy.purevideo.ui.SharedArtLoads
import dev.njzy.purevideo.ui.mergePageEntries
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FeedLoadingTest {
    @Test
    fun cacheAndHistoryKeysKeepTheirExistingEncoding() {
        fun legacy(input: String, algorithm: String) =
            MessageDigest.getInstance(algorithm).digest(input.toByteArray()).joinToString("") {
                "%02x".format(it)
            }

        assertEquals(legacy("6:source3:封面图", "SHA-256"), historyKey("source", "封面图"))
        assertEquals(legacy("query", "MD5"), digest("query", "MD5"))
    }

    @Test
    fun paginationKeepsFirstOccurrenceOrderAndProgress() {
        val watched = Entry("a", "original", progress = 9000)
        val duplicate = watched.copy(progress = 0)
        val next = Entry("b", "next")
        val previous = listOf(watched, duplicate)
        assertEquals(listOf(watched, next), mergePageEntries(previous, listOf(duplicate, next, next)))
        assertEquals(listOf(watched, duplicate), previous)
    }

    @Test
    fun departingCardDoesNotCancelSharedArtwork() = runBlocking {
        val loads = SharedArtLoads<String>(this)
        val result = CompletableDeferred<String>()
        val card = async(start = CoroutineStart.UNDISPATCHED) { loads.await("art") { result.await() } }
        val hero = async(start = CoroutineStart.UNDISPATCHED) { loads.await("art") { error("duplicate") } }
        card.cancelAndJoin()
        assertFalse(hero.isCompleted)
        result.complete("image")
        assertEquals("image", hero.await())
    }

    @Test
    fun lastReaderCancelsWorkAndAllowsANewLoad() = runBlocking {
        withTimeout(3000) {
            val loads = SharedArtLoads<String>(this)
            val started = CompletableDeferred<Unit>()
            val stopped = CompletableDeferred<Unit>()
            val reader = async {
                loads.await("art") {
                    started.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        stopped.complete(Unit)
                    }
                }
            }
            started.await()
            reader.cancelAndJoin()
            stopped.await()
            assertEquals("fresh", loads.await("art") { "fresh" })
        }
    }
}
