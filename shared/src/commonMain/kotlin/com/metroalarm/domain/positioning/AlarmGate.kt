package com.metroalarm.domain.positioning

enum class AlarmAction {
    NONE,
    TRIGGER_PRE_ALERT,
    TRIGGER_EXIT_ALARM
}

/**
 * Управляет состоянием срабатывания, отложения (snooze) и подтверждения будильника
 * в реальном времени (независимо от ускоренного времени симуляции).
 */
class AlarmGate {
    var preAlertFiredForLeg: Boolean = false
        private set
    var exitAlarmActive: Boolean = false
        private set
    var alarmAcknowledgedForLeg: Boolean = false
        private set
    var awaitingTransferConfirmation: Boolean = false
        private set
    var snoozeUntilRealMs: Long = 0L
        private set

    fun resetForNewLeg() {
        preAlertFiredForLeg = false
        exitAlarmActive = false
        alarmAcknowledgedForLeg = false
        awaitingTransferConfirmation = false
        snoozeUntilRealMs = 0L
    }

    fun snooze(seconds: Int, realNowMs: Long) {
        exitAlarmActive = false
        snoozeUntilRealMs = realNowMs + seconds * 1000L
    }

    fun acknowledgeForTransfer() {
        exitAlarmActive = false
        alarmAcknowledgedForLeg = true
        awaitingTransferConfirmation = true
        snoozeUntilRealMs = 0L
    }

    fun acknowledgeFinalDestination() {
        exitAlarmActive = false
        alarmAcknowledgedForLeg = true
        awaitingTransferConfirmation = false
        snoozeUntilRealMs = 0L
    }

    fun evaluate(alertStage: AlertStage, realNowMs: Long): AlarmAction {
        if (awaitingTransferConfirmation || alarmAcknowledgedForLeg) {
            return AlarmAction.NONE
        }

        if (alertStage == AlertStage.EXIT_ALARM && !exitAlarmActive && realNowMs >= snoozeUntilRealMs) {
            exitAlarmActive = true
            return AlarmAction.TRIGGER_EXIT_ALARM
        }

        if (alertStage == AlertStage.PRE_ALERT && !preAlertFiredForLeg && !exitAlarmActive) {
            preAlertFiredForLeg = true
            return AlarmAction.TRIGGER_PRE_ALERT
        }

        return AlarmAction.NONE
    }
}
