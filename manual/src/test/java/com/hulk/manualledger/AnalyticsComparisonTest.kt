package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

class AnalyticsComparisonTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun tx(
        id: String,
        dateTime: String,
        cents: Long,
        category: String = "饮食 › 午餐",
        type: ManualTransactionType = ManualTransactionType.EXPENSE,
        deletedAtMs: Long? = null,
        currency: String = "CNY",
        originalAmount: String? = null,
        originalCurrency: String? = null,
        exchangeRate: String? = null,
        exchangeRateDate: String? = null,
        exchangeRateSource: String? = null,
    ): ManualTransactionEntity {
        val ms = LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()
        return ManualTransactionEntity(
            id = id,
            type = type,
            amountCents = cents,
            currency = currency,
            category = category,
            account = "现金",
            targetAccount = null,
            occurredAtMs = ms,
            note = null,
            createdAtMs = ms,
            updatedAtMs = ms,
            deletedAtMs = deletedAtMs,
            originalAmount = originalAmount,
            originalCurrency = originalCurrency,
            exchangeRate = exchangeRate,
            exchangeRateDate = exchangeRateDate,
            exchangeRateSource = exchangeRateSource,
        )
    }

    @Test
    fun momAndYoyComputeSamePeriodAndFullDeltasAndExcludeTrashAndTransfers() {
        val rows = listOf(
            // Current month: 2026-06 (today = 2026-06-10 -> elapsedDays = 10)
            tx("c1", "2026-06-02T12:00:00", 12_000, "饮食 › 午餐"),
            tx("c2", "2026-06-08T19:00:00", 18_000, "购物 › 服饰"),
            tx("c-inc", "2026-06-05T09:00:00", 500_000, "工资", type = ManualTransactionType.INCOME),
            tx("c-tr", "2026-06-06T10:00:00", 99_000, "转账", type = ManualTransactionType.TRANSFER),
            tx("c-del", "2026-06-07T10:00:00", 88_000, "饮食 › 晚餐", deletedAtMs = 123L),
            // Previous month: 2026-05 (20_000 within days 1..10, + 30_000 later = 50_000 full)
            tx("p1", "2026-05-03T12:00:00", 20_000, "饮食 › 午餐"),
            tx("p2", "2026-05-20T18:00:00", 30_000, "交通 › 地铁"),
            // Previous year same month: 2025-06 (25_000 within days 1..10, + 10_000 later)
            tx("y1", "2025-06-04T12:00:00", 25_000, "饮食 › 午餐"),
            tx("y2", "2025-06-25T12:00:00", 10_000, "购物 › 日用"),
        )

        val snap = AnalyticsComparisonModel.build(
            month = YearMonth.of(2026, 6),
            allRows = rows,
            resolveCategory = { it.category.substringBefore(CategoryCatalog.HIERARCHY_SEPARATOR) },
            zone = zone,
            today = LocalDate.of(2026, 6, 10),
        )

        assertTrue(snap.isCurrentMonth)
        assertEquals(10, snap.elapsedDays)
        assertEquals(30_000L, snap.expenseCents)
        assertEquals(500_000L, snap.incomeCents)
        assertEquals(470_000L, snap.netCents)
        assertEquals(2, snap.expenseCount)

        // Same-period MoM: 30_000 vs 20_000 -> +10_000 (+50.0%)
        assertTrue(snap.momSamePeriod.hasBaseline)
        assertTrue(snap.momSamePeriod.isSamePeriodPartial)
        assertEquals(10_000L, snap.momSamePeriod.expenseDeltaCents)
        assertEquals(50.0, snap.momSamePeriod.expenseDeltaPercent!!, 0.01)
        assertEquals(1, snap.momSamePeriod.txCountDelta)

        // Full MoM: 30_000 vs 50_000 -> -20_000 (-40.0%)
        assertEquals(-20_000L, snap.momFull.expenseDeltaCents)
        assertEquals(-40.0, snap.momFull.expenseDeltaPercent!!, 0.01)

        // Same-period YoY: 30_000 vs 25_000 -> +5_000 (+20.0%)
        assertTrue(snap.yoy.hasBaseline)
        assertEquals(5_000L, snap.yoy.expenseDeltaCents)
        assertEquals(20.0, snap.yoy.expenseDeltaPercent!!, 0.01)
    }

    @Test
    fun emptyAndFirstMonthHandleBaselinesWithoutNaN() {
        val rows = listOf(
            tx("first", "2026-03-15T12:00:00", 8_000, "饮食 › 午餐"),
        )
        val snap = AnalyticsComparisonModel.build(
            month = YearMonth.of(2026, 3),
            allRows = rows,
            resolveCategory = { it.category.substringBefore(CategoryCatalog.HIERARCHY_SEPARATOR) },
            zone = zone,
            today = LocalDate.of(2026, 4, 1),
        )
        assertFalse(snap.momSamePeriod.hasBaseline)
        assertNull(snap.momSamePeriod.expenseDeltaPercent)
        assertFalse(snap.yoy.hasBaseline)
        assertNull(snap.yoy.expenseDeltaPercent)
        assertFalse(snap.cumulativePace.hasPreviousData)
        assertNull(snap.cumulativePace.paceDeltaPercent)

        val emptySnap = AnalyticsComparisonModel.build(
            month = YearMonth.of(2026, 1),
            allRows = emptyList(),
            zone = zone,
            today = LocalDate.of(2026, 1, 15),
        )
        assertEquals(0L, emptySnap.expenseCents)
        assertEquals(15, emptySnap.consistency.zeroSpendDays)
        assertEquals(0, emptySnap.consistency.spendDays)
        assertNull(emptySnap.weekdayWeekend.weekendToWeekdayDailyRatio)
        assertTrue(emptySnap.tierDistributions.all { it.count == 0 && it.amountShare == 0f && it.countShare == 0f })
    }

    @Test
    fun sixMonthTrendOrdersChronologicallyAndAveragesActiveMonths() {
        val rows = listOf(
            tx("m1", "2026-01-10T12:00:00", 10_000),
            tx("m3", "2026-03-10T12:00:00", 20_000),
            tx("m6", "2026-06-10T12:00:00", 30_000),
        )
        val snap = AnalyticsComparisonModel.build(
            month = YearMonth.of(2026, 6),
            allRows = rows,
            zone = zone,
            today = LocalDate.of(2026, 6, 30),
        )
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6),
            snap.sixMonthTrend.map { it.month.monthValue },
        )
        assertEquals(listOf(false, false, false, false, false, true), snap.sixMonthTrend.map { it.isSelected })
        // 3 active months: (10_000 + 20_000 + 30_000) / 3 = 20_000
        assertEquals(20_000L, snap.sixMonthAverageExpenseCents)
    }

    @Test
    fun categoryComparisonsTrackRisenFallenNewGoneAndSubCategories() {
        val rows = listOf(
            // Current: 2026-05
            tx("c1", "2026-05-01T08:00:00", 4_000, "饮食 › 早餐"),
            tx("c2", "2026-05-02T12:00:00", 16_000, "饮食 › 午餐"),
            tx("c3", "2026-05-03T15:00:00", 5_000, "交通 › 地铁"),
            tx("c4", "2026-05-04T20:00:00", 12_000, "娱乐 › 电影"),
            // Previous: 2026-04
            tx("p1", "2026-04-01T12:00:00", 10_000, "饮食 › 午餐"),
            tx("p2", "2026-04-02T12:00:00", 15_000, "交通 › 打车"),
            tx("p3", "2026-04-03T12:00:00", 8_000, "医疗 › 药品"),
        )
        val snap = AnalyticsComparisonModel.build(
            month = YearMonth.of(2026, 5),
            allRows = rows,
            resolveCategory = { it.category.substringBefore(CategoryCatalog.HIERARCHY_SEPARATOR) },
            zone = zone,
            today = LocalDate.of(2026, 5, 31),
        )
        val byName = snap.categoryComparisons.associateBy { it.category }

        // 饮食: 20_000 vs 10_000 -> RISEN +10_000 (+100%)
        val food = byName.getValue("饮食")
        assertEquals(AnalyticsComparisonModel.CategoryDeltaStatus.RISEN, food.status)
        assertEquals(10_000L, food.deltaCents)
        assertEquals(100.0, food.deltaPercent!!, 0.01)
        assertEquals(listOf("午餐", "早餐"), food.subCategories.map { it.leafName })
        assertEquals(0.8f, food.subCategories.first().shareOfParent, 0.001f)

        // 交通: 5_000 vs 15_000 -> FALLEN -10_000
        assertEquals(AnalyticsComparisonModel.CategoryDeltaStatus.FALLEN, byName.getValue("交通").status)
        assertEquals(-10_000L, byName.getValue("交通").deltaCents)

        // 娱乐: 12_000 vs 0 -> NEW
        assertEquals(AnalyticsComparisonModel.CategoryDeltaStatus.NEW, byName.getValue("娱乐").status)

        // 医疗: 0 vs 8_000 -> GONE
        assertEquals(AnalyticsComparisonModel.CategoryDeltaStatus.GONE, byName.getValue("医疗").status)

        // Top riser = 娱乐 (+12_000), Top saver = 交通 (-10_000)
        assertEquals("娱乐", snap.topRiser?.category)
        assertEquals("交通", snap.topSaver?.category)
    }

    @Test
    fun weekdayVsWeekendAndTiersAndConsistencyComputeAccurately() {
        // 2026-05-01 is Friday, 02 is Sat, 03 is Sun, 04 Mon, 05 Tue, 06 Wed, 07 Thu
        // Over days 1..7: 5 weekdays, 2 weekend days
        val rows = listOf(
            tx("w1", "2026-05-01T12:00:00", 3_000),   // Fri, small (<50)
            tx("w2", "2026-05-04T19:00:00", 7_000),   // Mon, medium (50..200)
            tx("e1", "2026-05-02T20:00:00", 20_000),  // Sat, medium boundary (=200)
            tx("e2", "2026-05-03T21:00:00", 30_000),  // Sun, large (>200)
        )
        val snap = AnalyticsComparisonModel.build(
            month = YearMonth.of(2026, 5),
            allRows = rows,
            zone = zone,
            today = LocalDate.of(2026, 5, 7),
        )

        // Weekday vs Weekend
        val ww = snap.weekdayWeekend
        assertEquals(5, ww.weekdayCalendarDays)
        assertEquals(2, ww.weekendCalendarDays)
        assertEquals(10_000L, ww.weekdayTotalCents)
        assertEquals(50_000L, ww.weekendTotalCents)
        assertEquals(2_000L, ww.weekdayDailyAvgCents)
        assertEquals(25_000L, ww.weekendDailyAvgCents)
        assertEquals(12.5, ww.weekendToWeekdayDailyRatio!!, 0.01)

        // Tiers: 1 small (3_000), 2 medium (27_000), 1 large (30_000)
        val byTier = snap.tierDistributions.associateBy { it.tier }
        assertEquals(1, byTier.getValue(AnalyticsComparisonModel.SpendingTier.SMALL).count)
        assertEquals(2, byTier.getValue(AnalyticsComparisonModel.SpendingTier.MEDIUM).count)
        assertEquals(1, byTier.getValue(AnalyticsComparisonModel.SpendingTier.LARGE).count)
        assertEquals(0.25f, byTier.getValue(AnalyticsComparisonModel.SpendingTier.LARGE).countShare, 0.001f)
        assertEquals(0.50f, byTier.getValue(AnalyticsComparisonModel.SpendingTier.LARGE).amountShare, 0.001f)

        // Consistency: 4 spend days out of 7 -> 3 zero-spend days; active day amounts: 3k, 7k, 20k, 30k -> median = (7k+20k)/2 = 13.5k
        assertEquals(4, snap.consistency.spendDays)
        assertEquals(3, snap.consistency.zeroSpendDays)
        assertEquals(13_500L, snap.consistency.activeDayMedianCents)
        assertEquals(LocalDate.of(2026, 5, 3) to 30_000L, snap.consistency.highestDay)
        assertEquals("e2", snap.consistency.largestExpense?.id)
    }

    @Test
    fun cumulativePaceTracksDailyRunningTotalsAndForeignCurrencyNotes() {
        val rows = listOf(
            tx("c1", "2026-04-01T10:00:00", 7_200, originalAmount = "10.00", originalCurrency = "USD",
                exchangeRate = "7.20", exchangeRateDate = "2026-04-01", exchangeRateSource = "Frankfurter"),
            tx("c2", "2026-04-03T10:00:00", 2_800),
            tx("p1", "2026-03-02T10:00:00", 5_000),
            tx("p2", "2026-03-10T10:00:00", 20_000),
        )
        val snap = AnalyticsComparisonModel.build(
            month = YearMonth.of(2026, 4),
            allRows = rows,
            zone = zone,
            today = LocalDate.of(2026, 4, 3),
        )
        assertEquals(10_000L, snap.cumulativePace.currentToDateCents)
        assertEquals(5_000L, snap.cumulativePace.previousSameDayCents)
        assertEquals(5_000L, snap.cumulativePace.paceDeltaCents)
        assertEquals(100.0, snap.cumulativePace.paceDeltaPercent!!, 0.01)
        assertEquals(7_200L, snap.cumulativePace.points[0].currentCumulativeCents)
        assertEquals(10_000L, snap.cumulativePace.points[2].currentCumulativeCents)
        assertNull(snap.cumulativePace.points[3].currentCumulativeCents)
        assertEquals(mapOf("USD" to 1), snap.foreignCurrencyCounts)
    }

    @Test
    fun moneyFormattingHandlesNegativesAndThousandSeparatorsCleanly() {
        assertEquals("¥0.00", formatMoney(0L))
        assertEquals("-¥0.50", formatMoney(-50L))
        assertEquals("-¥10,852.17", formatMoney(-1_085_217L))
        assertEquals("¥48,059.61", formatMoney(4_805_961L))
        assertEquals("+¥12.00", formatSignedMoney(1_200L))
        assertEquals("-¥12.00", formatSignedMoney(-1_200L))
        assertEquals("¥0.00", formatSignedMoney(0L))
        assertEquals("¥1.2万", formatCompactMoney(1_200_000L))
    }
}
