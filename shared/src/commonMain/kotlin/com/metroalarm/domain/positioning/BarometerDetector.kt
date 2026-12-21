package com.metroalarm.domain.positioning

import kotlin.math.abs

sealed interface BarometerEvent {
    data class DeepDescentDetected(val deltaHpa: Float, val timestampMs: Long) : BarometerEvent
    data class StationPistonPulse(val deltaHpa: Float, val timestampMs: Long) : BarometerEvent
}

/**
 * Анализатор атмосферного давления (гПа) для глубокого метро (например, СПб).
 *
 * 1. Плавный рост давления >= +0.45 гПа за ~60с соответствует спуску на глубоком эскалаторе.
 * 2. Резкий кратковременный перепад давления (>= 0.18 гПа за ~5с) возникает при выходе
 *    поезда из узкого однопутного тоннеля в широкий зал станции (поршневой эффект).
 */
class BarometerDetector(
    private val descentWindowMs: Long = 60_000L,
    private val descentDeltaThresholdHpa: Float = 0.45f,
    private val pulseWindowMs: Long = 5_000L,
    private val pulseDeltaThresholdHpa: Float = 0.18f,
    private val pulseCooldownMs: Long = 25_000L
) {
    private data class Sample(val timestampMs: Long, val hpa: Float)

    private val longWindow = ArrayDeque<Sample>()
    private val shortWindow = ArrayDeque<Sample>()
    private var descentSignaled = false
    private var lastPulseMs = -pulseCooldownMs

    fun onPressureSample(pressureHpa: Float, timestampMs: Long): BarometerEvent? {
        if (pressureHpa !in 850f..1100f) return null

        longWindow.addLast(Sample(timestampMs, pressureHpa))
        while (longWindow.isNotEmpty() && timestampMs - longWindow.first().timestampMs > descentWindowMs) {
            longWindow.removeFirst()
        }

        shortWindow.addLast(Sample(timestampMs, pressureHpa))
        while (shortWindow.isNotEmpty() && timestampMs - shortWindow.first().timestampMs > pulseWindowMs) {
            shortWindow.removeFirst()
        }

        if (!descentSignaled && longWindow.size >= 10) {
            val delta = pressureHpa - longWindow.first().hpa
            if (delta >= descentDeltaThresholdHpa) {
                descentSignaled = true
                return BarometerEvent.DeepDescentDetected(delta, timestampMs)
            }
        }

        if (shortWindow.size >= 4 && timestampMs - lastPulseMs >= pulseCooldownMs) {
            var minP = Float.MAX_VALUE
            var maxP = -Float.MAX_VALUE
            for (s in shortWindow) {
                if (s.hpa < minP) minP = s.hpa
                if (s.hpa > maxP) maxP = s.hpa
            }
            val span = abs(maxP - minP)
            if (span >= pulseDeltaThresholdHpa) {
                lastPulseMs = timestampMs
                return BarometerEvent.StationPistonPulse(span, timestampMs)
            }
        }

        return null
    }

    fun reset() {
        longWindow.clear()
        shortWindow.clear()
        descentSignaled = false
        lastPulseMs = -pulseCooldownMs
    }
}
