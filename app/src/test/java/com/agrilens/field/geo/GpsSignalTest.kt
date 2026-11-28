package com.agrilens.field.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsSignalTest {
    @Test fun countsOnlyUsableSignals() =
        assertEquals(3, GpsSignal.strongCount(floatArrayOf(12f, 18f, 25f, 31f, 40f, 24.9f)))

    @Test fun fieldReport29VisibleNoneStrong() {
        // What the tester saw: 0 used / 29 visible. With faint signals the advice is to move to open sky.
        val advice = GpsSignal.waitingAdvice(visible = 29, strong = 2, waitingMs = 95_000)
        assertTrue(advice, advice.startsWith("Signals too weak to lock (2 of 4 strong needed, 1:35 min)"))
    }

    @Test fun enoughSignalStillLocking() =
        assertTrue(GpsSignal.waitingAdvice(29, 8, 40_000).startsWith("Locking on… 40s so far"))

    @Test fun noSatellites() =
        assertTrue(GpsSignal.waitingAdvice(0, 0, 5_000).contains("does not work indoors"))

    @Test fun line() =
        assertEquals("Satellites: 0 used · 1 strong signal · 29 visible", GpsSignal.satellitesLine(0, 29, 1))
}
