import AudioToolbox
import AVFoundation
import CoreHaptics
import Foundation
import MetroShared
import UserNotifications

final class AlarmController: NSObject, ObservableObject {
    @Published private(set) var notificationsAuthorized: Bool = false
    @Published private(set) var ttsAvailable: Bool = true

    private let center = UNUserNotificationCenter.current()
    private let synthesizer = AVSpeechSynthesizer()
    private var audioPlayer: AVAudioPlayer?
    private var hapticEngine: CHHapticEngine?
    private var crescendoTimer: Timer?
    private var hapticTimer: Timer?
    private var quickTestWorkItem: DispatchWorkItem?

    private enum Identifiers {
        static let categoryAlarm = "METRO_EXIT_ALARM"
        static let actionExit = "METRO_ACTION_EXIT"
        static let actionSnooze = "METRO_ACTION_SNOOZE"
        static let preAlert = "metro_pre_alert"
        static let exitAlarm = "metro_exit_alarm"
        static let backupEta = "metro_backup_eta"
    }

    override init() {
        super.init()
        configureCategories()
        checkNotificationStatus()
        ttsAvailable = AVSpeechSynthesisVoice(language: "ru-RU") != nil
        prepareHaptics()
    }

    private func configureCategories() {
        let exitAction = UNNotificationAction(
            identifier: Identifiers.actionExit,
            title: "Выхожу",
            options: [.foreground]
        )
        let snoozeAction = UNNotificationAction(
            identifier: Identifiers.actionSnooze,
            title: "Отложить 15 с",
            options: []
        )
        let alarmCategory = UNNotificationCategory(
            identifier: Identifiers.categoryAlarm,
            actions: [exitAction, snoozeAction],
            intentIdentifiers: [],
            options: [.customDismissAction]
        )
        center.setNotificationCategories([alarmCategory])
    }

    func requestNotificationPermission(completion: ((Bool) -> Void)? = nil) {
        center.requestAuthorization(options: [.alert, .sound, .badge]) { [weak self] granted, _ in
            DispatchQueue.main.async {
                self?.notificationsAuthorized = granted
                completion?(granted)
            }
        }
    }

    func checkNotificationStatus() {
        center.getNotificationSettings { [weak self] settings in
            DispatchQueue.main.async {
                self?.notificationsAuthorized = settings.authorizationStatus == .authorized ||
                    settings.authorizationStatus == .provisional ||
                    settings.authorizationStatus == .ephemeral
            }
        }
    }

    /// Резервное локальное уведомление по ETA на случай, если iOS выгрузит процесс в фоне.
    func scheduleBackupEtaNotification(stationName: String, inSeconds: Int, isTransfer: Bool) {
        center.removePendingNotificationRequests(withIdentifiers: [Identifiers.backupEta])
        let clampedSec = max(15, inSeconds)
        let content = UNMutableNotificationContent()
        content.title = isTransfer ? "Резервный сигнал: пересадка" : "Резервный сигнал: выход"
        content.body = "Расчётное время прибытия на станцию \(stationName). Откройте приложение, чтобы проверить позицию."
        content.sound = alarmNotificationSound()
        content.interruptionLevel = .timeSensitive
        content.categoryIdentifier = Identifiers.categoryAlarm

        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: TimeInterval(clampedSec), repeats: false)
        let req = UNNotificationRequest(identifier: Identifiers.backupEta, content: content, trigger: trigger)
        center.add(req)
    }

    func cancelBackupEtaNotification() {
        center.removePendingNotificationRequests(withIdentifiers: [Identifiers.backupEta])
    }

    func triggerPreAlert(
        stationName: String,
        stopsLeft: Int,
        isTransfer: Bool,
        settings: RideAlertSettings
    ) {
        let actionWord = isTransfer ? "пересадка" : "выход"
        let title = "Скоро \(actionWord): \(stationName)"
        let body = stopsLeft <= 1
            ? "Следующая станция — \(stationName)"
            : "Осталось: \(stopsLeft) ост."

        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.interruptionLevel = .timeSensitive

        let req = UNNotificationRequest(identifier: Identifiers.preAlert, content: content, trigger: nil)
        center.add(req)

        playHapticPulse(strong: false)

        if settings.enableTtsAnnouncement && ttsAvailable && hasHeadphonesConnected() {
            speak(body)
        }
    }

    func triggerExitAlarm(leg: RouteLeg, settings: RideAlertSettings) {
        let stationName = leg.targetStation.name
        let isTransfer: Bool
        let subtitle: String
        if let tr = leg.exitAction as? LegExitActionTransfer {
            isTransfer = true
            subtitle = "Пересадка на линию \(tr.targetLine.number) (\(tr.targetLine.name))"
        } else {
            isTransfer = false
            subtitle = "Конечная станция вашего маршрута"
        }

        let content = UNMutableNotificationContent()
        content.title = "Пора выходить: \(stationName)"
        content.body = subtitle
        content.sound = alarmNotificationSound()
        content.interruptionLevel = .timeSensitive
        content.categoryIdentifier = Identifiers.categoryAlarm

        let req = UNNotificationRequest(identifier: Identifiers.exitAlarm, content: content, trigger: nil)
        center.add(req)

        startVibrationAndAudio(stationName: stationName, isTransfer: isTransfer, settings: settings, crescendoSec: 8.0)
    }

    func triggerQuickTest(settings: RideAlertSettings) {
        stopAlarm()
        startVibrationAndAudio(stationName: "Тестовая станция", isTransfer: false, settings: settings, crescendoSec: 2.5)
        let work = DispatchWorkItem { [weak self] in
            self?.stopAlarm()
        }
        quickTestWorkItem = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 3.2, execute: work)
    }

    func stopAlarm() {
        quickTestWorkItem?.cancel()
        quickTestWorkItem = nil
        crescendoTimer?.invalidate()
        crescendoTimer = nil
        hapticTimer?.invalidate()
        hapticTimer = nil
        audioPlayer?.stop()
        audioPlayer = nil
        synthesizer.stopSpeaking(at: .immediate)
        center.removeDeliveredNotifications(withIdentifiers: [Identifiers.exitAlarm])
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    func hasHeadphonesConnected() -> Bool {
        let outputs = AVAudioSession.sharedInstance().currentRoute.outputs
        return outputs.contains { output in
            switch output.portType {
            case .headphones, .bluetoothA2DP, .bluetoothHFP, .bluetoothLE, .usbAudio:
                return true
            default:
                return false
            }
        }
    }

    private func startVibrationAndAudio(
        stationName: String,
        isTransfer: Bool,
        settings: RideAlertSettings,
        crescendoSec: TimeInterval
    ) {
        playHapticPulse(strong: true)
        hapticTimer?.invalidate()
        hapticTimer = Timer.scheduledTimer(withTimeInterval: 1.8, repeats: true) { [weak self] _ in
            self?.playHapticPulse(strong: true)
        }

        let headphones = hasHeadphonesConnected()
        let shouldPlaySound: Bool
        switch settings.outputMode {
        case .vibrationOnly:
            shouldPlaySound = false
        case .headphonesOrVibrationOnly:
            shouldPlaySound = headphones
        case .headphonesPreferredWithSpeakerFallback, .alwaysSpeakerAndVibration:
            shouldPlaySound = true
        default:
            shouldPlaySound = true
        }

        guard shouldPlaySound else { return }

        let session = AVAudioSession.sharedInstance()
        do {
            // Для категории .playback без наушников iOS автоматически выводит звук через динамик;
            // overrideOutputAudioPort(.speaker) и .defaultToSpeaker допустимы только для .playAndRecord.
            let options: AVAudioSession.CategoryOptions = [.duckOthers, .allowBluetoothA2DP]
            try session.setCategory(.playback, mode: .default, options: options)
            try session.setActive(true)
        } catch {
            // Продолжаем с тактильным откликом и уведомлением
        }

        if let url = Bundle.main.url(forResource: "alarm", withExtension: "wav"),
           let player = try? AVAudioPlayer(contentsOf: url) {
            player.numberOfLoops = -1
            player.volume = 0.15
            player.prepareToPlay()
            player.play()
            audioPlayer = player

            let steps = 16
            var currentStep = 0
            let stepInterval = max(0.1, crescendoSec / Double(steps))
            crescendoTimer?.invalidate()
            crescendoTimer = Timer.scheduledTimer(withTimeInterval: stepInterval, repeats: true) { [weak self] timer in
                guard let self, let player = self.audioPlayer else {
                    timer.invalidate()
                    return
                }
                currentStep += 1
                let vol = Float(min(1.0, 0.15 + 0.85 * (Double(currentStep) / Double(steps))))
                player.volume = vol
                if currentStep >= steps {
                    timer.invalidate()
                }
            }
        }

        if settings.enableTtsAnnouncement && ttsAvailable {
            let phrase = isTransfer
                ? "Прибываем на станцию \(stationName). Пора выходить на пересадку."
                : "Прибываем на станцию \(stationName). Пора выходить."
            speak(phrase)
        }
    }

    private func speak(_ text: String) {
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = AVSpeechSynthesisVoice(language: "ru-RU")
        utterance.rate = AVSpeechUtteranceDefaultSpeechRate
        synthesizer.speak(utterance)
    }

    private func alarmNotificationSound() -> UNNotificationSound {
        if Bundle.main.url(forResource: "alarm", withExtension: "wav") != nil {
            return UNNotificationSound(named: UNNotificationSoundName("alarm.wav"))
        }
        return .default
    }

    private func prepareHaptics() {
        guard CHHapticEngine.capabilitiesForHardware().supportsHaptics else { return }
        hapticEngine = try? CHHapticEngine()
        try? hapticEngine?.start()
    }

    private func playHapticPulse(strong: Bool) {
        guard CHHapticEngine.capabilitiesForHardware().supportsHaptics else {
            AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
            return
        }
        do {
            if hapticEngine == nil {
                hapticEngine = try CHHapticEngine()
            }
            try hapticEngine?.start()
            let intensity = CHHapticEventParameter(parameterID: .hapticIntensity, value: strong ? 1.0 : 0.7)
            let sharpness = CHHapticEventParameter(parameterID: .hapticSharpness, value: strong ? 0.8 : 0.5)
            let events = strong
                ? [
                    CHHapticEvent(eventType: .hapticContinuous, parameters: [intensity, sharpness], relativeTime: 0, duration: 0.45),
                    CHHapticEvent(eventType: .hapticContinuous, parameters: [intensity, sharpness], relativeTime: 0.65, duration: 0.45)
                ]
                : [
                    CHHapticEvent(eventType: .hapticContinuous, parameters: [intensity, sharpness], relativeTime: 0, duration: 0.22),
                    CHHapticEvent(eventType: .hapticContinuous, parameters: [intensity, sharpness], relativeTime: 0.34, duration: 0.22)
                ]
            let pattern = try CHHapticPattern(events: events, parameters: [])
            let player = try hapticEngine?.makePlayer(with: pattern)
            try player?.start(atTime: 0)
        } catch {
            AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
        }
    }
}
