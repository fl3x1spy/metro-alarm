package com.metroalarm.data.preferences

import android.content.Context
import com.metroalarm.domain.positioning.AlarmOutputMode
import com.metroalarm.domain.positioning.RideAlertSettings
import com.metroalarm.ui.theme.ThemePreference

class PreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAlertSettings(): RideAlertSettings {
        val preAlert = prefs.getInt(KEY_PRE_ALERT, 1).coerceIn(0, 3)
        val modeName = prefs.getString(KEY_OUTPUT_MODE, null)
        val outputMode = runCatching {
            if (modeName != null) AlarmOutputMode.valueOf(modeName)
            else AlarmOutputMode.HEADPHONES_PREFERRED_WITH_SPEAKER_FALLBACK
        }.getOrDefault(AlarmOutputMode.HEADPHONES_PREFERRED_WITH_SPEAKER_FALLBACK)
        val ttsEnabled = prefs.getBoolean(KEY_TTS_ENABLED, true)
        val autoTransfer = prefs.getBoolean(KEY_AUTO_TRANSFER, true)
        return RideAlertSettings(
            preAlertStationsBefore = preAlert,
            outputMode = outputMode,
            enableTtsAnnouncement = ttsEnabled,
            autoContinueTransfer = autoTransfer
        )
    }

    fun saveAlertSettings(settings: RideAlertSettings) {
        prefs.edit()
            .putInt(KEY_PRE_ALERT, settings.preAlertStationsBefore.coerceIn(0, 3))
            .putString(KEY_OUTPUT_MODE, settings.outputMode.name)
            .putBoolean(KEY_TTS_ENABLED, settings.enableTtsAnnouncement)
            .putBoolean(KEY_AUTO_TRANSFER, settings.autoContinueTransfer)
            .apply()
    }

    fun loadSelectedPackId(): String =
        prefs.getString(KEY_SELECTED_PACK_ID, DEFAULT_PACK_ID) ?: DEFAULT_PACK_ID

    fun saveSelectedPackId(packId: String) {
        prefs.edit().putString(KEY_SELECTED_PACK_ID, packId).apply()
    }

    fun loadOriginId(): String? =
        if (prefs.contains(KEY_ORIGIN_ID)) prefs.getString(KEY_ORIGIN_ID, null)
        else DEFAULT_ORIGIN_ID

    fun saveOriginId(stationId: String?) {
        prefs.edit().putString(KEY_ORIGIN_ID, stationId).apply()
    }

    fun loadDestinationId(): String? =
        if (prefs.contains(KEY_DESTINATION_ID)) prefs.getString(KEY_DESTINATION_ID, null)
        else DEFAULT_DESTINATION_ID

    fun saveDestinationId(stationId: String?) {
        prefs.edit().putString(KEY_DESTINATION_ID, stationId).apply()
    }

    fun loadDeveloperModeEnabled(): Boolean =
        prefs.getBoolean(KEY_DEVELOPER_MODE, false)

    fun saveDeveloperModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEVELOPER_MODE, enabled).apply()
    }

    fun loadThemePreference(): ThemePreference {
        val raw = prefs.getString(KEY_THEME_PREFERENCE, ThemePreference.SYSTEM.name)
        return runCatching {
            ThemePreference.valueOf(raw ?: ThemePreference.SYSTEM.name)
        }.getOrDefault(ThemePreference.SYSTEM)
    }

    fun saveThemePreference(preference: ThemePreference) {
        prefs.edit().putString(KEY_THEME_PREFERENCE, preference.name).apply()
    }

    companion object {
        private const val PREFS_NAME = "metro_prefs"
        private const val KEY_PRE_ALERT = "pre_alert_stations_before"
        private const val KEY_OUTPUT_MODE = "alarm_output_mode"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_AUTO_TRANSFER = "auto_continue_transfer"
        private const val KEY_SELECTED_PACK_ID = "selected_pack_id"
        private const val KEY_ORIGIN_ID = "origin_station_id"
        private const val KEY_DESTINATION_ID = "destination_station_id"
        private const val KEY_DEVELOPER_MODE = "developer_mode_enabled"
        private const val KEY_THEME_PREFERENCE = "theme_preference"

        const val DEFAULT_PACK_ID = "ru_spb_metro"
        const val DEFAULT_ORIGIN_ID = "l1_devyatkino"
        const val DEFAULT_DESTINATION_ID = "l2_nevsky"
    }
}
