import CoreLocation
import Foundation
import MetroShared
import SwiftUI

struct DeviceReadinessState {
    var missingLocationPermission: Bool = false
    var missingAlwaysLocation: Bool = false
    var missingNotificationPermission: Bool = false
    var locationServicesEnabled: Bool = true
    var motionDenied: Bool = false

    var issuesCount: Int {
        [
            missingLocationPermission,
            missingNotificationPermission,
            !locationServicesEnabled,
            motionDenied
        ].filter { $0 }.count
    }
}

enum MapSelectionHint {
    case origin
    case destination
}

@MainActor
final class MetroViewModel: ObservableObject {
    @Published var packs: [MetroCityPack] = []
    @Published var selectedPack: MetroCityPack?
    @Published var originStation: Station?
    @Published var destinationStation: Station?
    @Published var alternativePlans: [RoutePlan] = []
    @Published var selectedPlanIndex: Int = 0
    @Published var favoriteRoutes: [SavedRouteRecord] = []
    @Published var closedStationIds: Set<String> = []
    @Published var settings: RideAlertSettings
    @Published var themePreference: ThemePreference
    @Published var developerModeEnabled: Bool
    @Published var learnedFingerprintCount: Int = 0
    @Published var hasSavedTelemetryLogs: Bool = false
    @Published var isDetectingLocation: Bool = false
    @Published var deviceReadiness = DeviceReadinessState()
    @Published var selectedTab: Int = 0
    @Published var showTabsDuringRide: Bool = false
    @Published var mapSelectionHint: MapSelectionHint?
    @Published var noticeMessage: String?

    let database: MetroDatabase
    let preferences: PreferencesStore
    let telemetryLogger: RideTelemetryLogger
    let alarmController: AlarmController
    let rideCoordinator: RideCoordinator

    private let routePlanner = RoutePlanner()
    private let nearestStationFinder = NearestStationFinder()

    init() {
        do {
            database = try MetroDatabase()
            try? database.ensureDefaultPackLoaded()
        } catch {
            fatalError("Не удалось инициализировать SQLite базу: \(error)")
        }

        preferences = PreferencesStore()
        telemetryLogger = RideTelemetryLogger()
        alarmController = AlarmController()
        rideCoordinator = RideCoordinator(
            database: database,
            preferences: preferences,
            telemetryLogger: telemetryLogger,
            alarmController: alarmController
        )

        settings = preferences.loadAlertSettings()
        themePreference = preferences.loadThemePreference()
        developerModeEnabled = preferences.loadDeveloperModeEnabled()

        reloadData()
        refreshDeviceReadiness()
    }

    var computedPlan: RoutePlan? {
        guard !alternativePlans.isEmpty else { return nil }
        let idx = min(max(selectedPlanIndex, 0), alternativePlans.count - 1)
        return alternativePlans[idx]
    }

    var noRouteBecauseClosed: Bool {
        guard selectedPack != nil,
              let origin = originStation,
              let dest = destinationStation,
              origin.id != dest.id else { return false }
        return computedPlan == nil
    }

    func reloadData() {
        packs = (try? database.fetchCityPacks()) ?? []
        let savedPackId = preferences.loadSelectedPackId()
        let calibrated = (try? database.loadCalibratedPack(cityPackId: savedPackId))
            ?? packs.first(where: { $0.id == savedPackId })
            ?? packs.first

        selectedPack = calibrated
        if let pack = calibrated {
            preferences.saveSelectedPackId(pack.id)
            closedStationIds = (try? database.fetchClosedStationIds(cityPackId: pack.id)) ?? []
            favoriteRoutes = (try? database.fetchFavorites(cityPackId: pack.id)) ?? []
            learnedFingerprintCount = (try? database.fingerprintCount(cityPackId: pack.id)) ?? 0

            let oId = preferences.loadOriginId()
            let dId = preferences.loadDestinationId()
            originStation = pack.stations.first(where: { $0.id == oId }) ?? pack.stations.first
            destinationStation = pack.stations.first(where: { $0.id == dId }) ?? pack.stations.dropFirst().first
        } else {
            closedStationIds = []
            favoriteRoutes = []
            originStation = nil
            destinationStation = nil
        }

        hasSavedTelemetryLogs = telemetryLogger.hasSavedLogs()
        recomputeRoutes()
    }

    func recomputeRoutes() {
        guard let pack = selectedPack,
              let origin = originStation,
              let dest = destinationStation,
              origin.id != dest.id else {
            alternativePlans = []
            selectedPlanIndex = 0
            return
        }

        alternativePlans = routePlanner.findAlternativeRoutes(
            pack: pack,
            fromStationId: origin.id,
            toStationId: dest.id,
            closedStationIds: closedStationIds,
            maxRoutes: 3
        )
        if selectedPlanIndex >= alternativePlans.count {
            selectedPlanIndex = 0
        }
    }

    func selectPack(_ packId: String) {
        preferences.saveSelectedPackId(packId)
        selectedPlanIndex = 0
        reloadData()
    }

    func importPack(rawJson: String) {
        do {
            let pack = try database.importPack(rawJson: rawJson)
            preferences.saveSelectedPackId(pack.id)
            reloadData()
            showNotice("Загружен пакет: \(pack.name)")
        } catch {
            showNotice("Ошибка импорта: \(error.localizedDescription)")
        }
    }

    func setOrigin(_ station: Station) {
        guard !isStationEffectivelyClosed(station) else {
            showNotice("Станция «\(station.name)» закрыта на ремонт")
            return
        }
        originStation = station
        preferences.saveOriginId(station.id)
        selectedPlanIndex = 0
        recomputeRoutes()
    }

    func setDestination(_ station: Station) {
        guard !isStationEffectivelyClosed(station) else {
            showNotice("Станция «\(station.name)» закрыта на ремонт")
            return
        }
        destinationStation = station
        preferences.saveDestinationId(station.id)
        selectedPlanIndex = 0
        recomputeRoutes()
    }

    func handleMapStationTap(_ station: Station) {
        guard !isStationEffectivelyClosed(station) else {
            showNotice("Станция «\(station.name)» закрыта на ремонт")
            return
        }
        if let hint = mapSelectionHint {
            if hint == .origin { setOrigin(station) } else { setDestination(station) }
            mapSelectionHint = nil
            return
        }
        if originStation == nil {
            setOrigin(station)
        } else if destinationStation == nil || destinationStation?.id == originStation?.id {
            setDestination(station)
        } else {
            setDestination(station)
        }
    }

    func swapStations() {
        let oldOrigin = originStation
        originStation = destinationStation
        destinationStation = oldOrigin
        preferences.saveOriginId(originStation?.id)
        preferences.saveDestinationId(destinationStation?.id)
        selectedPlanIndex = 0
        recomputeRoutes()
    }

    func selectPlan(index: Int) {
        guard index >= 0 && index < alternativePlans.count else { return }
        selectedPlanIndex = index
    }

    func saveCurrentFavorite(title: String? = nil) {
        guard let pack = selectedPack,
              let origin = originStation,
              let dest = destinationStation,
              origin.id != dest.id else { return }
        let name = title?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false
            ? title!.trimmingCharacters(in: .whitespacesAndNewlines)
            : "\(origin.name) → \(dest.name)"
        try? database.saveFavorite(
            cityPackId: pack.id,
            title: name,
            originId: origin.id,
            destinationId: dest.id,
            preAlertStationsBefore: Int(settings.preAlertStationsBefore)
        )
        favoriteRoutes = (try? database.fetchFavorites(cityPackId: pack.id)) ?? []
        showNotice("Маршрут сохранён в избранное")
    }

    func applyFavorite(_ preset: SavedRouteRecord) {
        guard let pack = selectedPack else { return }
        originStation = pack.stations.first(where: { $0.id == preset.originStationId })
        destinationStation = pack.stations.first(where: { $0.id == preset.destinationStationId })
        preferences.saveOriginId(originStation?.id)
        preferences.saveDestinationId(destinationStation?.id)
        updatePreAlert(preset.preAlertStationsBefore)
        recomputeRoutes()
        showNotice("Выбран маршрут: \(preset.title)")
    }

    func deleteFavorite(_ preset: SavedRouteRecord) {
        try? database.deleteFavorite(id: preset.id)
        if let pack = selectedPack {
            favoriteRoutes = (try? database.fetchFavorites(cityPackId: pack.id)) ?? []
        }
        showNotice("Удалено из избранного")
    }

    func toggleStationClosed(_ stationId: String) {
        guard let pack = selectedPack else { return }
        let nextClosed = !closedStationIds.contains(stationId)
        try? database.setStationClosed(cityPackId: pack.id, stationId: stationId, closed: nextClosed)
        closedStationIds = (try? database.fetchClosedStationIds(cityPackId: pack.id)) ?? []
        recomputeRoutes()
    }

    func clearAllClosedStations() {
        guard let pack = selectedPack else { return }
        try? database.clearAllClosedStations(cityPackId: pack.id)
        closedStationIds = []
        recomputeRoutes()
        showNotice("Все закрытия станций сброшены")
    }

    func isStationEffectivelyClosed(_ station: Station) -> Bool {
        station.isClosedForRepair || closedStationIds.contains(station.id)
    }

    func updatePreAlert(_ stationsBefore: Int) {
        settings = RideAlertSettings(
            preAlertStationsBefore: Int32(min(max(stationsBefore, 0), 3)),
            outputMode: settings.outputMode,
            enableTtsAnnouncement: settings.enableTtsAnnouncement,
            autoContinueTransfer: settings.autoContinueTransfer
        )
        preferences.saveAlertSettings(settings)
    }

    func updateOutputMode(_ mode: AlarmOutputMode) {
        settings = RideAlertSettings(
            preAlertStationsBefore: settings.preAlertStationsBefore,
            outputMode: mode,
            enableTtsAnnouncement: settings.enableTtsAnnouncement,
            autoContinueTransfer: settings.autoContinueTransfer
        )
        preferences.saveAlertSettings(settings)
    }

    func updateTtsEnabled(_ enabled: Bool) {
        settings = RideAlertSettings(
            preAlertStationsBefore: settings.preAlertStationsBefore,
            outputMode: settings.outputMode,
            enableTtsAnnouncement: enabled,
            autoContinueTransfer: settings.autoContinueTransfer
        )
        preferences.saveAlertSettings(settings)
    }

    func updateAutoTransfer(_ enabled: Bool) {
        settings = RideAlertSettings(
            preAlertStationsBefore: settings.preAlertStationsBefore,
            outputMode: settings.outputMode,
            enableTtsAnnouncement: settings.enableTtsAnnouncement,
            autoContinueTransfer: enabled
        )
        preferences.saveAlertSettings(settings)
    }

    func setThemePreference(_ preference: ThemePreference) {
        themePreference = preference
        preferences.saveThemePreference(preference)
    }

    func setDeveloperModeEnabled(_ enabled: Bool) {
        developerModeEnabled = enabled
        preferences.saveDeveloperModeEnabled(enabled)
    }

    func detectNearestStation() {
        guard let pack = selectedPack else { return }
        isDetectingLocation = true
        rideCoordinator.collectors.requestCurrentLocation { [weak self] location in
            Task { @MainActor in
                guard let self else { return }
                self.isDetectingLocation = false
                guard let loc = location else {
                    self.showNotice("Не удалось получить координаты GPS")
                    return
                }
                if let match = self.nearestStationFinder.findNearest(
                    pack: pack,
                    lat: loc.coordinate.latitude,
                    lon: loc.coordinate.longitude,
                    maxDistanceMeters: 5_000.0
                ) {
                    self.setOrigin(match.station)
                    self.showNotice("Ближайшая станция: \(match.station.name) (~\(match.distanceMeters) м)")
                } else {
                    self.showNotice("Рядом нет станций выбранного города")
                }
            }
        }
    }

    func startRide(simulate: Bool = false) {
        guard let plan = computedPlan else {
            showNotice("Выберите маршрут для запуска")
            return
        }
        showTabsDuringRide = false
        rideCoordinator.startRide(plan: plan, settings: settings, simulate: simulate, isReplay: false)
        hasSavedTelemetryLogs = telemetryLogger.hasSavedLogs()
    }

    func replayLatestTelemetry() {
        guard let plan = computedPlan else {
            showNotice("Сначала выберите маршрут для реплея")
            return
        }
        showTabsDuringRide = false
        let started = rideCoordinator.replayLatestTelemetry(plan: plan, settings: settings)
        if !started {
            showNotice("Сохранённых JSONL-логов пока нет")
        }
    }

    func clearTelemetryLogs() {
        telemetryLogger.clearAllLogs()
        hasSavedTelemetryLogs = false
        showNotice("Логи телеметрии очищены")
    }

    func clearFingerprints() {
        guard let pack = selectedPack else { return }
        try? database.clearFingerprints(cityPackId: pack.id)
        learnedFingerprintCount = 0
        showNotice("Кэш радио-отпечатков очищен")
    }

    func testAlarm() {
        alarmController.triggerQuickTest(settings: settings)
    }

    func requestAllPermissions() {
        rideCoordinator.collectors.requestPermissions()
        alarmController.requestNotificationPermission { [weak self] _ in
            Task { @MainActor in
                self?.refreshDeviceReadiness()
            }
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { [weak self] in
            self?.refreshDeviceReadiness()
        }
    }

    func refreshDeviceReadiness() {
        alarmController.checkNotificationStatus()
        let locStatus = rideCoordinator.collectors.locationAuthorizationStatus
        deviceReadiness = DeviceReadinessState(
            missingLocationPermission: locStatus == .notDetermined || locStatus == .denied || locStatus == .restricted,
            missingAlwaysLocation: locStatus != .authorizedAlways,
            missingNotificationPermission: !alarmController.notificationsAuthorized,
            locationServicesEnabled: rideCoordinator.collectors.isLocationServicesEnabled,
            motionDenied: !rideCoordinator.collectors.isMotionAuthorized
        )
    }

    func showNotice(_ message: String) {
        noticeMessage = message
        Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            if noticeMessage == message {
                noticeMessage = nil
            }
        }
    }
}
