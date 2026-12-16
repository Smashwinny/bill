package com.hulk.manualledger

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** An explicit selection, including an empty date, survives late ledger updates. */
internal fun citySelectionDay(
    month: YearMonth, days: Map<Int, List<CityFloor>>, chosen: Int?, today: LocalDate,
): Int {
    if (chosen != null && month.isValidDay(chosen)) return chosen
    if (YearMonth.from(today) == month) return today.dayOfMonth
    return days.entries.filter { month.isValidDay(it.key) && it.value.isNotEmpty() }
        .maxOfOrNull { it.key } ?: 1
}

/** Empty dates only. Prefer the earlier expense when both are equally close. */
internal fun nearestExpenseDay(days: Map<Int, List<CityFloor>>, selected: Int): Int? {
    if (!days[selected].isNullOrEmpty()) return null
    return days.keys.asSequence()
        .filter { !days[it].isNullOrEmpty() }
        .minWithOrNull(compareBy<Int> { abs(it - selected) }.thenBy { it })
}

/** Use the monthly scale even for a single day's details, including subpixel floors. */
internal fun streetTransaction(
    day: Int, records: List<CityFloor>, maximumDailyCents: Double, transactionId: String,
): StreetHit? = CityCalendarModel.layers(records, maximumDailyCents)
    .firstOrNull { it.floor.transactionId == transactionId }
    ?.let { StreetHit(day, it) }
