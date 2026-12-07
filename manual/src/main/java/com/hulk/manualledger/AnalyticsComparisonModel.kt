package com.hulk.manualledger

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/**
 * Pure multi-dimensional comparison analytics model for the ledger.
 * All monetary outputs are normalized to CNY cents via [effectiveCnyCents].
 */
object AnalyticsComparisonModel {

    const val SMALL_TIER_MAX_CENTS: Long = 5_000L   // < ¥50
    const val MEDIUM_TIER_MAX_CENTS: Long = 20_000L // ¥50 – ¥200

    enum class CategoryDeltaStatus { NEW, GONE, RISEN, FALLEN, FLAT }

    enum class SpendingTier(val label: String, val rangeLabel: String) {
        SMALL("小额", "< ¥50"),
        MEDIUM("中额", "¥50–200"),
        LARGE("大额", "> ¥200"),
    }

    data class PeriodDelta(
        val baselineMonth: YearMonth,
        val hasBaseline: Boolean,
        val currentExpenseCents: Long,
        val baselineExpenseCents: Long,
        val expenseDeltaCents: Long,
        val expenseDeltaPercent: Double?,
        val currentIncomeCents: Long,
        val baselineIncomeCents: Long,
        val incomeDeltaCents: Long,
        val currentTxCount: Int,
        val baselineTxCount: Int,
        val txCountDelta: Int,
        val currentDailyAvgCents: Long,
        val baselineDailyAvgCents: Long,
        val dailyAvgDeltaCents: Long,
        val dailyAvgDeltaPercent: Double?,
        val isSamePeriodPartial: Boolean,
        val comparedDays: Int,
    )

    data class MonthTrendPoint(
        val month: YearMonth,
        val expenseCents: Long,
        val incomeCents: Long,
        val netCents: Long,
        val txCount: Int,
        val isSelected: Boolean,
    )

    data class SubCategoryAmount(
        val fullPath: String,
        val leafName: String,
        val amountCents: Long,
        val count: Int,
        val shareOfParent: Float,
    )

    data class CategoryComparison(
        val category: String,
        val currentCents: Long,
        val previousCents: Long,
        val deltaCents: Long,
        val deltaPercent: Double?,
        val currentCount: Int,
        val previousCount: Int,
        val currentShare: Float,
        val status: CategoryDeltaStatus,
        val subCategories: List<SubCategoryAmount>,
    )

    data class CumulativePacePoint(
        val dayOfMonth: Int,
        val currentCumulativeCents: Long?,
        val previousCumulativeCents: Long?,
    )

    data class CumulativePace(
        val currentMonth: YearMonth,
        val previousMonth: YearMonth,
        val elapsedDays: Int,
        val currentToDateCents: Long,
        val previousSameDayCents: Long,
        val hasPreviousData: Boolean,
        val paceDeltaCents: Long,
        val paceDeltaPercent: Double?,
        val points: List<CumulativePacePoint>,
    )

    data class WeekdayWeekendComparison(
        val weekdayTotalCents: Long,
        val weekendTotalCents: Long,
        val weekdayTxCount: Int,
        val weekendTxCount: Int,
        val weekdayCalendarDays: Int,
        val weekendCalendarDays: Int,
        val weekdayDailyAvgCents: Long,
        val weekendDailyAvgCents: Long,
        val weekdayAvgTicketCents: Long,
        val weekendAvgTicketCents: Long,
        val weekendSharePercent: Int,
        val weekendToWeekdayDailyRatio: Double?,
    )

    data class TierDistribution(
        val tier: SpendingTier,
        val count: Int,
        val countShare: Float,
        val amountCents: Long,
        val amountShare: Float,
        val previousAmountShare: Float?,
    )

    data class ConsistencyMetrics(
        val elapsedDays: Int,
        val spendDays: Int,
        val zeroSpendDays: Int,
        val activeRecordDays: Int,
        val dailyAvgCents: Long,
        val activeDayAvgCents: Long,
        val activeDayMedianCents: Long,
        val highestDay: Pair<LocalDate, Long>?,
        val largestExpense: ManualTransactionEntity?,
        val peakTime: LedgerInsights.TimePeak?,
    )

    data class Snapshot(
        val month: YearMonth,
        val isCurrentMonth: Boolean,
        val elapsedDays: Int,
        val totalDaysInMonth: Int,
        val expenseCents: Long,
        val incomeCents: Long,
        val netCents: Long,
        val expenseCount: Int,
        val incomeCount: Int,
        val projectedExpenseCents: Long,
        val momFull: PeriodDelta,
        val momSamePeriod: PeriodDelta,
        val yoy: PeriodDelta,
        val sixMonthTrend: List<MonthTrendPoint>,
        val sixMonthAverageExpenseCents: Long,
        val categoryComparisons: List<CategoryComparison>,
        val topRiser: CategoryComparison?,
        val topSaver: CategoryComparison?,
        val cumulativePace: CumulativePace,
        val weekdayWeekend: WeekdayWeekendComparison,
        val tierDistributions: List<TierDistribution>,
        val consistency: ConsistencyMetrics,
        val dailySpending: List<LedgerInsights.DailySpend>,
        val foreignCurrencyCounts: Map<String, Int>,
    )

    internal fun effectiveCnyCents(row: ManualTransactionEntity): Long {
        if (row.currency == "CNY") return row.amountCents
        val quote = row.savedQuote()
        if (quote != null) {
            val raw = row.originalAmount ?: AmountExpression.format(row.amountCents)
            val converted = runCatching { CurrencyAmounts.convert(raw, row.currency, quote).cnyCents }.getOrNull()
            if (converted != null) return converted
        }
        return row.amountCents
    }

    internal fun percentDelta(current: Long, baseline: Long): Double? {
        if (baseline <= 0L) return null
        return BigDecimal.valueOf(current - baseline)
            .multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(baseline), 1, RoundingMode.HALF_UP)
            .toDouble()
    }

    internal fun medianOf(values: List<Long>): Long {
        if (values.isEmpty()) return 0L
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2L
    }

    internal fun classifyTier(amountCents: Long): SpendingTier = when {
        amountCents < SMALL_TIER_MAX_CENTS -> SpendingTier.SMALL
        amountCents <= MEDIUM_TIER_MAX_CENTS -> SpendingTier.MEDIUM
        else -> SpendingTier.LARGE
    }

    fun build(
        month: YearMonth,
        allRows: List<ManualTransactionEntity>,
        categoryNodes: List<LedgerCategoryEntity> = emptyList(),
        resolveCategory: (ManualTransactionEntity) -> String = { CategoryTree.rootName(it, categoryNodes) },
        zone: ZoneId = ZoneId.systemDefault(),
        today: LocalDate = LocalDate.now(zone),
    ): Snapshot {
        val activeRows = allRows.filter { it.deletedAtMs == null }
        val datedRows = activeRows.map { row ->
            row to Instant.ofEpochMilli(row.occurredAtMs).atZone(zone).toLocalDate()
        }
        val rowsByMonth = datedRows.groupBy { YearMonth.from(it.second) }

        val currentMonthRows = rowsByMonth[month].orEmpty()
        val prevMonth = month.minusMonths(1)
        val prevMonthRows = rowsByMonth[prevMonth].orEmpty()
        val prevYearMonth = month.minusYears(1)
        val prevYearRows = rowsByMonth[prevYearMonth].orEmpty()

        val todayYm = YearMonth.from(today)
        val isCurrentMonth = month == todayYm
        val totalDays = month.lengthOfMonth()
        val elapsedDays = when {
            isCurrentMonth -> today.dayOfMonth.coerceIn(1, totalDays)
            month.isBefore(todayYm) -> totalDays
            else -> 0
        }
        val effectiveElapsed = elapsedDays.coerceAtLeast(1)

        val currentExpenses = currentMonthRows.filter { it.first.type == ManualTransactionType.EXPENSE }
        val currentIncomes = currentMonthRows.filter { it.first.type == ManualTransactionType.INCOME }
        val expenseCents = currentExpenses.sumOf { effectiveCnyCents(it.first) }
        val incomeCents = currentIncomes.sumOf { effectiveCnyCents(it.first) }
        val netCents = incomeCents - expenseCents

        val projectedExpenseCents = if (isCurrentMonth && elapsedDays > 0) {
            LedgerInsights.projectedExpense(expenseCents, elapsedDays, totalDays)
        } else {
            expenseCents
        }

        // MoM full month comparison
        val momFull = buildPeriodDelta(
            baselineMonth = prevMonth,
            currentRows = currentMonthRows,
            baselineRows = prevMonthRows,
            currentDivisorDays = effectiveElapsed,
            baselineDivisorDays = prevMonth.lengthOfMonth(),
            isSamePeriodPartial = false,
            comparedDays = elapsedDays,
        )

        // MoM same-period comparison (days 1..elapsedDays vs days 1..min(elapsedDays, prevLen))
        val prevSameDayLimit = elapsedDays.coerceAtMost(prevMonth.lengthOfMonth())
        val isPartialSamePeriod = isCurrentMonth && elapsedDays < totalDays
        val momSamePeriod = if (isPartialSamePeriod) {
            buildPeriodDelta(
                baselineMonth = prevMonth,
                currentRows = currentMonthRows.filter { it.second.dayOfMonth <= elapsedDays },
                baselineRows = prevMonthRows.filter { it.second.dayOfMonth <= prevSameDayLimit },
                currentDivisorDays = effectiveElapsed,
                baselineDivisorDays = prevSameDayLimit.coerceAtLeast(1),
                isSamePeriodPartial = true,
                comparedDays = elapsedDays,
            )
        } else {
            momFull
        }

        // YoY comparison (same period if current partial month, else full month)
        val yoyDayLimit = elapsedDays.coerceAtMost(prevYearMonth.lengthOfMonth())
        val yoy = if (isPartialSamePeriod) {
            buildPeriodDelta(
                baselineMonth = prevYearMonth,
                currentRows = currentMonthRows.filter { it.second.dayOfMonth <= elapsedDays },
                baselineRows = prevYearRows.filter { it.second.dayOfMonth <= yoyDayLimit },
                currentDivisorDays = effectiveElapsed,
                baselineDivisorDays = yoyDayLimit.coerceAtLeast(1),
                isSamePeriodPartial = true,
                comparedDays = elapsedDays,
            )
        } else {
            buildPeriodDelta(
                baselineMonth = prevYearMonth,
                currentRows = currentMonthRows,
                baselineRows = prevYearRows,
                currentDivisorDays = effectiveElapsed,
                baselineDivisorDays = prevYearMonth.lengthOfMonth(),
                isSamePeriodPartial = false,
                comparedDays = elapsedDays,
            )
        }

        // 6-month trend
        val sixMonthTrend = (5 downTo 0).map { offset ->
            val ym = month.minusMonths(offset.toLong())
            val mRows = rowsByMonth[ym].orEmpty()
            val mExp = mRows.filter { it.first.type == ManualTransactionType.EXPENSE }.sumOf { effectiveCnyCents(it.first) }
            val mInc = mRows.filter { it.first.type == ManualTransactionType.INCOME }.sumOf { effectiveCnyCents(it.first) }
            MonthTrendPoint(
                month = ym,
                expenseCents = mExp,
                incomeCents = mInc,
                netCents = mInc - mExp,
                txCount = mRows.count { it.first.type == ManualTransactionType.EXPENSE },
                isSelected = ym == month,
            )
        }
        val nonZeroTrendMonths = sixMonthTrend.filter { it.expenseCents > 0 }
        val sixMonthAverageExpenseCents = if (nonZeroTrendMonths.isEmpty()) 0L
        else nonZeroTrendMonths.sumOf { it.expenseCents } / nonZeroTrendMonths.size

        // Category comparison (current vs previous month)
        val prevExpenses = prevMonthRows.filter { it.first.type == ManualTransactionType.EXPENSE }
        val categoryComparisons = buildCategoryComparisons(
            currentExpenses = currentExpenses.map { it.first },
            prevExpenses = prevExpenses.map { it.first },
            totalCurrentExpenseCents = expenseCents,
            categoryNodes = categoryNodes,
            resolveCategory = resolveCategory,
        )
        val topRiser = categoryComparisons
            .filter { it.deltaCents > 0 && (it.status == CategoryDeltaStatus.RISEN || it.status == CategoryDeltaStatus.NEW) }
            .maxByOrNull { it.deltaCents }
        val topSaver = categoryComparisons
            .filter { it.deltaCents < 0 }
            .minByOrNull { it.deltaCents }

        // Cumulative pace curve (current month vs previous month)
        val cumulativePace = buildCumulativePace(
            month = month,
            prevMonth = prevMonth,
            currentExpenses = currentExpenses,
            prevExpenses = prevExpenses,
            elapsedDays = elapsedDays,
        )

        // Weekday vs Weekend comparison
        val weekdayWeekend = buildWeekdayWeekend(
            month = month,
            elapsedDays = elapsedDays,
            currentExpenses = currentExpenses,
        )

        // Spending tiers (ticket size distribution)
        val tierDistributions = buildTierDistributions(
            currentExpenses = currentExpenses.map { it.first },
            prevExpenses = prevExpenses.map { it.first },
        )

        // Consistency & peak metrics
        val consistency = buildConsistency(
            currentMonthRows = currentMonthRows,
            currentExpenses = currentExpenses,
            elapsedDays = elapsedDays,
            expenseCents = expenseCents,
            zone = zone,
        )

        // Daily spending (reusing effectiveCnyCents)
        val dailyTotals = currentExpenses.groupBy { it.second.dayOfMonth }
            .mapValues { (_, list) -> list.sumOf { effectiveCnyCents(it.first) } }
        val dailySpending = (1..totalDays).map { day ->
            LedgerInsights.DailySpend(day, dailyTotals[day] ?: 0L)
        }

        // Foreign currency counts
        val foreignCurrencyCounts = currentExpenses
            .mapNotNull { it.first.originalCurrency?.takeIf { c -> c != "CNY" } }
            .groupingBy { it }
            .eachCount()

        return Snapshot(
            month = month,
            isCurrentMonth = isCurrentMonth,
            elapsedDays = elapsedDays,
            totalDaysInMonth = totalDays,
            expenseCents = expenseCents,
            incomeCents = incomeCents,
            netCents = netCents,
            expenseCount = currentExpenses.size,
            incomeCount = currentIncomes.size,
            projectedExpenseCents = projectedExpenseCents,
            momFull = momFull,
            momSamePeriod = momSamePeriod,
            yoy = yoy,
            sixMonthTrend = sixMonthTrend,
            sixMonthAverageExpenseCents = sixMonthAverageExpenseCents,
            categoryComparisons = categoryComparisons,
            topRiser = topRiser,
            topSaver = topSaver,
            cumulativePace = cumulativePace,
            weekdayWeekend = weekdayWeekend,
            tierDistributions = tierDistributions,
            consistency = consistency,
            dailySpending = dailySpending,
            foreignCurrencyCounts = foreignCurrencyCounts,
        )
    }

    private fun buildPeriodDelta(
        baselineMonth: YearMonth,
        currentRows: List<Pair<ManualTransactionEntity, LocalDate>>,
        baselineRows: List<Pair<ManualTransactionEntity, LocalDate>>,
        currentDivisorDays: Int,
        baselineDivisorDays: Int,
        isSamePeriodPartial: Boolean,
        comparedDays: Int,
    ): PeriodDelta {
        val curExpRows = currentRows.filter { it.first.type == ManualTransactionType.EXPENSE }
        val baseExpRows = baselineRows.filter { it.first.type == ManualTransactionType.EXPENSE }
        val curExp = curExpRows.sumOf { effectiveCnyCents(it.first) }
        val baseExp = baseExpRows.sumOf { effectiveCnyCents(it.first) }
        val curInc = currentRows.filter { it.first.type == ManualTransactionType.INCOME }.sumOf { effectiveCnyCents(it.first) }
        val baseInc = baselineRows.filter { it.first.type == ManualTransactionType.INCOME }.sumOf { effectiveCnyCents(it.first) }

        val curDaily = curExp / currentDivisorDays.coerceAtLeast(1)
        val baseDaily = baseExp / baselineDivisorDays.coerceAtLeast(1)
        val hasBaseline = baseExpRows.isNotEmpty() || baseInc > 0L

        return PeriodDelta(
            baselineMonth = baselineMonth,
            hasBaseline = hasBaseline,
            currentExpenseCents = curExp,
            baselineExpenseCents = baseExp,
            expenseDeltaCents = curExp - baseExp,
            expenseDeltaPercent = percentDelta(curExp, baseExp),
            currentIncomeCents = curInc,
            baselineIncomeCents = baseInc,
            incomeDeltaCents = curInc - baseInc,
            currentTxCount = curExpRows.size,
            baselineTxCount = baseExpRows.size,
            txCountDelta = curExpRows.size - baseExpRows.size,
            currentDailyAvgCents = curDaily,
            baselineDailyAvgCents = baseDaily,
            dailyAvgDeltaCents = curDaily - baseDaily,
            dailyAvgDeltaPercent = percentDelta(curDaily, baseDaily),
            isSamePeriodPartial = isSamePeriodPartial,
            comparedDays = comparedDays,
        )
    }

    private fun buildCategoryComparisons(
        currentExpenses: List<ManualTransactionEntity>,
        prevExpenses: List<ManualTransactionEntity>,
        totalCurrentExpenseCents: Long,
        categoryNodes: List<LedgerCategoryEntity>,
        resolveCategory: (ManualTransactionEntity) -> String,
    ): List<CategoryComparison> {
        val curByRoot = currentExpenses.groupBy(resolveCategory)
        val prevByRoot = prevExpenses.groupBy(resolveCategory)
        val allNames = (curByRoot.keys + prevByRoot.keys).toSet()

        return allNames.map { rootName ->
            val curList = curByRoot[rootName].orEmpty()
            val prevList = prevByRoot[rootName].orEmpty()
            val curSum = curList.sumOf { effectiveCnyCents(it) }
            val prevSum = prevList.sumOf { effectiveCnyCents(it) }
            val delta = curSum - prevSum
            val status = when {
                prevSum == 0L && curSum > 0L -> CategoryDeltaStatus.NEW
                curSum == 0L && prevSum > 0L -> CategoryDeltaStatus.GONE
                delta > 0L -> CategoryDeltaStatus.RISEN
                delta < 0L -> CategoryDeltaStatus.FALLEN
                else -> CategoryDeltaStatus.FLAT
            }
            val subCategories = curList.groupBy { row ->
                if (categoryNodes.isNotEmpty() && row.categoryId != null) {
                    CategoryTree.path(row.categoryId, categoryNodes)
                } else {
                    row.category
                }
            }.map { (path, subRows) ->
                val subSum = subRows.sumOf { effectiveCnyCents(it) }
                val leaf = path.substringAfterLast(CategoryCatalog.HIERARCHY_SEPARATOR, path)
                SubCategoryAmount(
                    fullPath = path,
                    leafName = leaf,
                    amountCents = subSum,
                    count = subRows.size,
                    shareOfParent = if (curSum > 0L) subSum.toFloat() / curSum else 0f,
                )
            }.sortedByDescending { it.amountCents }

            CategoryComparison(
                category = rootName,
                currentCents = curSum,
                previousCents = prevSum,
                deltaCents = delta,
                deltaPercent = percentDelta(curSum, prevSum),
                currentCount = curList.size,
                previousCount = prevList.size,
                currentShare = if (totalCurrentExpenseCents > 0L) curSum.toFloat() / totalCurrentExpenseCents else 0f,
                status = status,
                subCategories = subCategories,
            )
        }.sortedWith(
            compareByDescending<CategoryComparison> { it.currentCents }
                .thenByDescending { abs(it.deltaCents) }
                .thenBy { it.category },
        )
    }

    private fun buildCumulativePace(
        month: YearMonth,
        prevMonth: YearMonth,
        currentExpenses: List<Pair<ManualTransactionEntity, LocalDate>>,
        prevExpenses: List<Pair<ManualTransactionEntity, LocalDate>>,
        elapsedDays: Int,
    ): CumulativePace {
        val curByDay = currentExpenses.groupBy { it.second.dayOfMonth }
            .mapValues { (_, list) -> list.sumOf { effectiveCnyCents(it.first) } }
        val prevByDay = prevExpenses.groupBy { it.second.dayOfMonth }
            .mapValues { (_, list) -> list.sumOf { effectiveCnyCents(it.first) } }

        val maxDays = maxOf(month.lengthOfMonth(), prevMonth.lengthOfMonth())
        var curRunning = 0L
        var prevRunning = 0L
        var curAtElapsed = 0L
        var prevAtElapsed = 0L
        val prevSameDay = elapsedDays.coerceAtMost(prevMonth.lengthOfMonth())

        val points = (1..maxDays).map { day ->
            val curVal = if (day <= elapsedDays && day <= month.lengthOfMonth()) {
                curRunning += curByDay[day] ?: 0L
                if (day == elapsedDays) curAtElapsed = curRunning
                curRunning
            } else {
                null
            }
            val prevVal = if (day <= prevMonth.lengthOfMonth()) {
                prevRunning += prevByDay[day] ?: 0L
                if (day == prevSameDay) prevAtElapsed = prevRunning
                prevRunning
            } else {
                null
            }
            CumulativePacePoint(day, curVal, prevVal)
        }

        val hasPrev = prevExpenses.isNotEmpty()
        return CumulativePace(
            currentMonth = month,
            previousMonth = prevMonth,
            elapsedDays = elapsedDays,
            currentToDateCents = curAtElapsed,
            previousSameDayCents = if (elapsedDays == 0) 0L else prevAtElapsed,
            hasPreviousData = hasPrev,
            paceDeltaCents = curAtElapsed - (if (elapsedDays == 0) 0L else prevAtElapsed),
            paceDeltaPercent = if (hasPrev && elapsedDays > 0) percentDelta(curAtElapsed, prevAtElapsed) else null,
            points = points,
        )
    }

    private fun buildWeekdayWeekend(
        month: YearMonth,
        elapsedDays: Int,
        currentExpenses: List<Pair<ManualTransactionEntity, LocalDate>>,
    ): WeekdayWeekendComparison {
        var weekdayCalendarDays = 0
        var weekendCalendarDays = 0
        for (day in 1..elapsedDays.coerceAtMost(month.lengthOfMonth())) {
            val dow = month.atDay(day).dayOfWeek
            if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) weekendCalendarDays++
            else weekdayCalendarDays++
        }

        val (weekendList, weekdayList) = currentExpenses.partition {
            it.second.dayOfWeek == DayOfWeek.SATURDAY || it.second.dayOfWeek == DayOfWeek.SUNDAY
        }
        val weekdayTotal = weekdayList.sumOf { effectiveCnyCents(it.first) }
        val weekendTotal = weekendList.sumOf { effectiveCnyCents(it.first) }
        val total = weekdayTotal + weekendTotal

        val weekdayDaily = if (weekdayCalendarDays > 0) weekdayTotal / weekdayCalendarDays else 0L
        val weekendDaily = if (weekendCalendarDays > 0) weekendTotal / weekendCalendarDays else 0L
        val weekdayTicket = if (weekdayList.isNotEmpty()) weekdayTotal / weekdayList.size else 0L
        val weekendTicket = if (weekendList.isNotEmpty()) weekendTotal / weekendList.size else 0L
        val weekendShare = if (total > 0L) ((weekendTotal * 100L) / total).toInt() else 0
        val ratio = if (weekdayDaily > 0L && weekendDaily > 0L) {
            BigDecimal.valueOf(weekendDaily)
                .divide(BigDecimal.valueOf(weekdayDaily), 2, RoundingMode.HALF_UP)
                .toDouble()
        } else {
            null
        }

        return WeekdayWeekendComparison(
            weekdayTotalCents = weekdayTotal,
            weekendTotalCents = weekendTotal,
            weekdayTxCount = weekdayList.size,
            weekendTxCount = weekendList.size,
            weekdayCalendarDays = weekdayCalendarDays,
            weekendCalendarDays = weekendCalendarDays,
            weekdayDailyAvgCents = weekdayDaily,
            weekendDailyAvgCents = weekendDaily,
            weekdayAvgTicketCents = weekdayTicket,
            weekendAvgTicketCents = weekendTicket,
            weekendSharePercent = weekendShare,
            weekendToWeekdayDailyRatio = ratio,
        )
    }

    private fun buildTierDistributions(
        currentExpenses: List<ManualTransactionEntity>,
        prevExpenses: List<ManualTransactionEntity>,
    ): List<TierDistribution> {
        val curTotalCount = currentExpenses.size
        val curTotalAmount = currentExpenses.sumOf { effectiveCnyCents(it) }
        val prevTotalAmount = prevExpenses.sumOf { effectiveCnyCents(it) }

        val curByTier = currentExpenses.groupBy { classifyTier(effectiveCnyCents(it)) }
        val prevByTier = prevExpenses.groupBy { classifyTier(effectiveCnyCents(it)) }

        return SpendingTier.entries.map { tier ->
            val curList = curByTier[tier].orEmpty()
            val curAmt = curList.sumOf { effectiveCnyCents(it) }
            val prevAmt = prevByTier[tier].orEmpty().sumOf { effectiveCnyCents(it) }
            TierDistribution(
                tier = tier,
                count = curList.size,
                countShare = if (curTotalCount > 0) curList.size.toFloat() / curTotalCount else 0f,
                amountCents = curAmt,
                amountShare = if (curTotalAmount > 0L) curAmt.toFloat() / curTotalAmount else 0f,
                previousAmountShare = if (prevTotalAmount > 0L) prevAmt.toFloat() / prevTotalAmount else null,
            )
        }
    }

    private fun buildConsistency(
        currentMonthRows: List<Pair<ManualTransactionEntity, LocalDate>>,
        currentExpenses: List<Pair<ManualTransactionEntity, LocalDate>>,
        elapsedDays: Int,
        expenseCents: Long,
        zone: ZoneId,
    ): ConsistencyMetrics {
        val activeRecordDays = currentMonthRows.map { it.second }.distinct().size
        val byDay = currentExpenses.groupBy { it.second }
            .mapValues { (_, list) -> list.sumOf { effectiveCnyCents(it.first) } }
        val spendDays = byDay.count { it.value > 0L }
        val zeroSpendDays = (elapsedDays - spendDays).coerceAtLeast(0)
        val dailyAvg = if (elapsedDays > 0) expenseCents / elapsedDays else 0L
        val activeDayAmounts = byDay.values.filter { it > 0L }
        val activeDayAvg = if (activeDayAmounts.isNotEmpty()) activeDayAmounts.sum() / activeDayAmounts.size else 0L
        val activeDayMedian = medianOf(activeDayAmounts)
        val highestDay = byDay.maxByOrNull { it.value }?.let { it.key to it.value }
        val largestExpense = currentExpenses.maxByOrNull { effectiveCnyCents(it.first) }?.first
        val peakTime = LedgerInsights.peakTime(currentExpenses.map { it.first }, zone)

        return ConsistencyMetrics(
            elapsedDays = elapsedDays,
            spendDays = spendDays,
            zeroSpendDays = zeroSpendDays,
            activeRecordDays = activeRecordDays,
            dailyAvgCents = dailyAvg,
            activeDayAvgCents = activeDayAvg,
            activeDayMedianCents = activeDayMedian,
            highestDay = highestDay,
            largestExpense = largestExpense,
            peakTime = peakTime,
        )
    }
}
