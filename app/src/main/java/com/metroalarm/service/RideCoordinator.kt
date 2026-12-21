package com.metroalarm.service

import com.metroalarm.domain.positioning.SignalType
import com.metroalarm.data.repository.CityPackRepository
import com.metroalarm.data.repository.FingerprintRepository
import com.metroalarm.data.telemetry.RideTelemetryLogger
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.model.RoutePlan
import com.metroalarm.domain.positioning.AccelerometerStopDetector
import com.metroalarm.domain.positioning.AlarmAction
import com.metroalarm.domain.positioning.AlarmGate
import com.metroalarm.domain.positioning.AlertStage
import com.metroalarm.domain.positioning.BarometerDetector
import com.metroalarm.domain.positioning.HybridPositionTracker
import com.metroalarm.domain.positioning.MotionTransition
import com.metroalarm.domain.positioning.RadioObservation
import com.metroalarm.domain.positioning.RideAlertSettings
import com.metroalarm.domain.positioning.StationFingerprintProfile
import com.metroalarm.domain.positioning.TrackingSnapshot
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

data class RideSessionState(
    val isActive: Boolean = false,
    val isSimulating: Boolean = false,
    val plan: RoutePlan? = null,
    val currentLegIndex: Int = 0,
    val settings: RideAlertSettings = RideAlertSettings(),
    val snapshot: TrackingSnapshot? = null,
    val awaitingTransferConfirmation: Boolean = false,
    val preAlertFiredForLeg: Boolean = false,
    val exitAlarmActive: Boolean = false,
    val snoozeUntilMs: Long = 0L,
    val completed: Boolean = false
)

class RideCoordinator(
    private val cityPackRepository: CityPackRepository,
    private val fingerprintRepository: FingerprintRepository,
    private val telemetryLogger: RideTelemetryLogger,
    private val alarmController: AlarmController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(RideSessionState())
    val state: StateFlow<RideSessionState> = _state.asStateFlow()

    private var stopDetector = AccelerometerStopDetector()
    private var barometerDetector = BarometerDetector()
    private val alarmGate = AlarmGate()
    private var tracker: HybridPositionTracker? = null
    private var profiles: Map<String, StationFingerprintProfile> = emptyMap()
    private var simulationJob: Job? = null
    private var snoozeJob: Job? = null
    private var transferAcknowledgedAtMs: Long = 0L

    fun startRide(
        plan: RoutePlan,
        settings: RideAlertSettings,
        simulate: Boolean = false,
        isReplay: Boolean = false
    ) {
        simulationJob?.cancel()
        snoozeJob?.cancel()
        alarmGate.resetForNewLeg()
        stopDetector = AccelerometerStopDetector()
        barometerDetector = BarometerDetector()
        telemetryLogger.startNewSession(
            "${plan.origin.name} -> ${plan.destination.name} (simulate=$simulate, replay=$isReplay)",
            isReplay = isReplay
        )

        val firstLeg = plan.legs.firstOrNull() ?: return
        val now = System.currentTimeMillis()

        val newTracker = HybridPositionTracker(
            leg = firstLeg,
            settings = settings,
            stationProfiles = profiles,
            onLearnRadioObservations = { stationId, obs ->
                scope.launch(Dispatchers.IO) {
                    fingerprintRepository.learnStationObservations(plan.cityPackId, stationId, obs)
                }
            },
            onEdgeDurationObserved = { fromId, toId, travelSec ->
                scope.launch(Dispatchers.IO) {
                    cityPackRepository.recordObservedEdgeDuration(plan.cityPackId, fromId, toId, travelSec)
                }
            }
        )
        tracker = newTracker

        _state.value = RideSessionState(
            isActive = true,
            isSimulating = simulate,
            plan = plan,
            currentLegIndex = 0,
            settings = settings,
            snapshot = newTracker.snapshot(now),
            awaitingTransferConfirmation = false,
            preAlertFiredForLeg = false,
            exitAlarmActive = false,
            completed = false
        )

        scope.launch(Dispatchers.IO) {
            profiles = fingerprintRepository.loadStationProfiles(plan.cityPackId)
            tracker?.updateProfiles(profiles)
        }

        if (simulate) {
            launchSimulation(plan)
        }
    }

    fun onAccelerometerSample(
        ax: Float,
        ay: Float,
        az: Float,
        gx: Float,
        gy: Float,
        gz: Float,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val current = _state.value
        if (!current.isActive || current.isSimulating) return

        val transition = stopDetector.onSensorSample(ax, ay, az, gx, gy, gz, timestampMs) ?: return

        if (current.awaitingTransferConfirmation) {
            if (current.settings.autoContinueTransfer &&
                transition is MotionTransition.DepartedStation &&
                timestampMs - transferAcknowledgedAtMs >= 35_000L
            ) {
                telemetryLogger.log("AUTO_TRANSFER", "Автопереход на следующую ветку по началу движения", timestampMs)
                confirmTransferAndStartNextLeg()
                val snap = tracker?.onMotionTransition(transition, timestampMs) ?: return
                applySnapshot(snap, timestampMs)
            }
            return
        }

        telemetryLogger.log("MOTION", transition.toString(), timestampMs)
        val snap = tracker?.onMotionTransition(transition, timestampMs) ?: return
        applySnapshot(snap, timestampMs)
    }

    fun onPressureSample(pressureHpa: Float, timestampMs: Long = System.currentTimeMillis()) {
        val current = _state.value
        if (!current.isActive || current.awaitingTransferConfirmation || current.isSimulating) return
        val event = barometerDetector.onPressureSample(pressureHpa, timestampMs) ?: return
        telemetryLogger.log("BAROMETER", event.toString(), timestampMs)
        val snap = tracker?.onBarometerEvent(event, timestampMs) ?: return
        applySnapshot(snap, timestampMs)
    }

    fun onRadioObservations(observations: List<RadioObservation>, timestampMs: Long = System.currentTimeMillis()) {
        val current = _state.value
        if (!current.isActive || current.awaitingTransferConfirmation) return
        val snap = tracker?.onRadioObservations(observations, timestampMs) ?: return
        if (observations.isNotEmpty()) {
            telemetryLogger.log(
                "RADIO",
                "obs=${observations.size}, filteredOnboard=${snap.filteredOnboardApsCount}, station=${snap.currentStationName}",
                timestampMs
            )
        }
        applySnapshot(snap, timestampMs)
    }

    fun onGpsFix(lat: Double, lon: Double, accuracyM: Float, timestampMs: Long = System.currentTimeMillis()) {
        val current = _state.value
        if (!current.isActive || current.awaitingTransferConfirmation) return
        val snap = tracker?.onGpsFix(lat, lon, accuracyM, timestampMs) ?: return
        applySnapshot(snap, timestampMs)
    }

    fun onTimerTick(timestampMs: Long = System.currentTimeMillis()) {
        val current = _state.value
        if (!current.isActive || current.awaitingTransferConfirmation || current.isSimulating) return
        val snap = tracker?.onTick(timestampMs) ?: return
        applySnapshot(snap, timestampMs)
    }

    fun correctStation(stationIndex: Int) {
        val now = System.currentTimeMillis()
        stopDetector.resetAtStation(now)
        val snap = tracker?.correctCurrentStation(stationIndex, now) ?: return
        telemetryLogger.log("MANUAL_CALIBRATION", "station=${snap.currentStationName}", now)
        applySnapshot(snap, now)
    }

    fun stepForwardOneStation() {
        val snap = _state.value.snapshot ?: return
        val nextIdx = (snap.mostLikelyStationIndex + 1).coerceAtMost(snap.leg.stations.lastIndex)
        correctStation(nextIdx)
    }

    fun dismissAlarmAndAcknowledge() {
        alarmController.stopAlarm()
        snoozeJob?.cancel()
        val current = _state.value
        val plan = current.plan ?: return
        val leg = plan.legs.getOrNull(current.currentLegIndex) ?: return

        when (leg.exitAction) {
            is LegExitAction.Transfer -> {
                simulationJob?.cancel()
                val now = System.currentTimeMillis()
                transferAcknowledgedAtMs = now
                stopDetector.resetAtStation(now)
                alarmGate.acknowledgeForTransfer()
                _state.value = current.copy(
                    exitAlarmActive = false,
                    snoozeUntilMs = 0L,
                    awaitingTransferConfirmation = true
                )
            }
            LegExitAction.FinalDestination -> {
                alarmGate.acknowledgeFinalDestination()
                stopRide(markCompleted = true)
            }
        }
    }

    fun snoozeAlarm(seconds: Int = 15) {
        alarmController.stopAlarm()
        snoozeJob?.cancel()
        val realNow = System.currentTimeMillis()
        val snoozeUntil = realNow + seconds * 1000L
        alarmGate.snooze(seconds, realNow)
        _state.value = _state.value.copy(
            exitAlarmActive = false,
            snoozeUntilMs = snoozeUntil
        )

        snoozeJob = scope.launch {
            delay(seconds * 1000L)
            val cur = _state.value
            val snap = cur.snapshot ?: return@launch
            if (cur.isActive &&
                !cur.awaitingTransferConfirmation &&
                snap.alertStage == AlertStage.EXIT_ALARM
            ) {
                _state.value = cur.copy(snoozeUntilMs = 0L)
                applySnapshot(snap, System.currentTimeMillis())
            } else {
                _state.value = cur.copy(snoozeUntilMs = 0L)
            }
        }
    }

    fun confirmTransferAndStartNextLeg() {
        val current = _state.value
        val plan = current.plan ?: return
        val nextIndex = current.currentLegIndex + 1
        val nextLeg = plan.legs.getOrNull(nextIndex)
        if (nextLeg == null) {
            stopRide(markCompleted = true)
            return
        }

        val now = System.currentTimeMillis()
        snoozeJob?.cancel()
        alarmGate.resetForNewLeg()
        stopDetector.resetAtStation(now)
        tracker?.resetLeg(nextLeg, profiles, now)

        _state.value = current.copy(
            currentLegIndex = nextIndex,
            snapshot = tracker?.snapshot(now),
            awaitingTransferConfirmation = false,
            preAlertFiredForLeg = false,
            exitAlarmActive = false,
            snoozeUntilMs = 0L
        )

        if (current.isSimulating) {
            launchSimulation(plan, startLegIndex = nextIndex)
        }
    }

    fun replayLatestTelemetry(plan: RoutePlan, settings: RideAlertSettings): Boolean {
        val raw = telemetryLogger.readLatestLogText(300)
        if (raw.isBlank()) return false
        startRide(plan, settings, simulate = true, isReplay = true)
        simulationJob?.cancel()
        simulationJob = scope.launch {
            val lines = raw.lineSequence().toList()
            var simTime = System.currentTimeMillis()
            for (line in lines) {
                if (!isActive || !_state.value.isActive) break
                val transition = when {
                    line.contains("DepartedStation") -> {
                        simTime += 5_000L
                        MotionTransition.DepartedStation(simTime)
                    }
                    line.contains("EnteredCruising") -> {
                        simTime += 15_000L
                        MotionTransition.EnteredCruising(simTime)
                    }
                    line.contains("EnteredBraking") -> {
                        simTime += 40_000L
                        MotionTransition.EnteredBraking(simTime)
                    }
                    line.contains("StoppedAtStation") -> {
                        simTime += 25_000L
                        MotionTransition.StoppedAtStation(simTime, 85_000L)
                    }
                    else -> null
                }
                if (transition != null) {
                    tracker?.onMotionTransition(transition, simTime)?.let { applySnapshot(it, simTime) }
                    delay(700L)
                }
            }
        }
        return true
    }

    fun clearCompletedFlag() {
        val cur = _state.value
        if (!cur.isActive && cur.completed) {
            _state.value = RideSessionState()
        }
    }

    fun stopRide(markCompleted: Boolean = false) {
        simulationJob?.cancel()
        simulationJob = null
        snoozeJob?.cancel()
        snoozeJob = null
        alarmGate.resetForNewLeg()
        alarmController.stopAlarm()
        tracker = null
        _state.value = RideSessionState(
            isActive = false,
            completed = markCompleted,
            plan = if (markCompleted) _state.value.plan else null
        )
    }

    private fun applySnapshot(snap: TrackingSnapshot, eventTsMs: Long) {
        val current = _state.value
        if (!current.isActive || current.awaitingTransferConfirmation) return

        val realNowMs = System.currentTimeMillis()
        when (alarmGate.evaluate(snap.alertStage, realNowMs)) {
            AlarmAction.TRIGGER_PRE_ALERT -> {
                telemetryLogger.log(
                    "PRE_ALERT",
                    "target=${snap.leg.targetStation.name}, stopsLeft=${snap.stopsRemaining}",
                    eventTsMs
                )
                alarmController.triggerPreAlert(
                    stationName = snap.leg.targetStation.name,
                    stopsLeft = snap.stopsRemaining,
                    isTransfer = snap.leg.exitAction is LegExitAction.Transfer,
                    settings = current.settings
                )
            }

            AlarmAction.TRIGGER_EXIT_ALARM -> {
                telemetryLogger.log(
                    "EXIT_ALARM",
                    "target=${snap.leg.targetStation.name}, phase=${snap.motionPhase}",
                    eventTsMs
                )
                alarmController.triggerExitAlarm(
                    leg = snap.leg,
                    settings = current.settings
                )
            }

            AlarmAction.NONE -> Unit
        }

        _state.value = current.copy(
            snapshot = snap,
            preAlertFiredForLeg = alarmGate.preAlertFiredForLeg,
            exitAlarmActive = alarmGate.exitAlarmActive
        )
    }

    private fun launchSimulation(plan: RoutePlan, startLegIndex: Int = 0) {
        simulationJob?.cancel()
        simulationJob = scope.launch {
            val leg = plan.legs.getOrNull(startLegIndex) ?: return@launch
            val onboardAp = "aa:bb:cc:11:22:99"
            var simTime = System.currentTimeMillis()

            for (edgeIdx in leg.edges.indices) {
                if (!isActive || !_state.value.isActive) return@launch
                val currentStation = leg.stations[edgeIdx]
                val nextStation = leg.stations[edgeIdx + 1]

                // Отправляемся со станции
                simTime += 5_000L
                val departed = tracker?.onMotionTransition(MotionTransition.DepartedStation(simTime), simTime)
                departed?.let { applySnapshot(it, simTime) }
                delay(1_200L)

                // Едем по перегону + имитируем бортовой Wi-Fi (который фильтр должен отсечь!)
                simTime += 35_000L
                val cruising = tracker?.onMotionTransition(MotionTransition.EnteredCruising(simTime), simTime)
                cruising?.let { applySnapshot(it, simTime) }
                val moveRadio = tracker?.onRadioObservations(
                    listOf(RadioObservation(SignalType.WIFI_BSSID, onboardAp, -52, simTime)),
                    simTime
                )
                moveRadio?.let { applySnapshot(it, simTime) }
                delay(1_400L)

                // На первом перегоне имитируем короткую остановку в тоннеле (не должна считать станцию)
                if (edgeIdx == 0 && leg.edges.size > 1) {
                    simTime += 10_000L
                    tracker?.onMotionTransition(MotionTransition.TunnelStopStarted(simTime), simTime)
                        ?.let { applySnapshot(it, simTime) }
                    delay(800L)
                    simTime += 5_000L
                    tracker?.onMotionTransition(MotionTransition.TunnelStopEnded(simTime), simTime)
                        ?.let { applySnapshot(it, simTime) }
                    delay(800L)
                }

                // Торможение перед следующей станцией
                simTime += 50_000L
                val braking = tracker?.onMotionTransition(MotionTransition.EnteredBraking(simTime), simTime)
                braking?.let { applySnapshot(it, simTime) }
                delay(1_200L)

                // Остановка на платформе
                simTime += 25_000L
                val stopped = tracker?.onMotionTransition(
                    MotionTransition.StoppedAtStation(simTime, travelDurationMs = 115_000L),
                    simTime
                )
                stopped?.let { applySnapshot(it, simTime) }

                // На платформе тоже виден бортовой Wi-Fi + уникальный Wi-Fi станции
                val stationRadio = tracker?.onRadioObservations(
                    listOf(
                        RadioObservation(SignalType.WIFI_BSSID, onboardAp, -53, simTime),
                        RadioObservation(SignalType.WIFI_BSSID, "st:${nextStation.id}:ap1", -60, simTime)
                    ),
                    simTime
                )
                stationRadio?.let { applySnapshot(it, simTime) }
                delay(1_300L)
            }
        }
    }
}
