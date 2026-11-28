package com.agrilens.field.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateUtils
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.agrilens.field.R
import com.agrilens.field.databinding.ActivityBoundaryBinding
import com.agrilens.field.databinding.ItemBoundaryPointBinding
import com.agrilens.field.geo.BoundaryGeometry
import com.agrilens.field.geo.GpsSignal
import com.agrilens.field.geo.PointAverager
import com.agrilens.field.model.BoundaryPoint
import com.agrilens.field.model.FarmBoundary
import com.agrilens.field.model.FarmBoundaryResponse
import com.agrilens.field.model.FarmSize
import com.agrilens.field.model.SaveBoundaryRequest
import com.agrilens.field.network.ApiClient
import com.agrilens.field.storage.BoundaryDraft
import com.agrilens.field.storage.BoundaryDraftStore
import com.agrilens.field.storage.SessionStore
import com.google.gson.Gson
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Map or edit a farm's boundary by walking its corners with the phone's own GPS receiver.
 * Uses LocationManager.GPS_PROVIDER directly (works with no mobile data) and averages several
 * readings per corner. Everything captured is kept on the phone as a draft until it uploads.
 */
class BoundaryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBoundaryBinding
    private lateinit var sessionStore: SessionStore
    private lateinit var draftStore: BoundaryDraftStore
    private lateinit var locationManager: LocationManager

    private var farmId = -1L
    private var farmName = ""

    private var points = mutableListOf<BoundaryPoint>()
    private var registeredArea: String? = null
    private var baseUpdatedAt: String? = null
    private var websitePoints: List<BoundaryPoint> = emptyList()
    private var dirty = false

    private var lastFix: Location? = null
    private var lastFixAt = 0L
    private var satellitesUsed = 0
    private var satellitesVisible = 0
    private var satellitesStrong = 0
    private var listening = false
    private var gpsStartedAt = 0L
    private val waitingTicker = object : Runnable {
        override fun run() {
            if (!listening) return
            renderGps() // keeps the "waiting 1:20" counter moving while there's no fix
            handler.postDelayed(this, 1000)
        }
    }

    private var averager: PointAverager? = null
    private var captureStartedAt = 0L
    private val handler = Handler(Looper.getMainLooper())

    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { startGps() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBoundaryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // walking the farm with the screen on

        farmId = intent.getLongExtra(EXTRA_FARM_ID, -1)
        if (farmId < 0) {
            finish()
            return
        }
        farmName = intent.getStringExtra(EXTRA_FARM_NAME) ?: ""
        sessionStore = SessionStore(this)
        draftStore = BoundaryDraftStore(this)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager

        binding.toolbar.title = farmName.ifEmpty { getString(R.string.boundary_title) }
        binding.toolbar.subtitle = intent.getStringExtra(EXTRA_FARM_META)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.btnCapture.setOnClickListener { startCapture() }
        binding.btnSave.setOnClickListener { save(force = false) }
        binding.btnClear.setOnClickListener {
            if (points.isEmpty()) return@setOnClickListener
            AlertDialog.Builder(this)
                .setMessage(R.string.boundary_clear_confirm)
                .setPositiveButton(R.string.boundary_clear) { _, _ -> points.clear(); onPointsChanged() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
        binding.btnDiscardDraft.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage(R.string.boundary_discard_confirm)
                .setPositiveButton(R.string.boundary_discard_draft) { _, _ ->
                    draftStore.delete(farmId)
                    dirty = false
                    load()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        render()
        load()
    }

    override fun onResume() {
        super.onResume()
        startGps()
    }

    override fun onPause() {
        super.onPause()
        stopGps()
        if (averager != null) finishCapture() // don't leave a capture half-done in the background
    }

    // ── Loading & saving ──────────────────────────────────────────────

    private fun load() {
        val draft = draftStore.load(farmId)
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val response = ApiClient.create(sessionStore).getBoundary(farmId)
                val farm = response.body()?.farm
                if (response.isSuccessful && farm != null) {
                    applyWebsite(farm)
                    if (draft != null) useDraft(draft) else points = websitePoints.toMutableList()
                } else {
                    message(errorMessage(response.errorBody()?.string()) ?: getString(R.string.boundary_save_error), error = true)
                    draft?.let { useDraft(it) }
                }
            } catch (e: IOException) {
                if (draft != null) {
                    useDraft(draft)
                } else {
                    baseUpdatedAt = UNKNOWN_BASE // the website may already have a boundary: confirm before replacing
                    message(getString(R.string.boundary_offline_start), error = false)
                }
            } finally {
                binding.progress.visibility = View.GONE
                render()
            }
        }
    }

    private fun applyWebsite(farm: FarmBoundary) {
        registeredArea = farm.area_hectares
        baseUpdatedAt = farm.updated_at
        websitePoints = farm.polygon_coordinates.orEmpty().map { it.copy(source = it.source ?: "live") }
        binding.toolbar.subtitle = listOfNotNull(farm.farmer_name, farm.barangay?.let { "Barangay $it" })
            .joinToString(" — ").ifEmpty { binding.toolbar.subtitle?.toString() }
    }

    private fun useDraft(draft: BoundaryDraft) {
        points = draft.points.toMutableList()
        baseUpdatedAt = draft.baseUpdatedAt
        dirty = true
    }

    private fun onPointsChanged() {
        dirty = true
        if (points.isEmpty()) {
            draftStore.delete(farmId)
        } else {
            draftStore.save(BoundaryDraft(farmId, farmName, points.toList(), baseUpdatedAt, System.currentTimeMillis()))
        }
        render()
    }

    private fun save(force: Boolean) {
        BoundaryGeometry.problem(points)?.let {
            message(it, error = true)
            return
        }
        if (points.isEmpty()) return
        binding.progress.visibility = View.VISIBLE
        binding.btnSave.isEnabled = false
        lifecycleScope.launch {
            try {
                val response = ApiClient.create(sessionStore)
                    .saveBoundary(farmId, SaveBoundaryRequest(points.toList(), baseUpdatedAt, force))
                val body = response.body()
                when {
                    response.isSuccessful && body?.farm != null -> {
                        draftStore.delete(farmId)
                        applyWebsite(body.farm)
                        points = websitePoints.toMutableList()
                        dirty = false
                        message(getString(R.string.boundary_saved), error = false)
                        Toast.makeText(this@BoundaryActivity, R.string.boundary_saved, Toast.LENGTH_SHORT).show()
                    }
                    response.code() == 409 -> {
                        val conflict = parse(response.errorBody()?.string())
                        showConflict(conflict?.farm)
                    }
                    else -> message(errorMessage(response.errorBody()?.string()) ?: getString(R.string.boundary_save_error), error = true)
                }
            } catch (e: IOException) {
                message(getString(R.string.boundary_saved_offline), error = false)
            } finally {
                binding.progress.visibility = View.GONE
                render()
            }
        }
    }

    private fun showConflict(website: FarmBoundary?) {
        AlertDialog.Builder(this)
            .setTitle(R.string.boundary_conflict_title)
            .setMessage(getString(R.string.boundary_conflict_message, website?.polygon_coordinates?.size ?: 0, points.size))
            .setPositiveButton(R.string.boundary_conflict_replace) { _, _ -> save(force = true) }
            .setNegativeButton(R.string.boundary_conflict_use_website) { _, _ ->
                draftStore.delete(farmId)
                website?.let { applyWebsite(it) }
                points = websitePoints.toMutableList()
                dirty = false
                render()
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    private fun parse(json: String?): FarmBoundaryResponse? =
        runCatching { Gson().fromJson(json, FarmBoundaryResponse::class.java) }.getOrNull()

    private fun errorMessage(json: String?): String? =
        runCatching { Gson().fromJson(json, Map::class.java)["message"] as? String }.getOrNull()

    // ── GPS ───────────────────────────────────────────────────────────

    private fun hasFine() = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    private fun hasCoarse() = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onFix(location)
        override fun onProviderEnabled(provider: String) = renderGps()
        override fun onProviderDisabled(provider: String) = renderGps()
        @Deprecated("Required on API < 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            satellitesVisible = status.satelliteCount
            satellitesUsed = (0 until status.satelliteCount).count { status.usedInFix(it) }
            satellitesStrong = GpsSignal.strongCount(FloatArray(status.satelliteCount) { status.getCn0DbHz(it) })
            renderGps()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGps() {
        if (listening || !hasFine() || !locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
            renderGps()
            return
        }
        if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            renderGps()
            return
        }
        // With mobile data, ask the phone to download satellite orbit data (A-GPS) so the first lock
        // takes seconds rather than minutes. Unsupported commands are ignored by the phone.
        runCatching {
            locationManager.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_time_injection", null)
            locationManager.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_psds_injection", null)
            locationManager.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_xtra_injection", null)
        }
        locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locationListener, Looper.getMainLooper())
        locationManager.registerGnssStatusCallback(gnssCallback, handler)
        listening = true
        if (gpsStartedAt == 0L) gpsStartedAt = SystemClock.elapsedRealtime()
        handler.postDelayed(waitingTicker, 1000)
        renderGps()
    }

    private fun stopGps() {
        if (!listening) return
        locationManager.removeUpdates(locationListener)
        locationManager.unregisterGnssStatusCallback(gnssCallback)
        handler.removeCallbacks(waitingTicker)
        listening = false
        gpsStartedAt = 0L
    }

    private fun onFix(location: Location) {
        lastFix = location
        lastFixAt = SystemClock.elapsedRealtime()
        binding.shapeView.setCurrentPosition(location.latitude, location.longitude, location.accuracy.toDouble())
        averager?.let { avg ->
            if (location.hasAccuracy()) avg.add(PointAverager.Fix(location.latitude, location.longitude, location.accuracy.toDouble()))
            if (avg.isComplete) finishCapture() else renderCaptureButton()
        }
        renderGps()
    }

    private fun fixIsFresh() = lastFix != null && SystemClock.elapsedRealtime() - lastFixAt < 5000

    private fun renderGps() {
        val status = binding.textGpsStatus
        val action = binding.btnGpsAction
        action.visibility = View.GONE
        fun show(text: String, colour: Int) {
            status.text = text
            status.setTextColor(ContextCompat.getColor(this, colour))
        }
        when {
            !packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS) ->
                show(getString(R.string.boundary_no_gps_hw), R.color.text_red)
            !hasFine() && hasCoarse() -> {
                show(getString(R.string.boundary_permission_approximate), R.color.text_red)
                action.text = getString(R.string.boundary_open_settings)
                action.setOnClickListener { openAppSettings() }
                action.visibility = View.VISIBLE
            }
            !hasFine() -> {
                show(getString(R.string.boundary_permission_needed), R.color.text_red)
                action.text = getString(R.string.boundary_permission_grant)
                action.setOnClickListener {
                    if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) || !askedBefore) {
                        askedBefore = true
                        permissionRequest.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    } else {
                        openAppSettings() // "don't ask again": only settings can change it now
                    }
                }
                action.visibility = View.VISIBLE
            }
            !locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> {
                show(getString(R.string.boundary_gps_off), R.color.text_red)
                action.text = getString(R.string.boundary_gps_turn_on)
                action.setOnClickListener { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                action.visibility = View.VISIBLE
            }
            !fixIsFresh() -> show(
                GpsSignal.waitingAdvice(satellitesVisible, satellitesStrong, SystemClock.elapsedRealtime() - gpsStartedAt),
                R.color.text_amber,
            )
            else -> {
                val acc = lastFix!!.accuracy.roundToInt()
                if (acc <= GOOD_ACCURACY) show(getString(R.string.boundary_gps_ready, acc), R.color.text_green)
                else show(getString(R.string.boundary_gps_weak, acc), R.color.text_amber)
            }
        }
        binding.textSatellites.text = if (listening) GpsSignal.satellitesLine(satellitesUsed, satellitesVisible, satellitesStrong) else ""
        binding.textSatellites.visibility = if (listening) View.VISIBLE else View.GONE
        if (!listening && hasFine() && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        ) startGps()
    }

    private var askedBefore = false

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    // ── Capturing a corner ────────────────────────────────────────────

    private fun startCapture() {
        if (averager != null) return
        if (!hasFine()) {
            permissionRequest.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        if (!listening) {
            startGps()
            if (!listening) {
                message(binding.textGpsStatus.text.toString(), error = true)
                return
            }
        }
        averager = PointAverager()
        captureStartedAt = SystemClock.elapsedRealtime()
        message(null, error = false)
        renderCaptureButton()
        handler.postDelayed(captureTick, 500)
    }

    private val captureTick = object : Runnable {
        override fun run() {
            if (averager == null) return
            if (SystemClock.elapsedRealtime() - captureStartedAt >= CAPTURE_TIMEOUT_MS) finishCapture()
            else handler.postDelayed(this, 500)
        }
    }

    private fun finishCapture() {
        val result = averager?.result()
        averager = null
        handler.removeCallbacks(captureTick)
        renderCaptureButton()

        if (result == null) {
            val acc = lastFix?.takeIf { fixIsFresh() }?.accuracy?.roundToInt()
            message(
                if (acc != null) "GPS is too weak right now (±$acc m). Stand in the open away from trees and roofs, wait for \"GPS ready\", then tap Capture again."
                else "No GPS lock yet. Stay in an open area until the status says \"GPS ready\" (it can take a few minutes the first time), then tap Capture again.",
                error = true,
            )
            return
        }
        val same = BoundaryGeometry.sameSpotIndex(points, result.lat, result.lng)
        if (same != -1) {
            message("You are still at Pt ${same + 1}. Walk to the next corner of the farm, then tap Capture.", error = true)
            return
        }
        val accuracy = (result.accuracy * 10).roundToInt() / 10.0
        points.add(BoundaryPoint(result.lat, result.lng, "live", accuracy, result.samples))
        message("Pt ${points.size} captured (±${accuracy.roundToInt()} m, ${result.samples} readings). Walk to the next corner.", error = false)
        onPointsChanged()
    }

    private fun renderCaptureButton() {
        val avg = averager
        binding.btnCapture.isEnabled = avg == null
        binding.btnCapture.text = when {
            avg == null -> getString(R.string.boundary_capture)
            avg.count == 0 -> getString(R.string.boundary_waiting_fix)
            else -> getString(R.string.boundary_capturing, avg.count, PointAverager.TARGET_SAMPLES)
        }
    }

    // ── Rendering ─────────────────────────────────────────────────────

    private fun message(text: String?, error: Boolean) {
        binding.textCaptureMsg.text = text ?: ""
        binding.textCaptureMsg.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
        binding.textCaptureMsg.setTextColor(ContextCompat.getColor(this, if (error) R.color.text_red else R.color.text_green))
    }

    private fun render() {
        val problem = BoundaryGeometry.problem(points)
        binding.shapeView.setBoundary(points.toList(), invalid = problem != null)
        binding.textProblem.text = problem ?: ""
        binding.textProblem.visibility = if (problem != null && points.isNotEmpty()) View.VISIBLE else View.GONE

        val mapped = if (problem == null && points.size >= BoundaryGeometry.MIN_POINTS) BoundaryGeometry.areaHectares(points) else null
        binding.textSizes.text = FarmSize.describe(registeredArea, mapped)
            ?: "No registered size. The map size appears once 3 corners are captured."

        val draft = draftStore.load(farmId)
        binding.draftBanner.visibility = if (draft != null) View.VISIBLE else View.GONE
        draft?.let {
            binding.textDraft.text = getString(R.string.boundary_draft_banner,
                DateUtils.getRelativeTimeSpanString(it.savedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS))
        }
        binding.btnSave.isEnabled = dirty && points.isNotEmpty()

        binding.containerPoints.removeAllViews()
        binding.textNoPoints.visibility = if (points.isEmpty()) View.VISIBLE else View.GONE
        points.forEachIndexed { i, p ->
            val row = ItemBoundaryPointBinding.inflate(layoutInflater, binding.containerPoints, false)
            row.textPoint.text = String.format(Locale.US, "Pt %d   %.6f, %.6f", i + 1, p.lat, p.lng)
            val approx = BoundaryGeometry.isApproximateLocation(p.lat, p.lng)
            row.textPointMeta.text = when {
                approx -> "Approximate"
                p.source == "manual" -> "Manual"
                p.accuracy != null && p.samples != null -> "±${p.accuracy.roundToInt()} m · ${p.samples}×"
                p.accuracy != null -> "±${p.accuracy.roundToInt()} m"
                else -> "Website"
            }
            row.textPointMeta.setTextColor(ContextCompat.getColor(this,
                if (approx || (p.accuracy ?: 0.0) > PointAverager.MAX_ACCURACY_METERS) R.color.text_red else R.color.text_muted))
            row.btnRemovePoint.setOnClickListener {
                points.removeAt(i)
                onPointsChanged()
            }
            binding.containerPoints.addView(row.root)
        }
    }

    companion object {
        const val EXTRA_FARM_ID = "extra_farm_id"
        const val EXTRA_FARM_NAME = "extra_farm_name"
        const val EXTRA_FARM_META = "extra_farm_meta"
        private const val GOOD_ACCURACY = 20
        private const val CAPTURE_TIMEOUT_MS = 20_000L
        private const val UNKNOWN_BASE = "unknown"
    }
}
