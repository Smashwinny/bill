package com.hulk.manualledger

import java.time.YearMonth
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class StreetJourneyTest {
    private val month = YearMonth.of(2026, 8)
    private val start = StreetCamera(.12f, -1f, 175f, 8f)
    private val goal = StreetCamera(2.5f, 1.4f, -172f, 17f, fov = 62f)

    @Test fun takesShortestStreetAndTurnsOnlyAtIntersections() {
        val straight = StreetJourney(month, start, start.copy(x = .38f))
        assertEquals(2, straight.points.size)
        val crossing = StreetJourney(month, start, goal)
        assertEquals(3, crossing.points.size)
        assertEquals(goal.x, crossing.points[1].x, 0f)
        assertEquals(start.y, crossing.points[1].y, 0f)
        val parallel = StreetJourney(month, start, start.copy(y = 2f))
        assertEquals(4, parallel.points.size)
        assertEquals(.5f, parallel.points[1].x, 0f)
    }

    @Test fun shortTurnAndIdenticalEndpointsAreSafe() {
        val end = start.copy(heading = -175f)
        val journey = StreetJourney(month, start, end)
        assertEquals(180f, journey.at(journey.duration / 2).heading, .001f)
        assertEquals(end, journey.at(journey.duration))
        assertEquals(start, StreetJourney(month, start, start).at(0f))
    }

    @Test fun resumeAndReturnReachExactSavedPose() {
        val outbound = StreetJourney(month, start, goal)
        val playback = StreetPlayback(outbound)
        playback.frame(0L)
        val saved = playback.frame(2_000_000_000L)
        playback.pause()
        assertEquals(saved, playback.frame(60_000_000_000L))
        val back = StreetJourney(month, goal, saved)
        assertEquals(saved, back.at(back.duration))
        assertEquals(goal, playback.frame(80_000_000_000L))
    }

    @Test fun traversesAllMonthLayoutsInBothDirectionsWithoutEnteringPlots() {
        for (m in listOf(YearMonth.of(2021, 2), YearMonth.of(2024, 2), month)) {
            val half = .5f - CalendarProjection.dayCenter(m, 1).y
            val edge = StreetCamera(-3.52f, -half, 0f, 8f)
            val poses = listOf(edge, goal, goal.copy(x = -1.5f, y = -.73f),
                StreetCamera.forDay(m, m.lengthOfMonth(), 1.5f))
            for (a in poses) for (b in poses) {
                val journey = StreetJourney(m, a, b)
                assertTrue(journey.duration in 0f..10f)
                assertEquals(a, journey.at(0f))
                assertEquals(b, journey.at(journey.duration))
                repeat(401) {
                    val p = journey.at(journey.duration * it / 400f)
                    assertTrue(p.x == round(p.x + 3.5f) - 3.5f || p.y == round(p.y + half) - half)
                }
            }
        }
    }
}
