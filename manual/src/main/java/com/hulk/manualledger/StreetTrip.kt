package com.hulk.manualledger

import java.time.YearMonth

/** A temporary detour must never consume the clock of a paused tour. */
internal class StreetTrip(
    month: YearMonth,
    val origin: StreetCamera,
    val destination: StreetCamera,
    val targetDay: Int?,
) {
    private val path = StreetJourney(month, origin, destination)
    val points get() = path.points
    val clock = StreetPlayback(path)
}
