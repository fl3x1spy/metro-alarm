package com.metroalarm.domain.positioning

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Инерциальный детектор остановок и фаз движения поезда метро.
 *
 * Работает независимо от ориентации смартфона в кармане/руке:
 * проецирует вектор линейного ускорения на горизонтальную плоскость
 * (перпендикулярную вектору гравитации) и анализирует скользящую энергию.
 */
class AccelerometerStopDetector(
    private val stopEnergyThreshold: Float = 0.09f,
    private val moveEnergyThreshold: Float = 0.25f,
    private val brakingPeakThreshold: Float = 0.36f,
    private val minMoveConfirmationMs: Long = 2_500L,
    private val minCruiseForBrakingMs: Long = 22_000L,
    private val minTravelBeforeStationMs: Long = 25_000L,
    private val minStationDwellMs: Long = 10_000L
) {
    private data class Sample(val timestampMs: Long, val horizMag: Float, val vertMag: Float)

    private val shortWindow = ArrayDeque<Sample>()
    private val shortWindowMs = 2_000L

    private var state: InternalState = InternalState.AT_STATION
    private var moveCandidateStartMs: Long = 0L
    private var departureTimeMs: Long = 0L
    private var stopCandidateStartMs: Long = 0L
    private var brakingSignaledForEdge: Boolean = false

    private enum class InternalState {
        AT_STATION,
        ACCELERATING,
        CRUISING,
        BRAKING,
        CANDIDATE_STOP
    }

    val currentPhase: MotionPhase
        get() = when (state) {
            InternalState.AT_STATION -> MotionPhase.AT_STATION
            InternalState.ACCELERATING -> MotionPhase.ACCELERATING
            InternalState.CRUISING -> MotionPhase.CRUISING
            InternalState.BRAKING -> MotionPhase.BRAKING
            InternalState.CANDIDATE_STOP -> MotionPhase.TUNNEL_STOP
        }

    fun resetAtStation(timestampMs: Long = 0L) {
        shortWindow.clear()
        state = InternalState.AT_STATION
        moveCandidateStartMs = 0L
        departureTimeMs = timestampMs
        stopCandidateStartMs = 0L
        brakingSignaledForEdge = false
    }

    /**
     * Принимает сырые значения линейного ускорения и гравитации (м/с²).
     * На iOS: `CMDeviceMotion.userAcceleration * 9.80665` и `CMDeviceMotion.gravity * 9.80665`.
     */
    fun onSensorSample(
        ax: Float,
        ay: Float,
        az: Float,
        gx: Float,
        gy: Float,
        gz: Float,
        timestampMs: Long
    ): MotionTransition? {
        val (horizMag, vertMag) = projectComponents(ax, ay, az, gx, gy, gz)
        return onHorizontalAndVerticalSample(horizMag, vertMag, timestampMs)
    }

    /**
     * Принимает амплитуду горизонтального ускорения (для тестов без вертикальной тряски).
     */
    fun onHorizontalSample(horizontalMag: Float, timestampMs: Long): MotionTransition? {
        return onHorizontalAndVerticalSample(horizontalMag, 0f, timestampMs)
    }

    /**
     * Принимает горизонтальную и вертикальную составляющие ускорения (фильтрует ходьбу/шаги).
     */
    fun onHorizontalAndVerticalSample(
        horizontalMag: Float,
        verticalMag: Float,
        timestampMs: Long
    ): MotionTransition? {
        shortWindow.addLast(Sample(timestampMs, abs(horizontalMag), abs(verticalMag)))
        while (shortWindow.isNotEmpty() && timestampMs - shortWindow.first().timestampMs > shortWindowMs) {
            shortWindow.removeFirst()
        }

        if (shortWindow.size < 4) return null
        val rms = computeHorizRms(shortWindow)
        val vertRms = computeVertRms(shortWindow)
        val walking = vertRms > 0.55f && vertRms >= rms * 0.70f

        return when (state) {
            InternalState.AT_STATION -> {
                if (rms >= moveEnergyThreshold && !walking) {
                    if (moveCandidateStartMs == 0L) {
                        moveCandidateStartMs = timestampMs
                    } else if (timestampMs - moveCandidateStartMs >= minMoveConfirmationMs) {
                        state = InternalState.ACCELERATING
                        departureTimeMs = moveCandidateStartMs
                        moveCandidateStartMs = 0L
                        stopCandidateStartMs = 0L
                        brakingSignaledForEdge = false
                        return MotionTransition.DepartedStation(departureTimeMs)
                    }
                } else {
                    moveCandidateStartMs = 0L
                }
                null
            }

            InternalState.ACCELERATING -> {
                val movedMs = timestampMs - departureTimeMs
                if (rms < stopEnergyThreshold) {
                    enterCandidateStop(timestampMs)
                } else if (movedMs >= 9_000L) {
                    state = InternalState.CRUISING
                    MotionTransition.EnteredCruising(timestampMs)
                } else {
                    null
                }
            }

            InternalState.CRUISING -> {
                val movedMs = timestampMs - departureTimeMs
                if (rms < stopEnergyThreshold) {
                    enterCandidateStop(timestampMs)
                } else if (!brakingSignaledForEdge &&
                    movedMs >= minCruiseForBrakingMs &&
                    rms >= brakingPeakThreshold
                ) {
                    state = InternalState.BRAKING
                    brakingSignaledForEdge = true
                    MotionTransition.EnteredBraking(timestampMs)
                } else {
                    null
                }
            }

            InternalState.BRAKING -> {
                if (rms < stopEnergyThreshold) {
                    enterCandidateStop(timestampMs)
                } else {
                    null
                }
            }

            InternalState.CANDIDATE_STOP -> {
                if (rms >= moveEnergyThreshold) {
                    // Поезд поехал дальше до истечения минимальной стоянки — это была остановка в тоннеле
                    state = InternalState.ACCELERATING
                    stopCandidateStartMs = 0L
                    MotionTransition.TunnelStopEnded(timestampMs)
                } else {
                    val dwellMs = timestampMs - stopCandidateStartMs
                    val travelMs = stopCandidateStartMs - departureTimeMs
                    if (dwellMs >= minStationDwellMs && travelMs >= minTravelBeforeStationMs) {
                        state = InternalState.AT_STATION
                        stopCandidateStartMs = 0L
                        brakingSignaledForEdge = false
                        MotionTransition.StoppedAtStation(timestampMs, travelMs)
                    } else {
                        null
                    }
                }
            }
        }
    }

    private fun enterCandidateStop(timestampMs: Long): MotionTransition? {
        state = InternalState.CANDIDATE_STOP
        stopCandidateStartMs = timestampMs
        val movedMs = timestampMs - departureTimeMs
        return if (!brakingSignaledForEdge && movedMs >= minTravelBeforeStationMs) {
            brakingSignaledForEdge = true
            MotionTransition.EnteredBraking(timestampMs)
        } else if (movedMs < minTravelBeforeStationMs) {
            MotionTransition.TunnelStopStarted(timestampMs)
        } else {
            null
        }
    }

    companion object {
        fun projectComponents(
            ax: Float,
            ay: Float,
            az: Float,
            gx: Float,
            gy: Float,
            gz: Float
        ): Pair<Float, Float> {
            val gNorm = sqrt(gx * gx + gy * gy + gz * gz)
            if (gNorm < 1.0f) {
                return sqrt(ax * ax + ay * ay + az * az) to 0f
            }
            val ux = gx / gNorm
            val uy = gy / gNorm
            val uz = gz / gNorm
            val dot = ax * ux + ay * uy + az * uz
            val hx = ax - dot * ux
            val hy = ay - dot * uy
            val hz = az - dot * uz
            return sqrt(hx * hx + hy * hy + hz * hz) to abs(dot)
        }

        fun projectHorizontalMagnitude(
            ax: Float,
            ay: Float,
            az: Float,
            gx: Float,
            gy: Float,
            gz: Float
        ): Float = projectComponents(ax, ay, az, gx, gy, gz).first

        private fun computeHorizRms(samples: ArrayDeque<Sample>): Float {
            var sumSq = 0.0
            for (sample in samples) {
                sumSq += sample.horizMag * sample.horizMag
            }
            return sqrt(sumSq / samples.size).toFloat()
        }

        private fun computeVertRms(samples: ArrayDeque<Sample>): Float {
            var sumSq = 0.0
            for (sample in samples) {
                sumSq += sample.vertMag * sample.vertMag
            }
            return sqrt(sumSq / samples.size).toFloat()
        }
    }
}
