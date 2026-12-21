package com.metroalarm.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.metroalarm.domain.positioning.RadioObservation
import com.metroalarm.domain.positioning.SignalType

/**
 * Инкапсулирует чтение датчиков движения, Wi-Fi BSSID, Cell-ID и наземного GPS.
 */
class SensorCollectors(
    private val context: Context,
    private val onAccelSample: (ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float, tsMs: Long) -> Unit,
    private val onPressureSample: (pressureHpa: Float, tsMs: Long) -> Unit,
    private val onRadioBatch: (List<RadioObservation>, tsMs: Long) -> Unit,
    private val onGpsFix: (lat: Double, lon: Double, accuracyM: Float, tsMs: Long) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val gravity = floatArrayOf(0f, 0f, 9.81f)
    private var hasLinearAccelSensor = false
    private var wifiReceiverRegistered = false
    private var gpsListening = false

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            emitCurrentWifiResults()
        }
    }

    private val gpsListener = LocationListener { location: Location ->
        onGpsFix(location.latitude, location.longitude, location.accuracy, System.currentTimeMillis())
    }

    fun start() {
        val gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val linearSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val rawAccel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val pressureSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)

        if (gravitySensor != null) {
            sensorManager.registerListener(this, gravitySensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (linearSensor != null) {
            hasLinearAccelSensor = true
            sensorManager.registerListener(this, linearSensor, SensorManager.SENSOR_DELAY_GAME)
        } else if (rawAccel != null) {
            hasLinearAccelSensor = false
            sensorManager.registerListener(this, rawAccel, SensorManager.SENSOR_DELAY_GAME)
        }
        if (pressureSensor != null) {
            sensorManager.registerListener(this, pressureSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }

        if (!wifiReceiverRegistered) {
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(wifiScanReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(wifiScanReceiver, filter)
            }
            wifiReceiverRegistered = true
        }

        startGpsIfPermitted()
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        if (wifiReceiverRegistered) {
            runCatching { context.unregisterReceiver(wifiScanReceiver) }
            wifiReceiverRegistered = false
        }
        if (gpsListening) {
            runCatching { locationManager.removeUpdates(gpsListener) }
            gpsListening = false
        }
    }

    @Suppress("DEPRECATION")
    fun pollRadioSignals() {
        if (!hasFineLocation()) return

        // Пассивный + редкий активный запрос Wi-Fi (с учётом throttling Android 9+)
        runCatching { wifiManager.startScan() }
        emitCurrentWifiResults()
        pollCellTowers()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                gravity[0] = event.values[0]
                gravity[1] = event.values[1]
                gravity[2] = event.values[2]
            }

            Sensor.TYPE_PRESSURE -> {
                onPressureSample(event.values[0], System.currentTimeMillis())
            }

            Sensor.TYPE_LINEAR_ACCELERATION -> {
                onAccelSample(
                    event.values[0],
                    event.values[1],
                    event.values[2],
                    gravity[0],
                    gravity[1],
                    gravity[2],
                    System.currentTimeMillis()
                )
            }

            Sensor.TYPE_ACCELEROMETER -> if (!hasLinearAccelSensor) {
                val alpha = 0.8f
                gravity[0] = alpha * gravity[0] + (1f - alpha) * event.values[0]
                gravity[1] = alpha * gravity[1] + (1f - alpha) * event.values[1]
                gravity[2] = alpha * gravity[2] + (1f - alpha) * event.values[2]
                val ax = event.values[0] - gravity[0]
                val ay = event.values[1] - gravity[1]
                val az = event.values[2] - gravity[2]
                onAccelSample(ax, ay, az, gravity[0], gravity[1], gravity[2], System.currentTimeMillis())
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @SuppressLint("MissingPermission")
    private fun emitCurrentWifiResults() {
        if (!hasFineLocation()) return
        val now = System.currentTimeMillis()
        val list = runCatching { wifiManager.scanResults }.getOrNull().orEmpty()
        if (list.isEmpty()) return

        val observations = list.mapNotNull { sr ->
            val bssid = sr.BSSID?.lowercase() ?: return@mapNotNull null
            if (bssid == "02:00:00:00:00:00") return@mapNotNull null
            RadioObservation(
                type = SignalType.WIFI_BSSID,
                identifier = bssid,
                rssiDbm = sr.level,
                timestampMs = now
            )
        }
        if (observations.isNotEmpty()) {
            onRadioBatch(observations, now)
        }
    }

    @SuppressLint("MissingPermission")
    private fun pollCellTowers() {
        if (!hasFineLocation()) return
        val now = System.currentTimeMillis()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                telephonyManager.requestCellInfoUpdate(
                    ContextCompat.getMainExecutor(context),
                    object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                            emitCellObservations(cellInfo, System.currentTimeMillis())
                        }
                    }
                )
            }
        } else {
            @Suppress("DEPRECATION")
            val cells = runCatching { telephonyManager.allCellInfo }.getOrNull().orEmpty()
            emitCellObservations(cells, now)
        }
    }

    private fun emitCellObservations(cells: List<CellInfo>, nowMs: Long) {
        val observations = cells.mapNotNull { info ->
            when {
                info is CellInfoLte -> {
                    val ci = info.cellIdentity.ci
                    if (ci == Int.MAX_VALUE || ci <= 0) return@mapNotNull null
                    RadioObservation(
                        type = SignalType.CELL_ID,
                        identifier = "lte:${info.cellIdentity.tac}:$ci",
                        rssiDbm = info.cellSignalStrength.dbm,
                        timestampMs = nowMs
                    )
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr -> {
                    val id = info.cellIdentity as? android.telephony.CellIdentityNr ?: return@mapNotNull null
                    if (id.nci == Long.MAX_VALUE || id.nci <= 0L) return@mapNotNull null
                    RadioObservation(
                        type = SignalType.CELL_ID,
                        identifier = "nr:${id.tac}:${id.nci}",
                        rssiDbm = info.cellSignalStrength.dbm,
                        timestampMs = nowMs
                    )
                }

                info is CellInfoWcdma -> {
                    val cid = info.cellIdentity.cid
                    if (cid == Int.MAX_VALUE || cid <= 0) return@mapNotNull null
                    RadioObservation(
                        type = SignalType.CELL_ID,
                        identifier = "wcdma:${info.cellIdentity.lac}:$cid",
                        rssiDbm = info.cellSignalStrength.dbm,
                        timestampMs = nowMs
                    )
                }

                info is CellInfoGsm -> {
                    val cid = info.cellIdentity.cid
                    if (cid == Int.MAX_VALUE || cid <= 0) return@mapNotNull null
                    RadioObservation(
                        type = SignalType.CELL_ID,
                        identifier = "gsm:${info.cellIdentity.lac}:$cid",
                        rssiDbm = info.cellSignalStrength.dbm,
                        timestampMs = nowMs
                    )
                }

                else -> null
            }
        }
        if (observations.isNotEmpty()) {
            onRadioBatch(observations, nowMs)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGpsIfPermitted() {
        if (!hasFineLocation() || gpsListening) return
        if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            runCatching {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    15_000L,
                    50f,
                    gpsListener
                )
                gpsListening = true
            }
        }
    }

    private fun hasFineLocation(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }
}
