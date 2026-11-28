package com.agrilens.field.geo

import com.agrilens.field.model.BoundaryPoint
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Boundary rules, ported from the server (App\Services\FarmBoundary, Farm::calculateAreaFromPolygon)
 * and the web form (farms/_form.blade.php). Keep the three in step.
 */
object BoundaryGeometry {
    const val MIN_POINTS = 3
    const val MIN_AREA_HA = 0.001        // 10 m²: smaller is GPS jitter, not a farm
    const val DUPLICATE_METERS = 2.0     // a new corner this close to an existing one is the same spot

    private const val EARTH_RADIUS_AREA = 6378137.0
    private const val EARTH_RADIUS_DISTANCE = 6371000.0
    private fun rad(deg: Double) = deg * Math.PI / 180

    /** Geodesic polygon area in hectares, rounded to 4 decimals like the server. */
    fun areaHectares(points: List<BoundaryPoint>): Double {
        if (points.size < MIN_POINTS) return 0.0
        var sum = 0.0
        for (i in points.indices) {
            val p1 = points[i]
            val p2 = points[(i + 1) % points.size]
            sum += rad(p2.lng - p1.lng) * (2 + sin(rad(p1.lat)) + sin(rad(p2.lat)))
        }
        val ha = abs(sum * EARTH_RADIUS_AREA * EARTH_RADIUS_AREA / 2) / 10000
        return (ha * 10000).roundToLong() / 10000.0
    }

    fun distanceMeters(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val dLat = rad(bLat - aLat)
        val dLng = rad(bLng - aLng)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(rad(aLat)) * cos(rad(bLat)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * EARTH_RADIUS_DISTANCE * asin(sqrt(h))
    }

    /** Index of an existing corner within [DUPLICATE_METERS] of the given spot, or -1. */
    fun sameSpotIndex(points: List<BoundaryPoint>, lat: Double, lng: Double): Int =
        points.indexOfFirst { distanceMeters(it.lat, it.lng, lat, lng) < DUPLICATE_METERS }

    /** Android "approximate location" snaps to a 1/111° grid (~1 km). */
    fun isApproximateLocation(lat: Double, lng: Double): Boolean {
        val a = lat * 111
        val b = lng * 111 * cos(rad(lat))
        return abs(a - Math.round(a)) < 1e-6 && abs(b - Math.round(b)) < 1e-6
    }

    private fun segmentsIntersect(p1: BoundaryPoint, p2: BoundaryPoint, p3: BoundaryPoint, p4: BoundaryPoint): Boolean {
        val d = (p4.lng - p3.lng) * (p2.lat - p1.lat) - (p4.lat - p3.lat) * (p2.lng - p1.lng)
        if (d == 0.0) return false
        val ua = ((p4.lat - p3.lat) * (p1.lng - p3.lng) - (p4.lng - p3.lng) * (p1.lat - p3.lat)) / d
        val ub = ((p2.lat - p1.lat) * (p1.lng - p3.lng) - (p2.lng - p1.lng) * (p1.lat - p3.lat)) / d
        return ua in 0.0..1.0 && ub in 0.0..1.0
    }

    /** Non-adjacent edges crossing: corners captured out of walking order ("bow-tie"). */
    fun selfIntersects(points: List<BoundaryPoint>): Boolean {
        val n = points.size
        for (i in 0 until n) {
            for (j in i + 2 until n) {
                if (i == 0 && j == n - 1) continue // these two edges share point 0
                if (segmentsIntersect(points[i], points[(i + 1) % n], points[j], points[(j + 1) % n])) return true
            }
        }
        return false
    }

    /** Why this boundary can't be saved, or null when it's fine. Same order and meaning as the web form. */
    fun problem(points: List<BoundaryPoint>): String? {
        if (points.isEmpty()) return null
        val approx = points.indexOfFirst { isApproximateLocation(it.lat, it.lng) }
        if (approx != -1) {
            return "Pt ${approx + 1} is an approximate location (about 1 km), not a GPS reading. Remove it and capture that corner again."
        }
        if (points.size < MIN_POINTS) {
            return "A boundary needs at least $MIN_POINTS corners (${points.size} captured). Walk to the next corner and capture it."
        }
        if (selfIntersects(points)) {
            return "The boundary lines cross each other. Remove corners and capture them in order as you walk around the farm edge."
        }
        if (areaHectares(points) < MIN_AREA_HA) {
            return "The corners are on almost the same spot, so the boundary has no real area. Capture each corner of the farm."
        }
        return null
    }
}
