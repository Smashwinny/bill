package com.hulk.manualledger

import kotlin.math.abs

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
