package com.metroalarm.domain.positioning

import com.metroalarm.domain.model.DirectedTrackEdge
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.model.MetroLine
import com.metroalarm.domain.model.RouteLeg
import com.metroalarm.domain.model.Station
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HybridPositionTrackerTest {

    private fun buildTestLeg(): RouteLeg {
        val line = MetroLine("l2", "2", "Московско-Петроградская", "#0078C9")
        val stations = listOf(
            Station("s0", "l2", "Петроградская"),
            Station("s1", "l2", "Горьковская"),
            Station("s2", "l2", "Невский проспект"),
            Station("s3", "l2", "Сенная площадь")
        )
        val edges = listOf(
            DirectedTrackEdge("s0", "s1", 120, 90, 175, false),
            DirectedTrackEdge("s1", "s2", 180, 140, 260, false),
            DirectedTrackEdge("s2", "s3", 115, 85, 165, false)
        )
        return RouteLeg(0, line, stations, edges, LegExitAction.FinalDestination)
    }

    @Test
    fun preAlertFiresBeforeTargetAndExitAlarmFiresOnBraking() {
        val leg = buildTestLeg()
        val profiles = mapOf(
            "s2" to StationFingerprintProfile(
                stationId = "s2",
                wifiBssids = emptyMap(),
                cellIds = mapOf("lte:100:2222" to 2.0f)
            )
        )
        val tracker = HybridPositionTracker(
            leg = leg,
            settings = RideAlertSettings(preAlertStationsBefore = 1),
            stationProfiles = profiles
        )

        var t = 0L
        tracker.onMotionTransition(MotionTransition.DepartedStation(t), t)
        t += 120_000L
        val atS1 = tracker.onMotionTransition(MotionTransition.StoppedAtStation(t, 120_000L), t)
        assertEquals(1, atS1.mostLikelyStationIndex)
        assertEquals(AlertStage.NONE, atS1.alertStage)

        t += 20_000L
        tracker.onMotionTransition(MotionTransition.DepartedStation(t), t)
        t += 180_000L
        tracker.onMotionTransition(MotionTransition.StoppedAtStation(t, 180_000L), t)
        val atS2 = tracker.onRadioObservations(
            listOf(RadioObservation(SignalType.CELL_ID, "lte:100:2222", -75, t)),
            t
        )
        assertEquals(2, atS2.mostLikelyStationIndex)
        assertEquals(AlertStage.PRE_ALERT, atS2.alertStage)

        t += 25_000L
        tracker.onMotionTransition(MotionTransition.DepartedStation(t), t)
        t += 90_000L
        val brakingBeforeTarget = tracker.onMotionTransition(MotionTransition.EnteredBraking(t), t)
        assertEquals(AlertStage.EXIT_ALARM, brakingBeforeTarget.alertStage)
        assertTrue(brakingBeforeTarget.confidence != PositionConfidence.LOW)
    }

    @Test
    fun closedIntermediateStationIsSkippedWhenTrainStopsAtNextOpenStation() {
        val line = MetroLine("l2", "2", "Московско-Петроградская", "#0078C9")
        val stations = listOf(
            Station("s0", "l2", "Техноложка"),
            Station("s1", "l2", "Фрунзенская", isClosedForRepair = true),
            Station("s2", "l2", "Московские ворота"),
            Station("s3", "l2", "Электросила")
        )
        val edges = listOf(
            DirectedTrackEdge("s0", "s1", 115, 85, 165, false),
            DirectedTrackEdge("s1", "s2", 135, 95, 190, false),
            DirectedTrackEdge("s2", "s3", 125, 90, 175, false)
        )
        val leg = RouteLeg(0, line, stations, edges, LegExitAction.FinalDestination)
        val tracker = HybridPositionTracker(leg, RideAlertSettings(preAlertStationsBefore = 1))

        var t = 0L
        tracker.onMotionTransition(MotionTransition.DepartedStation(t), t)
        t += 240_000L
        val afterFirstOpenStop = tracker.onMotionTransition(MotionTransition.StoppedAtStation(t, 240_000L), t)

        assertEquals(2, afterFirstOpenStop.mostLikelyStationIndex)
        assertEquals("Московские ворота", afterFirstOpenStop.currentStationName)
        assertEquals(1, afterFirstOpenStop.stopsRemaining)
        assertEquals(AlertStage.PRE_ALERT, afterFirstOpenStop.alertStage)
    }

    @Test
    fun barometerDescentFormatsDeltaWithoutJvmStringFormat() {
        val leg = buildTestLeg()
        val tracker = HybridPositionTracker(leg)
        val snap = tracker.onBarometerEvent(BarometerEvent.DeepDescentDetected(0.626f, 10_000L), 10_000L)
        assertTrue(snap.lastAnchorSource?.contains("0.63") == true)
    }
}
