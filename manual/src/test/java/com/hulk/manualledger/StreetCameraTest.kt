package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class StreetCameraTest {
    @Test fun everyDateHasAnUnobstructedStreetAndBoundedTravel() {
        for (month in listOf(YearMonth.of(2024,2), YearMonth.of(2026,2), YearMonth.of(2026,8))) {
            for (day in 1..month.lengthOfMonth()) for (height in listOf(0f,.1f,1.2f,2.5f)) {
                val camera = StreetCamera.forDay(month, day, height)
                val center = CalendarProjection.dayCenter(month,day)
                assertEquals(center.y+.5f,camera.y,.00001f)
                assertTrue(camera.x in -3.52f..3.52f)
                assertEquals(camera, camera.arriving(1f))
                assertTrue(camera.arriving(0f).eye > CityCalendarModel.MAX_HEIGHT)
                for (distance in listOf(-100f,100f)) {
                    val moved = camera.move(distance)
                    assertTrue(moved.x in -3.52f..3.52f)
                    assertEquals(camera.y,moved.y,0f)
                }
            }
        }
    }

    @Test fun nearestFacadeWinsEvenWhenFartherFacadeIsListedFirst() {
        fun wall(y: Float, day: Int) = CityFace(listOf(ScenePoint(-1f,y), ScenePoint(1f,y),
            ScenePoint(1f,y,2f), ScenePoint(-1f,y,2f)), androidx.compose.ui.graphics.Color.Red, day)
        val scene = CityScene(emptyList(), emptyList(), listOf(wall(4f, 12),wall(2f, 5)))
        val start = ScenePoint(0f,0f,1f)
        assertEquals(5,streetHit(start, ScenePoint(0f,10f,1f),scene)?.day)
        assertNull(streetHit(start, ScenePoint(0f,-10f,1f),scene))
        assertNull(streetHit(start, ScenePoint(0f,1f,1f),scene))
        assertNull(streetHit(start, ScenePoint(0f,10f,20f),scene))
    }

    @Test fun tourTurnsOnlyAtIntersectionsAndNeverCrossesABuilding() {
        val month = YearMonth.of(2026,8)
        val anchor = CalendarProjection.dayCenter(month,1).y + .5f
        for (day in listOf(1, 14, 31)) {
            val origin = StreetCamera.forDay(month,day,1.4f)
            val route = StreetRoute(origin,month,setOf(1,2,14,28,31))
            assertEquals(origin,route.at(0f))
            val samples = (0..(route.duration*10).toInt()).map { route.at(it/10f) }
            assertTrue(samples.map { it.y }.distinct().size > 3)
            samples.forEach { c ->
                val dy = c.y-anchor
                val dx = c.x-.5f
                assertTrue(kotlin.math.abs(dy-kotlin.math.round(dy)) < .001f ||
                    kotlin.math.abs(dx-kotlin.math.round(dx)) < .001f)
            }
        }
    }

    @Test fun picksTheActualTransactionEvenWhenAdjacentCategoriesAreIdentical() {
        val month = YearMonth.of(2026,2)
        val floors = listOf(CityFloor("a","交通",100), CityFloor("b","交通",300))
        val scene = buildCityScene(month, mapOf(14 to floors),14)
        val center = CalendarProjection.dayCenter(month,14)
        fun pick(z: Float) = streetHit(center.copy(y=center.y+.5f,z=z),
            center.copy(y=center.y-.5f,z=z),scene)?.layer?.floor
        assertEquals(floors[0],pick(.32f))
        assertEquals(floors[1],pick(.95f))
        assertNull(pick(2.6f))
    }
}
