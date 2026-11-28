package com.agrilens.field.geo

/**
 * Averages several GPS readings taken while the technician stands on a corner. A single phone
 * reading can be 5–15 m off; a weighted mean of a few (weight 1/accuracy²) is steadier.
 */
class PointAverager(
    private val maxAccuracyMeters: Double = MAX_ACCURACY_METERS,
    private val targetSamples: Int = TARGET_SAMPLES,
) {
    data class Fix(val lat: Double, val lng: Double, val accuracy: Double)
    data class Result(val lat: Double, val lng: Double, val accuracy: Double, val samples: Int)

    private val accepted = mutableListOf<Fix>()

    val count: Int get() = accepted.size
    val isComplete: Boolean get() = accepted.size >= targetSamples

    /** Adds a reading; returns false when it's too inaccurate to use. */
    fun add(fix: Fix): Boolean {
        if (fix.accuracy <= 0 || fix.accuracy > maxAccuracyMeters) return false
        accepted += fix
        return true
    }

    /** Weighted mean of the accepted readings; accuracy reported is their average (honest, not shrunk). */
    fun result(): Result? {
        if (accepted.isEmpty()) return null
        var wSum = 0.0
        var lat = 0.0
        var lng = 0.0
        for (f in accepted) {
            val w = 1.0 / (f.accuracy * f.accuracy)
            wSum += w
            lat += f.lat * w
            lng += f.lng * w
        }
        return Result(lat / wSum, lng / wSum, accepted.map { it.accuracy }.average(), accepted.size)
    }

    companion object {
        const val MAX_ACCURACY_METERS = 30.0
        const val TARGET_SAMPLES = 5
    }
}
