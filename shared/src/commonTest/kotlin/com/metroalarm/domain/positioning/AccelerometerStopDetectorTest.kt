package com.metroalarm.domain.positioning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccelerometerStopDetectorTest {

    @Test
    fun normalStationRideTriggersDepartedBrakingAndStopped() {
        val detector = AccelerometerStopDetector()
        val transitions = mutableListOf<MotionTransition>()
        var t = 0L

        fun feed(mag: Float, durationMs: Long, stepMs: Long = 200L) {
            val end = t + durationMs
            while (t < end) {
                detector.onHorizontalSample(mag, t)?.let { transitions.add(it) }
                t += stepMs
            }
        }

        // Стоянка -> Разгон -> Крейсер -> Торможение -> Стоянка 12с
        feed(0.02f, 4_000L)
        feed(0.55f, 10_000L)
        feed(0.18f, 30_000L)
        feed(0.45f, 8_000L)
        feed(0.02f, 13_000L)

        assertTrue(transitions.any { it is MotionTransition.DepartedStation })
        assertTrue(transitions.any { it is MotionTransition.EnteredBraking })
        val stops = transitions.filterIsInstance<MotionTransition.StoppedAtStation>()
        assertEquals(1, stops.size)
        assertTrue(stops.first().travelDurationMs >= 25_000L)
    }

    @Test
    fun briefTunnelStopDoesNotCountAsStationStop() {
        val detector = AccelerometerStopDetector()
        val transitions = mutableListOf<MotionTransition>()
        var t = 0L

        fun feed(mag: Float, durationMs: Long, stepMs: Long = 200L) {
            val end = t + durationMs
            while (t < end) {
                detector.onHorizontalSample(mag, t)?.let { transitions.add(it) }
                t += stepMs
            }
        }

        feed(0.02f, 3_000L)
        feed(0.50f, 10_000L)
        feed(0.18f, 10_000L)
        // Краткая остановка в тоннеле 5с (< minStationDwellMs = 10с)
        feed(0.02f, 5_000L)
        feed(0.45f, 8_000L)

        assertFalse(transitions.any { it is MotionTransition.StoppedAtStation })
        assertTrue(transitions.any { it is MotionTransition.TunnelStopEnded })
    }

    @Test
    fun walkingVerticalStepMotionDoesNotTriggerDepartedStation() {
        val detector = AccelerometerStopDetector()
        val transitions = mutableListOf<MotionTransition>()
        var t = 0L

        repeat(40) {
            detector.onHorizontalAndVerticalSample(
                horizontalMag = 0.70f,
                verticalMag = 0.95f,
                timestampMs = t
            )?.let { transitions.add(it) }
            t += 200L
        }

        assertFalse(transitions.any { it is MotionTransition.DepartedStation })
    }
}
