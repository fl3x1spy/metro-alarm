package com.metroalarm.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import com.metroalarm.MainActivity
import com.metroalarm.R
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.model.RouteLeg
import com.metroalarm.domain.positioning.AlarmOutputMode
import com.metroalarm.domain.positioning.RideAlertSettings
import com.metroalarm.ui.alarm.AlarmFullScreenActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class AlarmController(
    private val context: Context
) {
    companion object {
        const val CHANNEL_TRACKING = "metro_tracking"
        const val CHANNEL_PRE_ALERT = "metro_pre_alert"
        const val CHANNEL_ALARM = "metro_exit_alarm"

        const val NOTIF_ID_TRACKING = 1001
        const val NOTIF_ID_PRE_ALERT = 1002
        const val NOTIF_ID_ALARM = 1003

        const val BRAND_NOTIF_COLOR = 0xFF005EB8.toInt()
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vm.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private val _ttsAvailable = MutableStateFlow(false)
    val ttsAvailable: StateFlow<Boolean> = _ttsAvailable.asStateFlow()

    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var crescendoJob: Job? = null
    private var quickTestJob: Job? = null

    init {
        ensureChannels()
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("ru", "RU")) ?: TextToSpeech.LANG_NOT_SUPPORTED
                _ttsAvailable.value = res >= TextToSpeech.LANG_AVAILABLE
            } else {
                _ttsAvailable.value = false
            }
        }
    }

    fun ensureChannels() {
        val tracking = NotificationChannel(
            CHANNEL_TRACKING,
            context.getString(R.string.notification_channel_tracking),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
        }

        val preAlert = NotificationChannel(
            CHANNEL_PRE_ALERT,
            context.getString(R.string.notification_channel_pre_alert),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            enableVibration(true)
        }

        val alarm = NotificationChannel(
            CHANNEL_ALARM,
            context.getString(R.string.notification_channel_alarm),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            enableVibration(true)
            setBypassDnd(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setSound(null, null)
        }

        notificationManager.createNotificationChannel(tracking)
        notificationManager.createNotificationChannel(preAlert)
        notificationManager.createNotificationChannel(alarm)
    }

    fun triggerPreAlert(
        stationName: String,
        stopsLeft: Int,
        isTransfer: Boolean,
        settings: RideAlertSettings
    ) {
        val actionWord = context.getString(
            if (isTransfer) R.string.notif_action_word_transfer else R.string.notif_action_word_exit
        )
        val title = context.getString(R.string.notif_pre_alert_title, actionWord, stationName)
        val text = if (stopsLeft <= 1) {
            context.getString(R.string.notif_pre_alert_next_station, stationName)
        } else {
            val plural = context.resources.getQuantityString(R.plurals.stops_count, stopsLeft, stopsLeft)
            context.getString(R.string.notif_pre_alert_stops_left, plural)
        }

        val openIntent = PendingIntent.getActivity(
            context,
            205,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_ACTIVE_RIDE)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_PRE_ALERT)
            .setSmallIcon(R.drawable.ic_notif_alarm)
            .setColor(BRAND_NOTIF_COLOR)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(NOTIF_ID_PRE_ALERT, notif)
        vibratePulse(longArrayOf(0, 220, 140, 220), repeat = -1)

        if (settings.enableTtsAnnouncement && _ttsAvailable.value && hasHeadphonesConnected()) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "metro_pre_alert")
        }
    }

    fun triggerExitAlarm(leg: RouteLeg, settings: RideAlertSettings) {
        val stationName = leg.targetStation.name
        val subtitle = when (val exit = leg.exitAction) {
            is LegExitAction.Transfer -> context.getString(
                R.string.notif_alarm_transfer_subtitle,
                exit.targetLine.number,
                exit.targetLine.name
            )
            LegExitAction.FinalDestination -> context.getString(R.string.notif_alarm_final_subtitle)
        }

        val fullScreenIntent = Intent(context, AlarmFullScreenActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            200,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Для пересадки используем PendingIntent.getActivity в обход ограничений BAL на Android 14–15.
        val exitActionIntent = if (leg.exitAction is LegExitAction.Transfer) {
            PendingIntent.getActivity(
                context,
                201,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_ACTIVE_RIDE)
                    putExtra(MainActivity.EXTRA_DISMISS_AND_OPEN_TRANSFER, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                context,
                202,
                Intent(context, MetroTrackingService::class.java).apply {
                    action = MetroTrackingService.ACTION_DISMISS_ALARM
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val snoozeIntent = PendingIntent.getService(
            context,
            203,
            Intent(context, MetroTrackingService::class.java).apply {
                action = MetroTrackingService.ACTION_SNOOZE_ALARM
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_notif_alarm)
            .setColor(BRAND_NOTIF_COLOR)
            .setContentTitle(context.getString(R.string.notif_alarm_title, stationName))
            .setContentText(subtitle)
            .setContentIntent(fullScreenPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, context.getString(R.string.notif_alarm_action_exit), exitActionIntent)
            .addAction(0, context.getString(R.string.notif_alarm_action_snooze), snoozeIntent)
            .build()

        notificationManager.notify(NOTIF_ID_ALARM, notification)
        runCatching { context.startActivity(fullScreenIntent) }

        startVibrationAndAudio(stationName, leg.exitAction is LegExitAction.Transfer, settings)
    }

    fun stopAlarm() {
        crescendoJob?.cancel()
        crescendoJob = null
        quickTestJob?.cancel()
        quickTestJob = null
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        vibrator.cancel()
        tts?.stop()
        notificationManager.cancel(NOTIF_ID_ALARM)
    }

    fun triggerQuickTest(settings: RideAlertSettings) {
        stopAlarm()
        startVibrationAndAudio(
            stationName = context.getString(R.string.notif_test_station),
            isTransfer = false,
            settings = settings,
            crescendoMs = 2_500L
        )
        quickTestJob = audioScope.launch {
            delay(3_200L)
            stopAlarm()
        }
    }

    private fun startVibrationAndAudio(
        stationName: String,
        isTransfer: Boolean,
        settings: RideAlertSettings,
        crescendoMs: Long = 8_000L
    ) {
        vibratePulse(longArrayOf(0, 500, 250, 500, 250, 700), repeat = 0)

        val headphones = hasHeadphonesConnected()
        val shouldPlaySound = when (settings.outputMode) {
            AlarmOutputMode.VIBRATION_ONLY -> false
            AlarmOutputMode.HEADPHONES_OR_VIBRATION_ONLY -> headphones
            AlarmOutputMode.HEADPHONES_PREFERRED_WITH_SPEAKER_FALLBACK -> true
            AlarmOutputMode.ALWAYS_SPEAKER_AND_VIBRATION -> true
        }

        if (!shouldPlaySound) return

        val usage = if (
            headphones &&
            settings.outputMode != AlarmOutputMode.ALWAYS_SPEAKER_AND_VIBRATION
        ) {
            AudioAttributes.USAGE_MEDIA
        } else {
            AudioAttributes.USAGE_ALARM
        }

        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        runCatching {
            mediaPlayer?.release()
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                setVolume(0.15f, 0.15f)
                start()
            }
            mediaPlayer = player

            crescendoJob?.cancel()
            crescendoJob = audioScope.launch {
                val steps = 16
                val stepDelay = (crescendoMs / steps).coerceAtLeast(100L)
                for (i in 1..steps) {
                    if (!isActive) break
                    delay(stepDelay)
                    val vol = (0.15f + 0.85f * (i / steps.toFloat())).coerceIn(0.15f, 1.0f)
                    runCatching { player.setVolume(vol, vol) }
                }
            }
        }

        if (settings.enableTtsAnnouncement && _ttsAvailable.value) {
            val phrase = if (isTransfer) {
                context.getString(R.string.tts_exit_transfer, stationName)
            } else {
                context.getString(R.string.tts_exit_final, stationName)
            }
            tts?.speak(phrase, TextToSpeech.QUEUE_ADD, null, "metro_exit_alarm")
        }
    }

    fun hasHeadphonesConnected(): Boolean {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.any { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_HEADSET -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        }
    }

    private fun vibratePulse(pattern: LongArray, repeat: Int) {
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, repeat))
    }

    fun release() {
        stopAlarm()
        tts?.shutdown()
        tts = null
    }
}
