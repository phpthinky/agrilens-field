package com.agrilens.field.geo

import com.agrilens.field.model.BoundaryPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundaryGeometryTest {
    private fun p(lat: Double, lng: Double) = BoundaryPoint(lat, lng)
    private val square = listOf(p(12.8234, 120.8756), p(12.8243, 120.8756), p(12.8243, 120.8765), p(12.8234, 120.8765))

    // Expected values come from the server (Farm::calculateAreaFromPolygon) for the same points.
    @Test fun areaMatchesServer() {
        assertEquals(0.9787, BoundaryGeometry.areaHectares(square), 0.0)
        assertEquals(0.4894, BoundaryGeometry.areaHectares(square.take(3)), 0.0)
        assertEquals(0.0, BoundaryGeometry.areaHectares(square.take(2)), 0.0)
    }

    @Test fun validSquareHasNoProblem() = assertNull(BoundaryGeometry.problem(square))

    @Test fun bowTieDetected() {
        val bow = listOf(square[0], square[2], square[1], square[3])
        assertTrue(BoundaryGeometry.selfIntersects(bow))
        assertTrue(BoundaryGeometry.problem(bow)!!.contains("cross each other"))
        assertFalse(BoundaryGeometry.selfIntersects(square))
    }

    @Test fun tooFewAndTooSmall() {
        assertTrue(BoundaryGeometry.problem(square.take(2))!!.contains("at least 3"))
        val jitter = listOf(p(12.8405235, 120.7676447), p(12.8405152, 120.7676157), p(12.8405207, 120.7676205)) // farm 7
        assertTrue(BoundaryGeometry.problem(jitter)!!.contains("same spot"))
    }

    @Test fun approximateLocationFromTheField() {
        assertTrue(BoundaryGeometry.isApproximateLocation(12.882882882882884, 120.78824804751419)) // farm 13
        assertFalse(BoundaryGeometry.isApproximateLocation(12.8234, 120.8756))
        val withApprox = listOf(p(12.882882882882884, 120.78824804751419)) + square.drop(1)
        assertTrue(BoundaryGeometry.problem(withApprox)!!.startsWith("Pt 1 is an approximate location"))
    }

    @Test fun sameSpot() {
        assertEquals(0, BoundaryGeometry.sameSpotIndex(square, 12.82341, 120.87561)) // ~1.6 m from Pt 1
        assertEquals(-1, BoundaryGeometry.sameSpotIndex(square, 12.8238, 120.8760))
    }

    @Test fun distance() = assertEquals(100.1, BoundaryGeometry.distanceMeters(12.8234, 120.8756, 12.8243, 120.8756), 0.1)
}
