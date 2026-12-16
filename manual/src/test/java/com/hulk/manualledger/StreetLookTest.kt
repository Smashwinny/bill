package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class StreetLookTest {
    private val start = StreetCamera(1f, 2f, 15f, 10f)

    @Test fun offsetsFollowTheRouteWithoutChangingItsPositionOrTiming() {
        val route = StreetRoute(start, YearMonth.of(2026, 8), setOf(1, 14, 28))
        val look = StreetLook().look(15f, 3f, 1.25f).look(-5f, 4f, .8f)
        for (step in 0..100) {
            val frame = route.at(route.duration * step / 100f)
            assertEquals(frame, StreetLook().apply(frame))
            assertEquals(frame.look(10f, 7f, 1f), look.apply(frame))
        }
    }

    @Test fun zoomRemainsRelativeToEachNewBaseAndCanBeReversed() {
        val look = StreetLook().look(0f, 0f, 1.5f)
        assertEquals(48f, look.apply(start).fov, .001f)
        assertEquals(60f, look.apply(start.copy(fov = 90f)).fov, .001f)
        assertEquals(start, look.look(0f, 0f, 1f / 1.5f).apply(start))
    }

    @Test fun gestureLimitsMatchCameraAndMalformedChangesAreIgnored() {
        assertEquals(start, StreetLook().look(Float.NaN, Float.POSITIVE_INFINITY, 0f).apply(start))
        val up = StreetLook().look(720f, 500f, 99f).apply(start.copy(elevation = -36f, fov = 92f))
        assertEquals(76f, up.elevation, 0f)
        assertEquals(42f, up.fov, .001f)
        val down = StreetLook().look(-720f, -500f, .01f).apply(start.copy(elevation = 76f, fov = 42f))
        assertEquals(-36f, down.elevation, 0f)
        assertEquals(92f, down.fov, .001f)
    }
}
