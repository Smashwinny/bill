package com.hulk.manualledger

import org.junit.Assert.assertEquals
import org.junit.Test

class StreetPickGateTest {
    private val gate = StreetPickGate()
    private var selected = 1

    private fun tap(day: Int): () -> Unit {
        val ticket = gate.begin()
        return { if (gate.isCurrent(ticket)) selected = day }
    }

    @Test fun navigationRejectsEarlierTapWithoutBlockingNextTap() {
        val delayed = tap(12)
        gate.invalidate()
        selected = 2
        delayed()
        assertEquals(2, selected)
        tap(5).invoke()
        assertEquals(5, selected)
    }

    @Test fun newestTapWinsEvenIfDeliveredFirst() {
        val delayed = tap(12)
        tap(8).invoke()
        delayed()
        assertEquals(8, selected)
    }
}
