package com.hulk.manualledger

import com.hulk.manualledger.LedgerBrowsing.CategoryFrequency

/** All daily views use the monthly legend's frequency ordering, including ties. */
internal fun cityCategories(floors: List<CityFloor>): List<CategoryFrequency> =
    floors.groupBy { it.category }.map { (name, records) ->
        CategoryFrequency(name, records.size, records.sumOf { it.amountCents })
    }.sortedWith(compareByDescending<CategoryFrequency> { it.count }.thenBy { it.name })
