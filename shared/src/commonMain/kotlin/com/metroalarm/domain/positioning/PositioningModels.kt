package com.metroalarm.domain.positioning

import com.metroalarm.domain.model.RouteLeg

enum class SignalType {
    WIFI_BSSID,
    CELL_ID
}

enum class MotionPhase {
    AT_STATION,
    ACCELERATING,
    CRUISING,
    BRAKING,
    TUNNEL_STOP
}

sealed interface MotionTransition {
    data class DepartedStation(val timestampMs: Long) : MotionTransition
    data class EnteredCruising(val timestampMs: Long) : MotionTransition
    data class EnteredBraking(val timestampMs: Long) : MotionTransition
    data class StoppedAtStation(val timestampMs: Long, val travelDurationMs: Long) : MotionTransition
    data class TunnelStopStarted(val timestampMs: Long) : MotionTransition
    data class TunnelStopEnded(val timestampMs: Long) : MotionTransition
}

data class RadioObservation(
    val type: SignalType,
    val identifier: String,
    val rssiDbm: Int,
    val timestampMs: Long
)

data class StationFingerprintProfile(
    val stationId: String,
    val wifiBssids: Map<String, Float>,
    val cellIds: Map<String, Float>
)

enum class PositionConfidence {
    HIGH,
    MEDIUM,
    LOW
}

enum class AlertStage {
    NONE,
    PRE_ALERT,
    EXIT_ALARM
}

enum class AlarmOutputMode {
    HEADPHONES_PREFERRED_WITH_SPEAKER_FALLBACK,
    ALWAYS_SPEAKER_AND_VIBRATION,
    HEADPHONES_OR_VIBRATION_ONLY,
    VIBRATION_ONLY
}

data class RideAlertSettings(
    val preAlertStationsBefore: Int = 1,
    val outputMode: AlarmOutputMode = AlarmOutputMode.HEADPHONES_PREFERRED_WITH_SPEAKER_FALLBACK,
    val enableTtsAnnouncement: Boolean = true,
    val autoContinueTransfer: Boolean = true
)

data class TrackingSnapshot(
    val leg: RouteLeg,
    val probabilities: List<Float>,
    val mostLikelyStationIndex: Int,
    val inTransitToNext: Boolean,
    val motionPhase: MotionPhase,
    val confidence: PositionConfidence,
    val alertStage: AlertStage,
    val estimatedSecondsRemaining: Int,
    val filteredOnboardApsCount: Int,
    val lastAnchorSource: String?,
    val elapsedEdgeSec: Int
) {
    val currentStationName: String
        get() = leg.stations.getOrNull(mostLikelyStationIndex)?.name.orEmpty()

    val stopsRemaining: Int
        get() = if (mostLikelyStationIndex >= leg.stations.lastIndex) 0
        else leg.stations.drop(mostLikelyStationIndex + 1).count { !it.isClosedForRepair }
}
