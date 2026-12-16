package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class StreetDestinationTest {
    private val month = YearMonth.of(2026, 2)
    private fun floor(id: String, cents: Long) = CityFloor(id, "交通", cents)

    @Test fun highestDailySumCanBeatLargestTransaction() {
        val peak = requireNotNull(streetPeak(month, mapOf(
            13 to listOf(floor("a", 550), floor("b", 650)),
            22 to listOf(floor("c", 1199)),
        )))
        assertEquals(1200L, peak.amountCents)
        assertEquals(13, peak.next(22))
        assertEquals(13, peak.next(13))
    }

    @Test fun tiedPeaksCycleInDateOrderAndWrap() {
        val peak = requireNotNull(streetPeak(month, mapOf(
            22 to listOf(floor("a", 100)),
            2 to listOf(floor("b", 40), floor("c", 60)),
            6 to listOf(floor("d", 99)),
        )))
        assertEquals(2, peak.next(6))
        assertEquals(22, peak.next(2))
        assertEquals(2, peak.next(22))
    }

    @Test fun emptyMonthHasNoShortcutAndLeapDayIsOnlyValidInLeapYears() {
        assertNull(streetPeak(month, emptyMap()))
        val days = mapOf(1 to emptyList(), 29 to listOf(floor("a", 1)))
        assertNull(streetPeak(month, days))
        assertEquals(29, streetPeak(YearMonth.of(2024, 2), days)?.next(1))
    }
}
