package com.agrilens.field.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PointAveragerTest {
    @Test fun rejectsWeakReadings() {
        val a = PointAverager()
        assertFalse(a.add(PointAverager.Fix(12.0, 120.0, 150.0))) // network-grade fix
        assertFalse(a.add(PointAverager.Fix(12.0, 120.0, 0.0)))
        assertNull(a.result())
    }

    @Test fun completesAfterTargetSamples() {
        val a = PointAverager()
        repeat(4) { a.add(PointAverager.Fix(12.0, 120.0, 5.0)) }
        assertFalse(a.isComplete)
        a.add(PointAverager.Fix(12.0, 120.0, 5.0))
        assertTrue(a.isComplete)
        assertEquals(5, a.result()!!.samples)
    }

    @Test fun weightsByAccuracy() {
        val a = PointAverager()
        a.add(PointAverager.Fix(12.00000, 120.0, 2.0))  // weight 1/4
        a.add(PointAverager.Fix(12.00010, 120.0, 20.0)) // weight 1/400, barely moves the mean
        val r = a.result()!!
        assertEquals(12.00000099, r.lat, 1e-7)
        assertEquals(11.0, r.accuracy, 1e-9) // reported as the plain average, not shrunk
    }
}
