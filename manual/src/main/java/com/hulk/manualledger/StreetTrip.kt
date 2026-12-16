package com.hulk.manualledger

import java.time.YearMonth

/** A temporary detour must never consume the clock of a paused tour. */
internal class StreetTrip(
    month: YearMonth,
    val origin: StreetCamera,
    val destination: StreetCamera,
    val targetDay: Int?,
) {
    val clock = StreetPlayback(StreetJourney(month, origin, destination))
}
