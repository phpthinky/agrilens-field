package com.agrilens.field.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.agrilens.field.R
import com.agrilens.field.geo.BoundaryGeometry
import com.agrilens.field.model.BoundaryPoint
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Draws the boundary to scale with no map tiles, so it works offline on the farm:
 * numbered corners, the outline, the phone's current GPS position and a scale bar.
 */
class BoundaryShapeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var points: List<BoundaryPoint> = emptyList()
    private var current: Triple<Double, Double, Double>? = null // lat, lng, accuracy
    private var invalid = false

    private val density = resources.displayMetrics.density
    private val green = ContextCompat.getColor(context, R.color.agrilens_green)
    private val red = ContextCompat.getColor(context, R.color.agrilens_red)
    private val muted = ContextCompat.getColor(context, R.color.text_muted)
    private val lineGreen = ContextCompat.getColor(context, R.color.text_green)
    private val lineRed = ContextCompat.getColor(context, R.color.text_red)
    private val canvasBg = ContextCompat.getColor(context, R.color.canvas_bg)
    private val blue = 0xFF1E88E5.toInt()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * density }
    private val dashed = Paint(stroke).apply { pathEffect = DashPathEffect(floatArrayOf(10 * density, 8 * density), 0f) }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textSize = 11 * density; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; textSize = 13 * density }

    fun setBoundary(points: List<BoundaryPoint>, invalid: Boolean) {
        this.points = points
        this.invalid = invalid
        invalidate()
    }

    fun setCurrentPosition(lat: Double?, lng: Double?, accuracy: Double?) {
        current = if (lat != null && lng != null) Triple(lat, lng, accuracy ?: 0.0) else null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(canvasBg)

        val cur = current
        // Ignore the live position for framing when it's far away (e.g. editing from the office).
        val curNear = cur != null && (points.isEmpty() ||
            points.any { BoundaryGeometry.distanceMeters(it.lat, it.lng, cur.first, cur.second) < 500 })
        val all = points.map { it.lat to it.lng } + (if (curNear && cur != null) listOf(cur.first to cur.second) else emptyList())
        if (all.isEmpty()) {
            text.textAlign = Paint.Align.CENTER
            canvas.drawText("Waiting for GPS…", width / 2f, height / 2f, text)
            return
        }

        // Local metres projection around the first spot.
        val lat0 = all.first().first
        val lng0 = all.first().second
        val mPerLng = 111320.0 * cos(Math.toRadians(lat0))
        val mPerLat = 110540.0
        fun xm(lng: Double) = (lng - lng0) * mPerLng
        fun ym(lat: Double) = (lat - lat0) * mPerLat

        val xs = all.map { xm(it.second) }
        val ys = all.map { ym(it.first) }
        val span = max(max(xs.max() - xs.min(), ys.max() - ys.min()), 20.0) // at least 20 m across
        val pad = 28 * density
        val scale = min(width - 2 * pad, height - 2 * pad) / span
        val cx = (xs.max() + xs.min()) / 2
        val cy = (ys.max() + ys.min()) / 2
        fun sx(lng: Double) = (width / 2f + (xm(lng) - cx) * scale).toFloat()
        fun sy(lat: Double) = (height / 2f - (ym(lat) - cy) * scale).toFloat()

        val colour = if (invalid) red else green
        val lineColour = if (invalid) lineRed else lineGreen
        if (points.size >= 2) {
            val path = Path()
            points.forEachIndexed { i, p -> if (i == 0) path.moveTo(sx(p.lng), sy(p.lat)) else path.lineTo(sx(p.lng), sy(p.lat)) }
            if (points.size >= BoundaryGeometry.MIN_POINTS) {
                val closed = Path(path).apply { close() }
                fill.color = (lineColour and 0x00FFFFFF) or 0x40000000
                canvas.drawPath(closed, fill)
                dashed.color = lineColour
                val last = points.last()
                val first = points.first()
                canvas.drawLine(sx(last.lng), sy(last.lat), sx(first.lng), sy(first.lat), dashed)
            }
            stroke.color = lineColour
            canvas.drawPath(path, stroke)
        }

        points.forEachIndexed { i, p ->
            dot.color = colour
            canvas.drawCircle(sx(p.lng), sy(p.lat), 10 * density, dot)
            canvas.drawText("${i + 1}", sx(p.lng), sy(p.lat) + 4 * density, label)
        }

        if (curNear && cur != null) {
            val r = (cur.third * scale).toFloat()
            if (r > 8 * density) {
                fill.color = 0x301E88E5
                canvas.drawCircle(sx(cur.second), sy(cur.first), min(r, width.toFloat()), fill)
            }
            dot.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(sx(cur.second), sy(cur.first), 8 * density, dot)
            dot.color = blue
            canvas.drawCircle(sx(cur.second), sy(cur.first), 6 * density, dot)
        }

        // Scale bar: a round number of metres about a quarter of the width.
        val target = (width / 4f) / scale
        val nice = listOf(1.0, 2.0, 5.0).flatMap { m -> (0..4).map { m * 10.0.pow(it) } }.lastOrNull { it <= target } ?: 1.0
        val barPx = (nice * scale).toFloat()
        val bx = pad / 2
        val by = height - pad / 2
        stroke.color = muted
        canvas.drawLine(bx, by, bx + barPx, by, stroke)
        text.textAlign = Paint.Align.LEFT
        canvas.drawText(if (nice >= 1000) "${(nice / 1000).toInt()} km" else "${nice.toInt()} m", bx, by - 6 * density, text)
    }
}
