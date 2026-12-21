package com.metroalarm.domain.positioning

import kotlin.test.Test
import kotlin.test.assertEquals

class AlarmGateTest {

    @Test
    fun snoozeBlocksExitAlarmFor15RealSecondsThenReTriggers() {
        val gate = AlarmGate()
        val t0 = 1_000_000L

        assertEquals(AlarmAction.TRIGGER_EXIT_ALARM, gate.evaluate(AlertStage.EXIT_ALARM, t0))

        gate.snooze(seconds = 15, realNowMs = t0 + 500L)

        assertEquals(AlarmAction.NONE, gate.evaluate(AlertStage.EXIT_ALARM, t0 + 2_500L))
        assertEquals(AlarmAction.NONE, gate.evaluate(AlertStage.EXIT_ALARM, t0 + 15_499L))
        assertEquals(AlarmAction.TRIGGER_EXIT_ALARM, gate.evaluate(AlertStage.EXIT_ALARM, t0 + 15_500L))
    }

    @Test
    fun acknowledgeForTransferPreventsReTriggeringUntilReset() {
        val gate = AlarmGate()
        val t0 = 2_000_000L

        assertEquals(AlarmAction.TRIGGER_EXIT_ALARM, gate.evaluate(AlertStage.EXIT_ALARM, t0))
        gate.acknowledgeForTransfer()

        assertEquals(AlarmAction.NONE, gate.evaluate(AlertStage.EXIT_ALARM, t0 + 60_000L))
        assertEquals(AlarmAction.NONE, gate.evaluate(AlertStage.PRE_ALERT, t0 + 60_000L))

        gate.resetForNewLeg()
        assertEquals(AlarmAction.TRIGGER_PRE_ALERT, gate.evaluate(AlertStage.PRE_ALERT, t0 + 90_000L))
    }
}
