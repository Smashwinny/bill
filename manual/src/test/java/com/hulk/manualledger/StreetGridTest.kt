package com.hulk.manualledger

import java.time.YearMonth
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class StreetGridTest {
    private val grid = StreetGrid(YearMonth.of(2021, 2))
    private val origin = StreetCamera(.5f, 0f, 0f, 15f)

    @Test fun diagonalPushContinuesForwardUntilTheNextCrossing() {
        var pose = origin.copy(x = .6f)
        repeat(11) {
            val next = grid.step(pose, .6f, .8f, .1f)
            assertTrue(next.x > pose.x)
            pose = next
        }
        assertEquals(1.5f, pose.x, 0f)
        assertTrue(grid.step(pose, .6f, .8f, .1f).y < 0f)
        val vertical = origin.copy(y = -.1f)
        assertTrue(grid.step(vertical, .8f, .6f, .1f).y < vertical.y)
    }

    @Test fun pushingAgainstEdgeRejectsNoiseButAllowsAnIntentionalTurn() {
        val edge = origin.copy(x = 3.5f)
        assertEquals(edge, grid.step(edge, 1f, .1f, .1f))
        assertTrue(grid.step(edge, 1f, .5f, .1f).y < 0f)
        assertEquals(origin, grid.step(origin.copy(x = .56f), .05f, 1f, .1f))
    }

    @Test fun movementUsesCameraHeadingAndScreenRight() {
        fun step(heading: Float, forward: Float, right: Float) =
            grid.step(origin.copy(heading = heading), forward, right, .1f)
        assertTrue(step(0f, 0f, 1f).y < 0f)
        assertTrue(step(90f, 0f, 1f).x > origin.x)
        assertTrue(step(180f, 1f, 0f).x < origin.x)
        assertTrue(step(-90f, -1f, 0f).y > 0f)
        assertEquals(origin, grid.step(origin, 0f, 0f, .1f))
        assertEquals(origin, grid.step(origin, 1f, 0f, 0f))
    }

    @Test fun sidewaysPushSeeksNearestIntersectionBeforeTurning() {
        var pose = origin.copy(x = .23f)
        repeat(4) { pose = grid.step(pose, 0f, 1f, .1f) }
        assertEquals(origin, pose)
        repeat(4) { pose = grid.step(pose, 0f, 1f, .1f) }
        assertTrue(pose.y < 0f)
        repeat(4) { pose = grid.step(pose, -1f, 0f, .1f) }
        assertEquals(origin, pose)
        assertTrue(grid.step(pose, -1f, 0f, .1f).x < .5f)
    }

    @Test fun perimeterAndStalledFramesNeverCutThroughLots() {
        for ((month, bound) in listOf(YearMonth.of(2021, 2) to 2f,
            YearMonth.of(2024, 2) to 2.5f, YearMonth.of(2026, 8) to 3f)) {
            val streets = StreetGrid(month)
            var pose = origin.copy(x = 3.52f, y = bound)
            repeat(800) { i ->
                val previous = pose
                val forward = if (i % 180 < 90) -1f else 1f
                val right = if (i % 260 < 130) 1f else -1f
                pose = streets.step(pose, forward, right, 20f)
                assertTrue(abs(pose.x) <= 3.5f && abs(pose.y) <= bound)
                assertTrue((pose.x + 3.5f) % 1f == 0f || (pose.y + bound) % 1f == 0f)
                assertTrue(previous.x == pose.x || previous.y == pose.y)
                assertTrue(hypot(previous.x - pose.x, previous.y - pose.y) <= .11f)
            }
        }
    }
}
