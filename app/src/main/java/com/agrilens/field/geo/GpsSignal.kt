package com.agrilens.field.geo

/**
 * Explains the GPS state while waiting for a lock. "Visible" satellites include signals far too
 * faint to use; a fix needs ~4 satellites with a usable signal (≥ [STRONG_CN0_DBHZ] dB-Hz).
 */
object GpsSignal {
    const val STRONG_CN0_DBHZ = 25f
    const val MIN_STRONG_FOR_FIX = 4

    /** Counts satellites whose carrier-to-noise density is strong enough to use. */
    fun strongCount(cn0DbHz: FloatArray): Int = cn0DbHz.count { it >= STRONG_CN0_DBHZ }

    fun satellitesLine(used: Int, visible: Int, strong: Int): String =
        "Satellites: $used used · $strong strong signal${if (strong == 1) "" else "s"} · $visible visible"

    /** Shown while there is no fix yet. */
    fun waitingAdvice(visible: Int, strong: Int, waitingMs: Long): String {
        val waited = formatDuration(waitingMs)
        return when {
            visible == 0 ->
                "Searching for satellites ($waited). Go outside under open sky. GPS does not work indoors."
            strong < MIN_STRONG_FOR_FIX ->
                "Signals too weak to lock ($strong of $MIN_STRONG_FOR_FIX strong needed, $waited). Stand under open sky, " +
                    "away from roofs, walls and trees, and hold the phone up, not in a pocket."
            else ->
                "Locking on… $waited so far. The first lock in a new area can take 1–5 minutes " +
                    "(longer without mobile data). Keep the phone still under open sky."
        }
    }

    fun formatDuration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return if (s < 60) "${s}s" else "${s / 60}:${(s % 60).toString().padStart(2, '0')} min"
    }
}
