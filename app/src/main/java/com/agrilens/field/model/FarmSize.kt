package com.agrilens.field.model

import java.util.Locale
import kotlin.math.abs

/**
 * Registered size (declared by the farmer) vs map size (from the GPS boundary),
 * worded like the web app's Farm::area_difference_label.
 */
object FarmSize {

    /** e.g. "Registered 1.05 ha · Map 0.98 ha (6.8% smaller)"; null when neither size is known. */
    fun describe(registered: String?, mapped: Double?): String? {
        val reg = registered?.toDoubleOrNull()?.takeIf { it > 0 }
        val map = mapped?.takeIf { it > 0 }
        return when {
            reg != null && map != null -> "Registered ${ha(reg)} · Map ${ha(map)}${difference(reg, map)}"
            reg != null -> "Registered ${ha(reg)}"
            map != null -> "Map ${ha(map)}"
            else -> null
        }
    }

    private fun difference(registered: Double, mapped: Double): String {
        val pct = Math.round((mapped - registered) / registered * 1000) / 10.0
        if (abs(pct) < 0.05) return " (matches)"
        return String.format(Locale.US, " (%.1f%% %s)", abs(pct), if (pct < 0) "smaller" else "larger")
    }

    /** Two decimals, or four for very small plots so they don't read as 0.00 ha. */
    private fun ha(value: Double): String =
        String.format(Locale.US, if (value < 0.1) "%.4f ha" else "%.2f ha", value)
}
