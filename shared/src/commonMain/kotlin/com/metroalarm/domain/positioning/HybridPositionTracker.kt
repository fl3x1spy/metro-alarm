package com.metroalarm.domain.positioning

import com.metroalarm.domain.currentTimeMillis
import com.metroalarm.domain.model.RouteLeg
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Гибридный движок подземного позиционирования.
 *
 * Объединяет:
 * 1. Вектор вероятностей по станциям текущей ветки маршрута P(S_i).
 * 2. Инерциальный счётчик остановок/торможений (акселерометр).
 * 3. Временную модель перегонов (с защитой от зависания при пропуске остановки).
 * 4. Очищенные радио-якоря (Cell-ID + стационарные Wi-Fi BSSID через MovingApFilter;
 *    на iOS недоступны из-за ограничений ОС, остаётся задел под BLE/iBeacon).
 * 5. Наземный GPS на открытых станциях (например, Девяткино, Парнас, Купчино, Рыбацкое, Шушары).
 */
class HybridPositionTracker(
    private var leg: RouteLeg,
    private val settings: RideAlertSettings = RideAlertSettings(),
    private var stationProfiles: Map<String, StationFingerprintProfile> = emptyMap(),
    private val movingApFilter: MovingApFilter = MovingApFilter(),
    private val fingerprintMatcher: RadioFingerprintMatcher = RadioFingerprintMatcher(),
    private val onLearnRadioObservations: ((stationId: String, observations: List<RadioObservation>) -> Unit)? = null,
    private val onEdgeDurationObserved: ((fromId: String, toId: String, travelSec: Int) -> Unit)? = null
) {
    private var probabilities = FloatArray(leg.stations.size).apply {
        if (isNotEmpty()) this[0] = 1.0f
    }

    private var motionPhase: MotionPhase = MotionPhase.AT_STATION
    private var inTransitToNext: Boolean = false
    private var edgeStartMs: Long = 0L
    private var lastAdvanceMs: Long = 0L
    private var lastAnchorSource: String? = null
    private var radioConfirmedCount: Int = 0
    private var sensorConfirmedCount: Int = 0
    private var fallbackAdvanceCount: Int = 0

    // Буфер свежих стационарных наблюдений (до 30 сек) для автообучения при ручной или уверенной привязке
    private val recentStationaryRadio = ArrayDeque<RadioObservation>()
    private val learnedStationsInLeg = HashSet<String>()

    fun resetLeg(
        newLeg: RouteLeg,
        profiles: Map<String, StationFingerprintProfile> = stationProfiles,
        nowMs: Long = currentTimeMillis()
    ) {
        leg = newLeg
        stationProfiles = profiles
        probabilities = FloatArray(newLeg.stations.size).apply {
            if (isNotEmpty()) this[0] = 1.0f
        }
        motionPhase = MotionPhase.AT_STATION
        inTransitToNext = false
        edgeStartMs = nowMs
        lastAdvanceMs = nowMs
        lastAnchorSource = null
        radioConfirmedCount = 0
        sensorConfirmedCount = 0
        fallbackAdvanceCount = 0
        recentStationaryRadio.clear()
        learnedStationsInLeg.clear()
        movingApFilter.reset()
    }

    fun updateProfiles(profiles: Map<String, StationFingerprintProfile>) {
        stationProfiles = profiles
    }

    fun onMotionTransition(transition: MotionTransition, nowMs: Long = transitionTimestamp(transition)): TrackingSnapshot {
        when (transition) {
            is MotionTransition.DepartedStation -> {
                motionPhase = MotionPhase.ACCELERATING
                inTransitToNext = true
                edgeStartMs = transition.timestampMs
            }

            is MotionTransition.EnteredCruising -> {
                motionPhase = MotionPhase.CRUISING
            }

            is MotionTransition.EnteredBraking -> {
                motionPhase = MotionPhase.BRAKING
            }

            is MotionTransition.TunnelStopStarted -> {
                motionPhase = MotionPhase.TUNNEL_STOP
            }

            is MotionTransition.TunnelStopEnded -> {
                motionPhase = MotionPhase.ACCELERATING
            }

            is MotionTransition.StoppedAtStation -> {
                motionPhase = MotionPhase.AT_STATION
                val elapsedSinceLastAdvance = nowMs - lastAdvanceMs
                val currentIdx = mostLikelyIndex()
                val edge = leg.edges.getOrNull(currentIdx)
                val minExpectedMs = ((edge?.minTravelSec ?: 35) * 700L)

                // Защита от двойного счёта, если страховочный таймер или радио-якорь уже сдвинули станцию
                if (elapsedSinceLastAdvance >= minExpectedMs || inTransitToNext) {
                    val prevIdx = currentIdx
                    val targetOpenIdx = nextOpenStationIndex(prevIdx)
                    advanceProbabilitiesByOne(weight = 0.90f)
                    inTransitToNext = false
                    lastAdvanceMs = nowMs
                    sensorConfirmedCount++
                    movingApFilter.markStationStopAdvanced()

                    val newIdx = mostLikelyIndex()
                    if (newIdx == targetOpenIdx && targetOpenIdx == prevIdx + 1 && edge != null) {
                        val travelSec = (transition.travelDurationMs / 1000L).toInt()
                        if (travelSec in edge.minTravelSec..edge.maxTravelSec) {
                            onEdgeDurationObserved?.invoke(edge.fromStationId, edge.toStationId, travelSec)
                        }
                    }
                    maybeAutoLearnCurrentStation(nowMs)
                }
            }
        }
        return snapshot(nowMs)
    }

    fun onRadioObservations(
        rawObservations: List<RadioObservation>,
        nowMs: Long
    ): TrackingSnapshot {
        val isMoving = motionPhase == MotionPhase.ACCELERATING || motionPhase == MotionPhase.CRUISING
        val stationary = movingApFilter.filterStationary(rawObservations, isMoving)

        for (obs in stationary) {
            recentStationaryRadio.addLast(obs)
        }
        while (recentStationaryRadio.isNotEmpty() && nowMs - recentStationaryRadio.first().timestampMs > 30_000L) {
            recentStationaryRadio.removeFirst()
        }

        val match = fingerprintMatcher.matchOnLeg(leg.stations, stationary, stationProfiles)
        if (match != null) {
            val prevIdx = mostLikelyIndex()
            val multiplier = (1f + match.score * 3.5f).coerceAtMost(12f)
            probabilities[match.stationIndex] =
                (probabilities[match.stationIndex] + 0.08f) * multiplier
            normalizeProbabilities()

            val newIdx = mostLikelyIndex()
            if (newIdx != prevIdx) {
                lastAdvanceMs = nowMs
                inTransitToNext = false
            }
            radioConfirmedCount++
            lastAnchorSource = "${match.sourceSummary} (${leg.stations[match.stationIndex].name})"
        }

        return snapshot(nowMs)
    }

    fun onBarometerEvent(event: BarometerEvent, nowMs: Long = currentTimeMillis()): TrackingSnapshot {
        when (event) {
            is BarometerEvent.DeepDescentDetected -> {
                lastAnchorSource = "Барометр: спуск (Δ${formatTwoDecimals(event.deltaHpa)} гПа)"
            }

            is BarometerEvent.StationPistonPulse -> {
                val currentIdx = mostLikelyIndex()
                val edge = leg.edges.getOrNull(currentIdx)
                val elapsedSec = if (inTransitToNext && edgeStartMs > 0L) {
                    ((nowMs - edgeStartMs) / 1000L).toInt()
                } else {
                    0
                }
                if (inTransitToNext && edge != null && elapsedSec >= (edge.minTravelSec * 0.65f).toInt()) {
                    if (motionPhase == MotionPhase.CRUISING || motionPhase == MotionPhase.ACCELERATING) {
                        motionPhase = MotionPhase.BRAKING
                    }
                    lastAnchorSource = "Барометр: поршневой импульс (Δ${formatTwoDecimals(event.deltaHpa)} гПа)"
                }
            }
        }
        return snapshot(nowMs)
    }

    fun onGpsFix(
        lat: Double,
        lon: Double,
        accuracyMeters: Float,
        nowMs: Long
    ): TrackingSnapshot {
        if (accuracyMeters > 70f) return snapshot(nowMs)

        var nearestIdx = -1
        var nearestDistM = Double.MAX_VALUE
        for (i in leg.stations.indices) {
            val st = leg.stations[i]
            if (!st.isOutdoor) continue
            val sLat = st.lat ?: continue
            val sLon = st.lon ?: continue
            val dist = haversineMeters(lat, lon, sLat, sLon)
            if (dist < nearestDistM) {
                nearestDistM = dist
                nearestIdx = i
            }
        }

        if (nearestIdx >= 0 && nearestDistM <= 180.0) {
            probabilities.fill(0.01f)
            probabilities[nearestIdx] = 1.0f
            normalizeProbabilities()
            lastAdvanceMs = nowMs
            lastAnchorSource = "GPS (${leg.stations[nearestIdx].name})"
            radioConfirmedCount++
            maybeAutoLearnCurrentStation(nowMs)
        }
        return snapshot(nowMs)
    }

    fun onTick(nowMs: Long): TrackingSnapshot {
        val currentIdx = mostLikelyIndex()
        if (inTransitToNext && edgeStartMs > 0L && currentIdx < leg.stations.lastIndex) {
            val nextOpenIdx = nextOpenStationIndex(currentIdx)
            val elapsedSec = ((nowMs - edgeStartMs) / 1000L).toInt()
            val maxRunSec = (currentIdx until nextOpenIdx).sumOf { leg.edges.getOrNull(it)?.maxTravelSec ?: 180 }
            val fallbackTimeoutSec = maxRunSec + leg.stations[nextOpenIdx].defaultDwellSec
            if (elapsedSec >= fallbackTimeoutSec) {
                advanceProbabilitiesByOne(weight = 0.72f)
                edgeStartMs = nowMs
                lastAdvanceMs = nowMs
                fallbackAdvanceCount++
                movingApFilter.markStationStopAdvanced()
            }
        }
        return snapshot(nowMs)
    }

    fun correctCurrentStation(stationIndex: Int, nowMs: Long): TrackingSnapshot {
        if (stationIndex !in leg.stations.indices) return snapshot(nowMs)
        probabilities.fill(0f)
        probabilities[stationIndex] = 1.0f
        edgeStartMs = nowMs
        lastAdvanceMs = nowMs
        inTransitToNext = false
        motionPhase = MotionPhase.AT_STATION
        lastAnchorSource = "Ручная отметка (${leg.stations[stationIndex].name})"
        radioConfirmedCount++

        val recent = recentStationaryRadio.toList()
        if (recent.isNotEmpty()) {
            onLearnRadioObservations?.invoke(leg.stations[stationIndex].id, recent)
        }
        return snapshot(nowMs)
    }

    fun snapshot(nowMs: Long = currentTimeMillis()): TrackingSnapshot {
        val currentIdx = mostLikelyIndex()
        val targetIdx = leg.stations.lastIndex
        val elapsedEdgeSec = if (inTransitToNext && edgeStartMs > 0L) {
            ((nowMs - edgeStartMs) / 1000L).toInt().coerceAtLeast(0)
        } else {
            0
        }

        val confidence = computeConfidence(currentIdx)
        val alertStage = computeAlertStage(currentIdx, targetIdx, elapsedEdgeSec)
        val remainingSec = estimateRemainingSec(currentIdx, elapsedEdgeSec)

        return TrackingSnapshot(
            leg = leg,
            probabilities = probabilities.toList(),
            mostLikelyStationIndex = currentIdx,
            inTransitToNext = inTransitToNext,
            motionPhase = motionPhase,
            confidence = confidence,
            alertStage = alertStage,
            estimatedSecondsRemaining = remainingSec,
            filteredOnboardApsCount = movingApFilter.blacklistedCount,
            lastAnchorSource = lastAnchorSource,
            elapsedEdgeSec = elapsedEdgeSec
        )
    }

    private fun computeAlertStage(
        currentIdx: Int,
        targetIdx: Int,
        elapsedEdgeSec: Int
    ): AlertStage {
        if (targetIdx <= 0) return AlertStage.NONE

        val arrivedAtTarget = currentIdx >= targetIdx && probabilities[targetIdx] >= 0.45f
        val lastOpenBeforeTarget = prevOpenStationIndex(targetIdx)
        val finalRunAvgSec = (lastOpenBeforeTarget until targetIdx).sumOf {
            leg.edges.getOrNull(it)?.avgTravelSec ?: 120
        }
        val approachingTargetOnFinalEdge = currentIdx >= lastOpenBeforeTarget &&
            currentIdx < targetIdx &&
            inTransitToNext &&
            finalRunAvgSec > 0 &&
            (motionPhase == MotionPhase.BRAKING || elapsedEdgeSec >= (finalRunAvgSec * 0.72f).toInt())

        if (arrivedAtTarget || approachingTargetOnFinalEdge) {
            return AlertStage.EXIT_ALARM
        }

        if (settings.preAlertStationsBefore > 0) {
            val preAlertIdx = openStationsBackFromTarget(settings.preAlertStationsBefore)
            val massFromPreAlert = (preAlertIdx until targetIdx).sumOf { probabilities[it].toDouble() }.toFloat()
            if (currentIdx >= preAlertIdx || massFromPreAlert >= 0.55f) {
                return AlertStage.PRE_ALERT
            }
        }

        return AlertStage.NONE
    }

    private fun estimateRemainingSec(currentIdx: Int, elapsedEdgeSec: Int): Int {
        if (currentIdx >= leg.stations.lastIndex) return 0
        var total = 0
        for (i in currentIdx until leg.edges.size) {
            val edge = leg.edges[i]
            val edgeSec = if (i == currentIdx && inTransitToNext) {
                (edge.avgTravelSec - elapsedEdgeSec).coerceAtLeast(10)
            } else {
                edge.avgTravelSec
            }
            total += edgeSec
            if (i < leg.edges.lastIndex && !leg.stations[i + 1].isClosedForRepair) {
                total += leg.stations[i + 1].defaultDwellSec
            }
        }
        return total
    }

    private fun nextOpenStationIndex(fromIndex: Int): Int {
        var idx = fromIndex + 1
        while (idx < leg.stations.lastIndex && leg.stations[idx].isClosedForRepair) {
            idx++
        }
        return idx.coerceAtMost(leg.stations.lastIndex)
    }

    private fun prevOpenStationIndex(fromIndex: Int): Int {
        var idx = (fromIndex - 1).coerceAtLeast(0)
        while (idx > 0 && leg.stations[idx].isClosedForRepair) {
            idx--
        }
        return idx
    }

    private fun openStationsBackFromTarget(openStops: Int): Int {
        var count = 0
        var idx = leg.stations.lastIndex
        while (idx > 0 && count < openStops) {
            idx--
            if (!leg.stations[idx].isClosedForRepair) {
                count++
            }
        }
        return idx
    }

    private fun computeConfidence(currentIdx: Int): PositionConfidence {
        val peak = probabilities.getOrElse(currentIdx) { 0f }
        return when {
            (radioConfirmedCount > 0 || sensorConfirmedCount > 0) &&
                fallbackAdvanceCount == 0 &&
                peak >= 0.65f -> PositionConfidence.HIGH
            peak >= 0.45f && fallbackAdvanceCount <= 1 -> PositionConfidence.MEDIUM
            else -> PositionConfidence.LOW
        }
    }

    private fun advanceProbabilitiesByOne(weight: Float) {
        if (probabilities.size < 2) return
        val next = FloatArray(probabilities.size)
        for (i in probabilities.indices) {
            val p = probabilities[i]
            if (i < probabilities.lastIndex) {
                val targetIdx = nextOpenStationIndex(i)
                next[targetIdx] += p * weight
                next[i] += p * (1f - weight)
            } else {
                next[i] += p
            }
        }
        probabilities = next
        normalizeProbabilities()
    }

    private fun normalizeProbabilities() {
        var sum = 0f
        for (p in probabilities) sum += p
        if (sum <= 1e-6f) {
            probabilities.fill(0f)
            probabilities[0] = 1f
            return
        }
        for (i in probabilities.indices) {
            probabilities[i] /= sum
        }
    }

    private fun mostLikelyIndex(): Int {
        var bestIdx = 0
        var bestProb = -1f
        for (i in probabilities.indices) {
            if (probabilities[i] > bestProb) {
                bestProb = probabilities[i]
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun maybeAutoLearnCurrentStation(nowMs: Long) {
        val idx = mostLikelyIndex()
        val peak = probabilities.getOrElse(idx) { 0f }
        if (peak < 0.78f) return
        val stationId = leg.stations[idx].id
        if (stationId in learnedStationsInLeg) return

        val stationary = recentStationaryRadio.filter { nowMs - it.timestampMs <= 20_000L }
        if (stationary.isNotEmpty()) {
            learnedStationsInLeg.add(stationId)
            onLearnRadioObservations?.invoke(stationId, stationary)
        }
    }

    companion object {
        private fun transitionTimestamp(transition: MotionTransition): Long = when (transition) {
            is MotionTransition.DepartedStation -> transition.timestampMs
            is MotionTransition.EnteredCruising -> transition.timestampMs
            is MotionTransition.EnteredBraking -> transition.timestampMs
            is MotionTransition.StoppedAtStation -> transition.timestampMs
            is MotionTransition.TunnelStopStarted -> transition.timestampMs
            is MotionTransition.TunnelStopEnded -> transition.timestampMs
        }

        private fun toRadians(deg: Double): Double = deg * (PI / 180.0)

        private fun formatTwoDecimals(value: Float): String {
            val scaled = round(value * 100.0).toLong()
            val sign = if (scaled < 0) "-" else ""
            val absVal = abs(scaled)
            val whole = absVal / 100
            val frac = absVal % 100
            val fracStr = if (frac < 10) "0$frac" else "$frac"
            return "$sign$whole.$fracStr"
        }

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = toRadians(lat2 - lat1)
            val dLon = toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2) +
                cos(toRadians(lat1)) * cos(toRadians(lat2)) * sin(dLon / 2).pow(2)
            return 2 * r * atan2(sqrt(a), sqrt(1 - a))
        }
    }
}
