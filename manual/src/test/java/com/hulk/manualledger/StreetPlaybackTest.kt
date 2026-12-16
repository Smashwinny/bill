package com.hulk.manualledger

import java.time.YearMonth
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class StreetPlaybackTest {
    private val month = YearMonth.of(2026, 8)
    private val start = StreetCamera.forDay(month, 1, .6f)
    private val route = StreetRoute(start, month, setOf(1, 28))

    @Test fun backgroundTimeDoesNotCompleteOutboundOrReturnJourney() {
        val destination = StreetCamera.forDay(month, 28, 1.2f)
        for (path in listOf(StreetJourney(month, start, destination), StreetJourney(month, destination, start))) {
            val clock = StreetPlayback(path)
            clock.frame(0L)
            val saved = clock.frame(500_000_000L)
            clock.pause()
            assertEquals(saved, clock.frame(15_500_000_000L))
            assertFalse(clock.finished)
            assertEquals(path.at(1f), clock.frame(16_000_000_000L))
        }
    }

    @Test fun continuingBetweenRowsPreservesDirectionAndExcludesPausedTime() {
        val playback = StreetPlayback(route)
        val step = (1..(route.duration * 10).toInt()).first {
            abs(route.at(it / 10f).y - start.y) > .1f
        }
        val pausedAt = step * 100_000_000L
        assertEquals(start, playback.frame(0))
        val pose = playback.frame(pausedAt)
        playback.pause()
        assertEquals(pose, playback.frame(pausedAt + 5_000_000_000L))
        val resumed = playback.frame(pausedAt + 6_000_000_000L)
        assertEquals(route.at((pausedAt + 1_000_000_000L) / 1_000_000_000f), resumed)
        assertTrue(abs(resumed.y - start.y) > abs(pose.y - start.y))
        assertFalse(playback.finished)
    }

    @Test fun repeatedPausesDoNotAdvanceTimeAndLastFrameIsClamped() {
        val playback = StreetPlayback(route)
        repeat(3) {
            playback.pause()
            assertEquals(start, playback.frame(it * 100_000_000_000L))
            assertFalse(playback.finished)
        }
        assertEquals(route.at(route.duration), playback.frame(500_000_000_000L))
        assertTrue(playback.finished)
    }
}
