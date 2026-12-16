package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StreetSelectionTest {
    private val records = listOf(
        CityFloor("large", "家居", 500_000),
        CityFloor("a", "餐饮", 1),
        CityFloor("b", "餐饮", 1),
    )

    @Test fun historyFollowsLateExpensesUntilAnExplicitChoice() {
        val today = LocalDate.of(2026, 3, 6)
        val month = YearMonth.of(2026, 2)
        val loaded = mapOf(22 to records, 2 to records, 28 to emptyList())
        assertEquals(1, citySelectionDay(month, emptyMap(), null, today))
        assertEquals(22, citySelectionDay(month, loaded, null, today))
        assertEquals(12, citySelectionDay(month, loaded + (25 to records), 12, today))
        assertEquals(1, citySelectionDay(month, loaded, 1, today))
        assertEquals(22, citySelectionDay(month, loaded, 31, today))
        assertEquals(6, citySelectionDay(YearMonth.from(today), loaded, null, today))
        assertEquals(2, citySelectionDay(YearMonth.from(today), loaded, 2, today))
    }

    @Test fun emptyDateOffersNearestExpenseAndPrefersEarlierDayForTies() {
        val days = mapOf(22 to records, 12 to emptyList(), 2 to records)
        assertEquals(2, nearestExpenseDay(days, 12))
        assertEquals(22, nearestExpenseDay(days, 23))
        assertEquals(2, nearestExpenseDay(days, 1))
        assertNull(nearestExpenseDay(days, 22))
        assertNull(nearestExpenseDay(emptyMap(), 1))
        assertNull(nearestExpenseDay(mapOf(1 to emptyList()), 1))
    }

    @Test fun identicalTinyExpensesSelectDistinctLayersOnTheMonthlyScale() {
        val maximum = 1_000_000.0
        val a = requireNotNull(streetTransaction(2, records, maximum, "a"))
        val b = requireNotNull(streetTransaction(2, records, maximum, "b"))
        assertEquals(2, a.day)
        val first = requireNotNull(a.layer)
        val second = requireNotNull(b.layer)
        assertEquals("a", first.floor.transactionId)
        assertEquals("b", second.floor.transactionId)
        assertEquals(1.25f, first.bottom, 0f)
        assertTrue(first.bottom < first.top)
        assertEquals(first.top, second.bottom, 0f)
        assertTrue(second.bottom < second.top)
        assertNull(streetTransaction(2, records, maximum, "removed"))
    }
}
