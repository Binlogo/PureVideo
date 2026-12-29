package dev.njzy.purevideo.core.source.extension

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Test

class ExtensionDiscoveryTest {
    @Test fun burstsSkipStaleResultsAndRecoverAfterFailure() = runBlocking {
        val caller = Thread.currentThread()
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val failed = CompletableDeferred<Unit>()
        val results = Channel<List<ExtensionDescriptor>>(Channel.UNLIMITED)
        val source = ExtensionDescriptor("org.example", "a".repeat(64), "Test", emptySet())
        var scans = 0
        val discovery = ExtensionDiscovery {
            assertNotSame(caller, Thread.currentThread())
            when (++scans) {
                1 -> {
                    started.complete(Unit)
                    check(release.await(5, TimeUnit.SECONDS))
                    emptyList()
                }
                2 -> listOf(source)
                3 -> {
                    failed.complete(Unit)
                    error("PackageManager unavailable")
                }
                else -> emptyList()
            }
        }
        val worker = launch {
            discovery.observe {
                assertSame(caller, Thread.currentThread())
                results.trySend(it).getOrThrow()
            }
        }
        try {
            withTimeout(5000) {
                started.await()
                repeat(50) { discovery.refresh() }
                release.countDown()
                assertEquals(listOf(source), results.receive())
                assertEquals(2, scans)
                discovery.refresh()
                failed.await()
                discovery.refresh()
                assertTrue(results.receive().isEmpty())
                assertEquals(4, scans)
            }
        } finally {
            release.countDown()
            worker.cancelAndJoin()
        }
    }
}
