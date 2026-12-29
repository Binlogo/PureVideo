package dev.njzy.purevideo

import dev.njzy.purevideo.core.source.extension.ExtensionHistory
import org.junit.Assert.assertEquals
import org.junit.Test

class ExtensionHistoryTest {
    private val sent = mutableListOf<Long>()
    private val history = ExtensionHistory { sent.add(it) }

    @Test fun waitsForPlaybackAndDoesNotReportBufferingOrSurfaceSwaps() {
        history.tick(0, 0, playing = true, ready = false)
        history.tick(100, 0, true, true)
        history.tick(200, 100, true, false)
        history.tick(300, 150, true, true)
        history.tick(240099, 239000, true, true)
        assertEquals(listOf(3000L), sent)
        history.tick(240100, 240000, true, true)
        assertEquals(listOf(3000L, 240000L), sent)
    }

    @Test fun resumeCancelsPauseAndLongPauseReportsOnce() {
        history.tick(0, 5000, true, true)
        history.tick(1000, 6000, false, true)
        history.tick(10999, 6000, true, true)
        history.tick(12000, 7000, false, true)
        history.tick(21999, 7000, false, true)
        assertEquals(listOf(5000L), sent)
        history.tick(22000, 7000, false, true)
        history.tick(24000, 7001, false, true)
        assertEquals(listOf(5000L, 7000L), sent)
    }

    @Test fun seeksWaitForSettledPositionAndExitDoesNotDuplicateEnd() {
        history.tick(0, 12000, true, true)
        history.onSeek()
        history.tick(100, 50000, true, false)
        history.onSeek()
        history.tick(200, 8000, false, true)
        history.report(100000)
        history.report(100000)
        assertEquals(listOf(12000L, 8000L, 100000L), sent)
    }

    @Test fun periodicSeekAndExitSyncWithoutASettingsDependency() {
        history.tick(0, 8000, true, true)
        history.onSeek()
        history.tick(200, 10000, true, true)
        history.report(15000)
        assertEquals(listOf(8000L, 10000L, 15000L), sent)
    }
}
