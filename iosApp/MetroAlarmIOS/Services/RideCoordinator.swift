import Combine
import Foundation
import MetroShared

struct RideSessionState {
    var isActive: Bool = false
    var isSimulating: Bool = false
    var plan: RoutePlan? = nil
    var currentLegIndex: Int = 0
    var settings: RideAlertSettings = RideAlertSettings(
        preAlertStationsBefore: 1,
        outputMode: .headphonesPreferredWithSpeakerFallback,
        enableTtsAnnouncement: true,
        autoContinueTransfer: true
    )
    var snapshot: TrackingSnapshot? = nil
    var awaitingTransferConfirmation: Bool = false
    var preAlertFiredForLeg: Bool = false
    var exitAlarmActive: Bool = false
    var snoozeUntilMs: Int64 = 0
    var completed: Bool = false
}

@MainActor
final class RideCoordinator: ObservableObject {
    @Published private(set) var state = RideSessionState()

    private let database: MetroDatabase
    private let preferences: PreferencesStore
    private let telemetryLogger: RideTelemetryLogger
    private let alarmController: AlarmController
    private let liveActivityManager = LiveActivityManager()
    private(set) var collectors: SensorCollectors!

    private var stopDetector = AccelerometerStopDetector(
        stopEnergyThreshold: 0.09,
        moveEnergyThreshold: 0.25,
        brakingPeakThreshold: 0.36,
        minMoveConfirmationMs: 2_500,
        minCruiseForBrakingMs: 22_000,
        minTravelBeforeStationMs: 25_000,
        minStationDwellMs: 10_000
    )
    private var barometerDetector = BarometerDetector(
        descentWindowMs: 60_000,
        descentDeltaThresholdHpa: 0.45,
        pulseWindowMs: 5_000,
        pulseDeltaThresholdHpa: 0.18,
        pulseCooldownMs: 25_000
    )
    private let alarmGate = AlarmGate()
    private var tracker: HybridPositionTracker?
    private var tickTimer: Timer?
    private var simulationTask: Task<Void, Never>?
    private var snoozeTask: Task<Void, Never>?
    private var transferAcknowledgedAtMs: Int64 = 0
    private var commandCancellable: AnyCancellable?

    init(
        database: MetroDatabase,
        preferences: PreferencesStore,
        telemetryLogger: RideTelemetryLogger,
        alarmController: AlarmController
    ) {
        self.database = database
        self.preferences = preferences
        self.telemetryLogger = telemetryLogger
        self.alarmController = alarmController

        collectors = SensorCollectors(
            onAccelSample: { [weak self] ax, ay, az, gx, gy, gz, ts in
                Task { @MainActor in
                    self?.onAccelerometerSample(ax: ax, ay: ay, az: az, gx: gx, gy: gy, gz: gz, timestampMs: ts)
                }
            },
            onPressureSample: { [weak self] hpa, ts in
                Task { @MainActor in
                    self?.onPressureSample(pressureHpa: hpa, timestampMs: ts)
                }
            },
            onGpsFix: { [weak self] lat, lon, acc, ts in
                Task { @MainActor in
                    self?.onGpsFix(lat: lat, lon: lon, accuracyM: acc, timestampMs: ts)
                }
            }
        )

        commandCancellable = NotificationCenter.default.publisher(for: .metroRideCommand)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] notification in
                guard let raw = notification.userInfo?["command"] as? String,
                      let cmd = MetroRideCommand(rawValue: raw) else { return }
                self?.handleLiveActivityCommand(cmd)
            }
    }

    private func handleLiveActivityCommand(_ cmd: MetroRideCommand) {
        switch cmd {
        case .stepForward: stepForwardOneStation()
        case .confirmTransfer: confirmTransferAndStartNextLeg()
        case .dismissAlarm: dismissAlarmAndAcknowledge()
        case .snoozeAlarm: snoozeAlarm(seconds: 15)
        case .stopRide: stopRide(markCompleted: false)
        }
    }

    func startRide(
        plan: RoutePlan,
        settings: RideAlertSettings,
        simulate: Bool = false,
        isReplay: Bool = false
    ) {
        simulationTask?.cancel()
        snoozeTask?.cancel()
        alarmGate.resetForNewLeg()
        stopDetector = makeStopDetector()
        barometerDetector = makeBarometerDetector()
        telemetryLogger.startNewSession(
            routeLabel: "\(plan.origin.name) -> \(plan.destination.name) (simulate=\(simulate), replay=\(isReplay))",
            isReplay: isReplay
        )

        guard let firstLeg = plan.legs.first else { return }
        let now = PlatformClock.shared.currentTimeMillis()
        let cityPackId = plan.cityPackId

        let newTracker = HybridPositionTracker(
            leg: firstLeg,
            settings: settings,
            stationProfiles: [:],
            movingApFilter: MovingApFilter(minContinuousMoveSpanMs: 75_000, minMoveSightingsForBlacklist: 3),
            fingerprintMatcher: RadioFingerprintMatcher(),
            onLearnRadioObservations: nil,
            onEdgeDurationObserved: { [weak self] fromId, toId, travelSec in
                try? self?.database.recordObservedEdgeDuration(
                    cityPackId: cityPackId,
                    fromStationId: fromId,
                    toStationId: toId,
                    observedTravelSec: Int(travelSec.intValue)
                )
            }
        )
        tracker = newTracker

        let initialSnapshot = newTracker.snapshot(nowMs: now)
        state = RideSessionState(
            isActive: true,
            isSimulating: simulate,
            plan: plan,
            currentLegIndex: 0,
            settings: settings,
            snapshot: initialSnapshot,
            awaitingTransferConfirmation: false,
            preAlertFiredForLeg: false,
            exitAlarmActive: false,
            snoozeUntilMs: 0,
            completed: false
        )

        if !simulate {
            collectors.start()
            scheduleBackupEta(for: initialSnapshot)
        }
        startTickLoop()
        syncLiveActivity()

        if simulate {
            launchSimulation(plan: plan, startLegIndex: 0)
        }
    }

    func onAccelerometerSample(
        ax: Float,
        ay: Float,
        az: Float,
        gx: Float,
        gy: Float,
        gz: Float,
        timestampMs: Int64
    ) {
        guard state.isActive, !state.isSimulating else { return }
        guard let transition = stopDetector.onSensorSample(
            ax: ax, ay: ay, az: az, gx: gx, gy: gy, gz: gz, timestampMs: timestampMs
        ) else { return }

        if state.awaitingTransferConfirmation {
            if state.settings.autoContinueTransfer,
               transition is MotionTransitionDepartedStation,
               timestampMs - transferAcknowledgedAtMs >= 35_000 {
                telemetryLogger.log(kind: "AUTO_TRANSFER", message: "Автопереход на следующую ветку по началу движения", timestampMs: timestampMs)
                confirmTransferAndStartNextLeg()
                if let snap = tracker?.onMotionTransition(transition: transition, nowMs: timestampMs) {
                    applySnapshot(snap, eventTsMs: timestampMs)
                }
            }
            return
        }

        telemetryLogger.log(kind: "MOTION", message: "\(transition)", timestampMs: timestampMs)
        if let snap = tracker?.onMotionTransition(transition: transition, nowMs: timestampMs) {
            applySnapshot(snap, eventTsMs: timestampMs)
        }
    }

    func onPressureSample(pressureHpa: Float, timestampMs: Int64) {
        guard state.isActive, !state.awaitingTransferConfirmation, !state.isSimulating else { return }
        guard let event = barometerDetector.onPressureSample(pressureHpa: pressureHpa, timestampMs: timestampMs) else { return }
        telemetryLogger.log(kind: "BAROMETER", message: "\(event)", timestampMs: timestampMs)
        if let snap = tracker?.onBarometerEvent(event: event, nowMs: timestampMs) {
            applySnapshot(snap, eventTsMs: timestampMs)
        }
    }

    func onGpsFix(lat: Double, lon: Double, accuracyM: Float, timestampMs: Int64) {
        guard state.isActive, !state.awaitingTransferConfirmation else { return }
        if let snap = tracker?.onGpsFix(lat: lat, lon: lon, accuracyMeters: accuracyM, nowMs: timestampMs) {
            applySnapshot(snap, eventTsMs: timestampMs)
        }
    }

    func correctStation(stationIndex: Int) {
        let now = PlatformClock.shared.currentTimeMillis()
        stopDetector.resetAtStation(timestampMs: now)
        guard let snap = tracker?.correctCurrentStation(stationIndex: Int32(stationIndex), nowMs: now) else { return }
        telemetryLogger.log(kind: "MANUAL_CALIBRATION", message: "station=\(snap.currentStationName)", timestampMs: now)
        applySnapshot(snap, eventTsMs: now)
    }

    func stepForwardOneStation() {
        guard let snap = state.snapshot else { return }
        let nextIdx = min(Int(snap.mostLikelyStationIndex) + 1, snap.leg.stations.count - 1)
        correctStation(stationIndex: nextIdx)
    }

    func dismissAlarmAndAcknowledge() {
        alarmController.stopAlarm()
        alarmController.cancelBackupEtaNotification()
        snoozeTask?.cancel()
        guard let plan = state.plan, state.currentLegIndex < plan.legs.count else { return }
        let leg = plan.legs[state.currentLegIndex]

        if leg.exitAction is LegExitActionTransfer {
            simulationTask?.cancel()
            let now = PlatformClock.shared.currentTimeMillis()
            transferAcknowledgedAtMs = now
            stopDetector.resetAtStation(timestampMs: now)
            alarmGate.acknowledgeForTransfer()
            state.exitAlarmActive = false
            state.snoozeUntilMs = 0
            state.awaitingTransferConfirmation = true
            syncLiveActivity()
        } else {
            alarmGate.acknowledgeFinalDestination()
            stopRide(markCompleted: true)
        }
    }

    func snoozeAlarm(seconds: Int = 15) {
        alarmController.stopAlarm()
        snoozeTask?.cancel()
        let realNow = PlatformClock.shared.currentTimeMillis()
        let snoozeUntil = realNow + Int64(seconds) * 1000
        alarmGate.snooze(seconds: Int32(seconds), realNowMs: realNow)
        state.exitAlarmActive = false
        state.snoozeUntilMs = snoozeUntil
        syncLiveActivity()

        snoozeTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(seconds) * 1_000_000_000)
            guard let self, !Task.isCancelled else { return }
            self.state.snoozeUntilMs = 0
            if self.state.isActive,
               !self.state.awaitingTransferConfirmation,
               let snap = self.state.snapshot,
               snap.alertStage == .exitAlarm {
                self.applySnapshot(snap, eventTsMs: PlatformClock.shared.currentTimeMillis())
            } else {
                self.syncLiveActivity()
            }
        }
    }

    func confirmTransferAndStartNextLeg() {
        guard let plan = state.plan else { return }
        let nextIndex = state.currentLegIndex + 1
        guard nextIndex < plan.legs.count else {
            stopRide(markCompleted: true)
            return
        }
        let nextLeg = plan.legs[nextIndex]
        let now = PlatformClock.shared.currentTimeMillis()
        snoozeTask?.cancel()
        alarmGate.resetForNewLeg()
        stopDetector.resetAtStation(timestampMs: now)
        tracker?.resetLeg(newLeg: nextLeg, profiles: [:], nowMs: now)

        let snap = tracker?.snapshot(nowMs: now)
        state.currentLegIndex = nextIndex
        state.snapshot = snap
        state.awaitingTransferConfirmation = false
        state.preAlertFiredForLeg = false
        state.exitAlarmActive = false
        state.snoozeUntilMs = 0
        if !state.isSimulating, let snap {
            scheduleBackupEta(for: snap)
        }
        syncLiveActivity()

        if state.isSimulating {
            launchSimulation(plan: plan, startLegIndex: nextIndex)
        }
    }

    func replayLatestTelemetry(plan: RoutePlan, settings: RideAlertSettings) -> Bool {
        let raw = telemetryLogger.readLatestLogText(maxLines: 300)
        guard !raw.isEmpty else { return false }
        startRide(plan: plan, settings: settings, simulate: true, isReplay: true)
        simulationTask?.cancel()
        simulationTask = Task { [weak self] in
            var simTime = PlatformClock.shared.currentTimeMillis()
            for line in raw.split(separator: "\n") {
                guard let self, !Task.isCancelled, self.state.isActive else { break }
                let transition: MotionTransition?
                if line.contains("DepartedStation") {
                    simTime += 5_000
                    transition = MotionTransitionDepartedStation(timestampMs: simTime)
                } else if line.contains("EnteredCruising") {
                    simTime += 15_000
                    transition = MotionTransitionEnteredCruising(timestampMs: simTime)
                } else if line.contains("EnteredBraking") {
                    simTime += 40_000
                    transition = MotionTransitionEnteredBraking(timestampMs: simTime)
                } else if line.contains("StoppedAtStation") {
                    simTime += 25_000
                    transition = MotionTransitionStoppedAtStation(timestampMs: simTime, travelDurationMs: 85_000)
                } else {
                    transition = nil
                }
                if let transition, let snap = self.tracker?.onMotionTransition(transition: transition, nowMs: simTime) {
                    self.applySnapshot(snap, eventTsMs: simTime)
                    try? await Task.sleep(nanoseconds: 700_000_000)
                }
            }
        }
        return true
    }

    func clearCompletedFlag() {
        if !state.isActive && state.completed {
            state = RideSessionState()
        }
    }

    func stopRide(markCompleted: Bool = false) {
        simulationTask?.cancel()
        simulationTask = nil
        snoozeTask?.cancel()
        snoozeTask = nil
        tickTimer?.invalidate()
        tickTimer = nil
        collectors.stop()
        alarmGate.resetForNewLeg()
        alarmController.stopAlarm()
        alarmController.cancelBackupEtaNotification()
        tracker = nil
        liveActivityManager.end()

        let previousPlan = state.plan
        state = RideSessionState(
            isActive: false,
            completed: markCompleted,
            plan: markCompleted ? previousPlan : nil
        )
    }

    private func applySnapshot(_ snap: TrackingSnapshot, eventTsMs: Int64) {
        guard state.isActive, !state.awaitingTransferConfirmation else { return }
        let realNow = PlatformClock.shared.currentTimeMillis()
        let action = alarmGate.evaluate(alertStage: snap.alertStage, realNowMs: realNow)

        switch action {
        case .triggerPreAlert:
            telemetryLogger.log(
                kind: "PRE_ALERT",
                message: "target=\(snap.leg.targetStation.name), stopsLeft=\(snap.stopsRemaining)",
                timestampMs: eventTsMs
            )
            alarmController.triggerPreAlert(
                stationName: snap.leg.targetStation.name,
                stopsLeft: Int(snap.stopsRemaining),
                isTransfer: snap.leg.exitAction is LegExitActionTransfer,
                settings: state.settings
            )
        case .triggerExitAlarm:
            telemetryLogger.log(
                kind: "EXIT_ALARM",
                message: "target=\(snap.leg.targetStation.name), phase=\(snap.motionPhase.name)",
                timestampMs: eventTsMs
            )
            alarmController.cancelBackupEtaNotification()
            alarmController.triggerExitAlarm(leg: snap.leg, settings: state.settings)
        default:
            break
        }

        state.snapshot = snap
        state.preAlertFiredForLeg = alarmGate.preAlertFiredForLeg
        state.exitAlarmActive = alarmGate.exitAlarmActive

        if !state.isSimulating && !state.exitAlarmActive && snap.estimatedSecondsRemaining > 0 {
            scheduleBackupEta(for: snap)
        }
        syncLiveActivity()
    }

    private func scheduleBackupEta(for snap: TrackingSnapshot) {
        alarmController.scheduleBackupEtaNotification(
            stationName: snap.leg.targetStation.name,
            inSeconds: Int(snap.estimatedSecondsRemaining),
            isTransfer: snap.leg.exitAction is LegExitActionTransfer
        )
    }

    private func startTickLoop() {
        tickTimer?.invalidate()
        var ticks = 0
        tickTimer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.state.isActive else { return }
                ticks += 1
                if self.state.snoozeUntilMs > 0 {
                    self.syncLiveActivity()
                }
                if ticks % 2 == 0, !self.state.awaitingTransferConfirmation, !self.state.isSimulating {
                    let now = PlatformClock.shared.currentTimeMillis()
                    if let snap = self.tracker?.onTick(nowMs: now) {
                        self.applySnapshot(snap, eventTsMs: now)
                    }
                }
            }
        }
    }

    private func syncLiveActivity() {
        liveActivityManager.startOrUpdate(
            state: state,
            developerModeEnabled: preferences.loadDeveloperModeEnabled()
        )
    }

    private func launchSimulation(plan: RoutePlan, startLegIndex: Int) {
        simulationTask?.cancel()
        simulationTask = Task { [weak self] in
            guard startLegIndex < plan.legs.count else { return }
            let leg = plan.legs[startLegIndex]
            let onboardAp = "aa:bb:cc:11:22:99"
            var simTime = PlatformClock.shared.currentTimeMillis()

            for edgeIdx in 0..<leg.edges.count {
                guard let self, !Task.isCancelled, self.state.isActive else { return }
                let nextStation = leg.stations[edgeIdx + 1]

                simTime += 5_000
                if let snap = self.tracker?.onMotionTransition(transition: MotionTransitionDepartedStation(timestampMs: simTime), nowMs: simTime) {
                    self.applySnapshot(snap, eventTsMs: simTime)
                }
                try? await Task.sleep(nanoseconds: 1_200_000_000)

                simTime += 35_000
                if let snap = self.tracker?.onMotionTransition(transition: MotionTransitionEnteredCruising(timestampMs: simTime), nowMs: simTime) {
                    self.applySnapshot(snap, eventTsMs: simTime)
                }
                if let snap = self.tracker?.onRadioObservations(
                    rawObservations: [RadioObservation(type: .wifiBssid, identifier: onboardAp, rssiDbm: -52, timestampMs: simTime)],
                    nowMs: simTime
                ) {
                    self.applySnapshot(snap, eventTsMs: simTime)
                }
                try? await Task.sleep(nanoseconds: 1_400_000_000)

                if edgeIdx == 0 && leg.edges.count > 1 {
                    simTime += 10_000
                    if let snap = self.tracker?.onMotionTransition(transition: MotionTransitionTunnelStopStarted(timestampMs: simTime), nowMs: simTime) {
                        self.applySnapshot(snap, eventTsMs: simTime)
                    }
                    try? await Task.sleep(nanoseconds: 800_000_000)
                    simTime += 5_000
                    if let snap = self.tracker?.onMotionTransition(transition: MotionTransitionTunnelStopEnded(timestampMs: simTime), nowMs: simTime) {
                        self.applySnapshot(snap, eventTsMs: simTime)
                    }
                    try? await Task.sleep(nanoseconds: 800_000_000)
                }

                simTime += 50_000
                if let snap = self.tracker?.onMotionTransition(transition: MotionTransitionEnteredBraking(timestampMs: simTime), nowMs: simTime) {
                    self.applySnapshot(snap, eventTsMs: simTime)
                }
                try? await Task.sleep(nanoseconds: 1_200_000_000)

                simTime += 25_000
                if let snap = self.tracker?.onMotionTransition(transition: MotionTransitionStoppedAtStation(timestampMs: simTime, travelDurationMs: 115_000), nowMs: simTime) {
                    self.applySnapshot(snap, eventTsMs: simTime)
                }
                if let snap = self.tracker?.onRadioObservations(
                    rawObservations: [
                        RadioObservation(type: .wifiBssid, identifier: onboardAp, rssiDbm: -53, timestampMs: simTime),
                        RadioObservation(type: .wifiBssid, identifier: "st:\(nextStation.id):ap1", rssiDbm: -60, timestampMs: simTime)
                    ],
                    nowMs: simTime
                ) {
                    self.applySnapshot(snap, eventTsMs: simTime)
                }
                try? await Task.sleep(nanoseconds: 1_300_000_000)
            }
        }
    }

    private func makeStopDetector() -> AccelerometerStopDetector {
        AccelerometerStopDetector(
            stopEnergyThreshold: 0.09,
            moveEnergyThreshold: 0.25,
            brakingPeakThreshold: 0.36,
            minMoveConfirmationMs: 2_500,
            minCruiseForBrakingMs: 22_000,
            minTravelBeforeStationMs: 25_000,
            minStationDwellMs: 10_000
        )
    }

    private func makeBarometerDetector() -> BarometerDetector {
        BarometerDetector(
            descentWindowMs: 60_000,
            descentDeltaThresholdHpa: 0.45,
            pulseWindowMs: 5_000,
            pulseDeltaThresholdHpa: 0.18,
            pulseCooldownMs: 25_000
        )
    }
}
