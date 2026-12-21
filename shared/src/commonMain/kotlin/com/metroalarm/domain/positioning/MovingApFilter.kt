package com.metroalarm.domain.positioning

/**
 * Фильтр бортовых точек доступа Wi-Fi внутри поезда.
 *
 * Если один и тот же BSSID наблюдается непрерывно во время движения поезда
 * дольше порога или на нескольких разных станциях подряд, он помечается
 * как ONBOARD_AP и исключается из геолокационных якорей станций.
 */
class MovingApFilter(
    private val minContinuousMoveSpanMs: Long = 75_000L,
    private val minMoveSightingsForBlacklist: Int = 3
) {
    private data class ApTrace(
        val firstSeenMs: Long,
        var lastSeenMs: Long,
        var moveSightings: Int,
        var distinctStopsSeen: Int,
        var lastStopEpoch: Int
    )

    private val traces = HashMap<String, ApTrace>()
    private val onboardBlacklist = HashSet<String>()
    private var currentStopEpoch = 0

    val blacklistedCount: Int get() = onboardBlacklist.size

    fun markStationStopAdvanced() {
        currentStopEpoch++
    }

    fun isOnboardAp(bssid: String): Boolean = bssid in onboardBlacklist

    fun filterStationary(
        observations: List<RadioObservation>,
        isTrainMoving: Boolean
    ): List<RadioObservation> {
        val result = ArrayList<RadioObservation>(observations.size)

        for (obs in observations) {
            if (obs.type != SignalType.WIFI_BSSID) {
                result.add(obs)
                continue
            }

            if (obs.identifier in onboardBlacklist) continue

            val trace = traces[obs.identifier]
            if (trace == null) {
                traces[obs.identifier] = ApTrace(
                    firstSeenMs = obs.timestampMs,
                    lastSeenMs = obs.timestampMs,
                    moveSightings = if (isTrainMoving) 1 else 0,
                    distinctStopsSeen = if (!isTrainMoving) 1 else 0,
                    lastStopEpoch = if (!isTrainMoving) currentStopEpoch else -1
                )
                result.add(obs)
                continue
            }

            trace.lastSeenMs = maxOf(trace.lastSeenMs, obs.timestampMs)
            if (isTrainMoving) {
                trace.moveSightings++
            } else if (trace.lastStopEpoch != currentStopEpoch) {
                trace.distinctStopsSeen++
                trace.lastStopEpoch = currentStopEpoch
            }

            val spanMs = trace.lastSeenMs - trace.firstSeenMs
            val isMovingWithTrain =
                (trace.moveSightings >= minMoveSightingsForBlacklist && spanMs >= minContinuousMoveSpanMs) ||
                    trace.distinctStopsSeen >= 2

            if (isMovingWithTrain) {
                onboardBlacklist.add(obs.identifier)
            } else {
                result.add(obs)
            }
        }

        return result
    }

    fun reset() {
        traces.clear()
        onboardBlacklist.clear()
        currentStopEpoch = 0
    }
}
