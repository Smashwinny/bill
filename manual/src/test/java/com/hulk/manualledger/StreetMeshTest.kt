package com.hulk.manualledger

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class StreetMeshTest {
    @Test fun denseMonthSharesGeometryAcrossAllDateOverlays() {
        val month = YearMonth.of(2026, 8)
        val days = mapOf(1 to (1..500).map { CityFloor("$it", "交通", 100) })
        val base = buildCityScene(month, days, null)
        val mesh = StreetMesh(base)
        for (day in 1..month.lengthOfMonth()) {
            val overview = base.withSelection(day)
            assertSame(mesh.scene.buildings, overview.buildings)
            assertSame(mesh.scene.shadows, overview.shadows)
            val overlay = mesh.scene.selections.getValue(day)
            assertEquals(CalendarProjection.dayCenter(month, day), overlay.center)
            assertEquals(5, overlay.faces.size)
            val rings = overview.ground.filter { it.kind == CityFaceKind.SELECTED_RING }
            assertEquals(4, rings.size)
            assertTrue(rings.all { it.day == day })
        }
        assertFalse(base.ground.any { it.kind == CityFaceKind.SELECTED_RING })
    }

    @Test fun shortMonthUsesItsOwnSidewalksAndClearedData() {
        val month = YearMonth.of(2021, 2)
        val base = buildCityScene(month, emptyMap(), null)
        assertEquals(28, base.ground.count { it.kind == CityFaceKind.SIDEWALK })
        assertSame(base, base.withSelection(29))
        assertTrue(base.buildings.isEmpty())
        assertEquals(-1.5f, StreetMesh(base).rowOffset, .00001f)
    }
}
