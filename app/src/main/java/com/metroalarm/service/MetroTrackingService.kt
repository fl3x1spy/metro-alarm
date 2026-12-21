package com.metroalarm.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.metroalarm.MainActivity
import com.metroalarm.MetroAlarmApp
import com.metroalarm.R
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.positioning.MotionPhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MetroTrackingService : LifecycleService() {

    companion object {
        const val ACTION_START = "com.metroalarm.action.START"
        const val ACTION_STOP = "com.metroalarm.action.STOP"
        const val ACTION_REQUEST_STOP_CONFIRM = "com.metroalarm.action.REQUEST_STOP_CONFIRM"
        const val ACTION_STEP_FORWARD = "com.metroalarm.action.STEP_FORWARD"
        const val ACTION_DISMISS_ALARM = "com.metroalarm.action.DISMISS_ALARM"
        const val ACTION_SNOOZE_ALARM = "com.metroalarm.action.SNOOZE_ALARM"
        const val ACTION_CONFIRM_TRANSFER = "com.metroalarm.action.CONFIRM_TRANSFER"

        private const val STOP_CONFIRM_WINDOW_MS = 5_000L

        fun start(context: Context) {
            val intent = Intent(context, MetroTrackingService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MetroTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private lateinit var coordinator: RideCoordinator
    private lateinit var collectors: SensorCollectors
    private var wakeLock: PowerManager.WakeLock? = null
    private var collectorsRunning = false
    private var stopConfirmUntilMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        val app = application as MetroAlarmApp
        coordinator = app.container.rideCoordinator

        collectors = SensorCollectors(
            context = this,
            onAccelSample = { ax, ay, az, gx, gy, gz, ts ->
                coordinator.onAccelerometerSample(ax, ay, az, gx, gy, gz, ts)
            },
            onPressureSample = { hpa, ts ->
                coordinator.onPressureSample(hpa, ts)
            },
            onRadioBatch = { batch, ts ->
                coordinator.onRadioObservations(batch, ts)
            },
            onGpsFix = { lat, lon, acc, ts ->
                coordinator.onGpsFix(lat, lon, acc, ts)
            }
        )

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MetroAlarm::RideTrackingLock")

        lifecycleScope.launch {
            coordinator.state.collect { state ->
                if (!state.isActive) {
                    stopSelfSafely()
                } else {
                    updateForegroundNotification(state)
                }
            }
        }

        lifecycleScope.launch {
            var tickCount = 0
            while (isActive) {
                delay(1_000L)
                val now = System.currentTimeMillis()
                val cur = coordinator.state.value
                if (cur.isActive) {
                    // Обновляем уведомление при отсчёте snooze или истечении подтверждения «Стоп»
                    val needRefresh = (cur.snoozeUntilMs > 0L) ||
                        (stopConfirmUntilMs > 0L && now >= stopConfirmUntilMs)
                    if (stopConfirmUntilMs > 0L && now >= stopConfirmUntilMs) {
                        stopConfirmUntilMs = 0L
                    }
                    if (needRefresh) {
                        updateForegroundNotification(cur)
                    }

                    tickCount++
                    if (tickCount % 2 == 0) {
                        coordinator.onTimerTick()
                    }
                    if (tickCount % 16 == 0 && !cur.isSimulating) {
                        collectors.pollRadioSignals()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                stopConfirmUntilMs = 0L
                coordinator.stopRide(markCompleted = false)
                stopSelfSafely()
                return START_NOT_STICKY
            }

            ACTION_REQUEST_STOP_CONFIRM -> {
                val now = System.currentTimeMillis()
                if (now < stopConfirmUntilMs) {
                    stopConfirmUntilMs = 0L
                    coordinator.stopRide(markCompleted = false)
                    stopSelfSafely()
                    return START_NOT_STICKY
                } else {
                    stopConfirmUntilMs = now + STOP_CONFIRM_WINDOW_MS
                    updateForegroundNotification(coordinator.state.value)
                    return START_STICKY
                }
            }

            ACTION_STEP_FORWARD -> {
                coordinator.stepForwardOneStation()
                return START_STICKY
            }

            ACTION_DISMISS_ALARM -> {
                coordinator.dismissAlarmAndAcknowledge()
                if (!coordinator.state.value.isActive) {
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                return START_STICKY
            }

            ACTION_SNOOZE_ALARM -> {
                coordinator.snoozeAlarm(15)
                updateForegroundNotification(coordinator.state.value)
                return START_STICKY
            }

            ACTION_CONFIRM_TRANSFER -> {
                coordinator.confirmTransferAndStartNextLeg()
                updateForegroundNotification(coordinator.state.value)
                return START_STICKY
            }
        }

        if (!startAsForeground()) {
            coordinator.stopRide(markCompleted = false)
            stopSelfSafely()
            return START_NOT_STICKY
        }
        if (!collectorsRunning && !coordinator.state.value.isSimulating) {
            collectors.start()
            collectors.pollRadioSignals()
            collectorsRunning = true
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(4 * 60 * 60 * 1000L)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (collectorsRunning) {
            collectors.stop()
            collectorsRunning = false
        }
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        super.onDestroy()
    }

    private fun startAsForeground(): Boolean {
        val notif = buildNotification(coordinator.state.value)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    AlarmController.NOTIF_ID_TRACKING,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(AlarmController.NOTIF_ID_TRACKING, notif)
            }
            true
        }.getOrDefault(false)
    }

    private fun updateForegroundNotification(state: RideSessionState) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(AlarmController.NOTIF_ID_TRACKING, buildNotification(state))
    }

    private fun buildNotification(state: RideSessionState) = run {
        val now = System.currentTimeMillis()
        val snap = state.snapshot
        val devMode = (application as MetroAlarmApp).container.preferencesStore.loadDeveloperModeEnabled()
        val stopConfirmActive = stopConfirmUntilMs > now

        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_ACTIVE_RIDE)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, MetroTrackingService::class.java).apply {
                action = if (stopConfirmActive) ACTION_STOP else ACTION_REQUEST_STOP_CONFIRM
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stepIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, MetroTrackingService::class.java).apply { action = ACTION_STEP_FORWARD },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val confirmTransferIntent = PendingIntent.getService(
            this,
            13,
            Intent(this, MetroTrackingService::class.java).apply { action = ACTION_CONFIRM_TRANSFER },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeRemainingSec = ((state.snoozeUntilMs - now) / 1000L).coerceAtLeast(0L)

        val title = when {
            snoozeRemainingSec > 0L && snap != null ->
                getString(R.string.notif_tracking_title_snooze, snap.leg.targetStation.name)
            snap != null -> {
                val stopsShort = resources.getQuantityString(R.plurals.stops_short, snap.stopsRemaining, snap.stopsRemaining)
                getString(R.string.notif_tracking_title_active, snap.currentStationName, stopsShort)
            }
            else -> getString(R.string.notif_tracking_title_idle)
        }

        val phaseText = when (snap?.motionPhase) {
            MotionPhase.AT_STATION -> "На станции"
            MotionPhase.ACCELERATING -> "Разгон"
            MotionPhase.CRUISING -> "В перегоне"
            MotionPhase.BRAKING -> "Торможение"
            MotionPhase.TUNNEL_STOP -> "Остановка в тоннеле"
            null -> "Ожидание"
        }

        val text = when {
            snoozeRemainingSec > 0L && snap != null ->
                getString(R.string.notif_tracking_text_snooze, snoozeRemainingSec, snap.leg.targetStation.name)
            state.awaitingTransferConfirmation && snap?.leg?.exitAction is LegExitAction.Transfer -> {
                val tr = snap.leg.exitAction as LegExitAction.Transfer
                getString(R.string.notif_tracking_text_transfer, tr.targetStation.name, tr.targetLine.number)
            }
            snap != null ->
                getString(
                    R.string.notif_tracking_text_active,
                    phaseText,
                    snap.leg.targetStation.name,
                    (snap.estimatedSecondsRemaining / 60).coerceAtLeast(0)
                )
            else -> getString(R.string.notif_tracking_text_waiting)
        }

        NotificationCompat.Builder(this, AlarmController.CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_notif_metro)
            .setColor(AlarmController.BRAND_NOTIF_COLOR)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply {
                when {
                    state.awaitingTransferConfirmation -> {
                        addAction(0, getString(R.string.notif_tracking_action_confirm_transfer), confirmTransferIntent)
                    }
                    devMode -> {
                        addAction(0, getString(R.string.notif_tracking_action_step), stepIntent)
                    }
                }
                addAction(
                    0,
                    getString(
                        if (stopConfirmActive) R.string.notif_tracking_action_confirm_stop
                        else R.string.notif_tracking_action_stop
                    ),
                    stopIntent
                )
            }
            .build()
    }

    private fun stopSelfSafely() {
        if (collectorsRunning) {
            collectors.stop()
            collectorsRunning = false
        }
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
