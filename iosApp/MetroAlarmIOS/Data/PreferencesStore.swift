import Foundation
import MetroShared

final class PreferencesStore {
    private let defaults = UserDefaults.standard

    static let defaultPackId = "ru_spb_metro"
    static let defaultOriginId = "l1_devyatkino"
    static let defaultDestinationId = "l2_nevsky"

    private enum Keys {
        static let preAlert = "pre_alert_stations_before"
        static let outputMode = "alarm_output_mode"
        static let ttsEnabled = "tts_enabled"
        static let autoTransfer = "auto_continue_transfer"
        static let selectedPackId = "selected_pack_id"
        static let originId = "origin_station_id"
        static let destinationId = "destination_station_id"
        static let developerMode = "developer_mode_enabled"
        static let themePreference = "theme_preference"
    }

    func loadAlertSettings() -> RideAlertSettings {
        let rawPreAlert = defaults.object(forKey: Keys.preAlert) != nil
            ? defaults.integer(forKey: Keys.preAlert)
            : 1
        let preAlert = Int32(min(max(rawPreAlert, 0), 3))

        let modeName = defaults.string(forKey: Keys.outputMode)
        let outputMode = alarmOutputMode(from: modeName)

        let ttsEnabled = defaults.object(forKey: Keys.ttsEnabled) != nil
            ? defaults.bool(forKey: Keys.ttsEnabled)
            : true
        let autoTransfer = defaults.object(forKey: Keys.autoTransfer) != nil
            ? defaults.bool(forKey: Keys.autoTransfer)
            : true

        return RideAlertSettings(
            preAlertStationsBefore: preAlert,
            outputMode: outputMode,
            enableTtsAnnouncement: ttsEnabled,
            autoContinueTransfer: autoTransfer
        )
    }

    func saveAlertSettings(_ settings: RideAlertSettings) {
        defaults.set(min(max(Int(settings.preAlertStationsBefore), 0), 3), forKey: Keys.preAlert)
        defaults.set(settings.outputMode.name, forKey: Keys.outputMode)
        defaults.set(settings.enableTtsAnnouncement, forKey: Keys.ttsEnabled)
        defaults.set(settings.autoContinueTransfer, forKey: Keys.autoTransfer)
    }

    func loadSelectedPackId() -> String {
        defaults.string(forKey: Keys.selectedPackId) ?? Self.defaultPackId
    }

    func saveSelectedPackId(_ packId: String) {
        defaults.set(packId, forKey: Keys.selectedPackId)
    }

    func loadOriginId() -> String? {
        if defaults.object(forKey: Keys.originId) != nil {
            return defaults.string(forKey: Keys.originId)
        }
        return Self.defaultOriginId
    }

    func saveOriginId(_ stationId: String?) {
        defaults.set(stationId, forKey: Keys.originId)
    }

    func loadDestinationId() -> String? {
        if defaults.object(forKey: Keys.destinationId) != nil {
            return defaults.string(forKey: Keys.destinationId)
        }
        return Self.defaultDestinationId
    }

    func saveDestinationId(_ stationId: String?) {
        defaults.set(stationId, forKey: Keys.destinationId)
    }

    func loadDeveloperModeEnabled() -> Bool {
        defaults.bool(forKey: Keys.developerMode)
    }

    func saveDeveloperModeEnabled(_ enabled: Bool) {
        defaults.set(enabled, forKey: Keys.developerMode)
    }

    func loadThemePreference() -> ThemePreference {
        let raw = defaults.string(forKey: Keys.themePreference) ?? ThemePreference.system.rawValue
        return ThemePreference(rawValue: raw) ?? .system
    }

    func saveThemePreference(_ preference: ThemePreference) {
        defaults.set(preference.rawValue, forKey: Keys.themePreference)
    }

    private func alarmOutputMode(from name: String?) -> AlarmOutputMode {
        switch name {
        case AlarmOutputMode.alwaysSpeakerAndVibration.name:
            return .alwaysSpeakerAndVibration
        case AlarmOutputMode.headphonesOrVibrationOnly.name:
            return .headphonesOrVibrationOnly
        case AlarmOutputMode.vibrationOnly.name:
            return .vibrationOnly
        default:
            return .headphonesPreferredWithSpeakerFallback
        }
    }
}
