package com.metroalarm.domain.positioning

import kotlin.test.Test
import kotlin.test.assertTrue

class BarometerDetectorTest {

    @Test
    fun steadyEscalatorPressureRiseTriggersDeepDescent() {
        val detector = BarometerDetector()
        val events = mutableListOf<BarometerEvent>()
        var t = 0L
        var p = 1010.0f

        repeat(25) {
            detector.onPressureSample(p, t)?.let { events.add(it) }
            t += 2_000L
            p += 0.03f
        }

        assertTrue(events.any { it is BarometerEvent.DeepDescentDetected })
    }

    @Test
    fun rapidTunnelToStationPressurePulseTriggersPistonPulse() {
        val detector = BarometerDetector()
        val events = mutableListOf<BarometerEvent>()
        var t = 0L

        repeat(5) {
            detector.onPressureSample(1012.0f, t)?.let { events.add(it) }
            t += 1_000L
        }
        detector.onPressureSample(1012.25f, t)?.let { events.add(it) }

        assertTrue(events.any { it is BarometerEvent.StationPistonPulse })
    }
}
