package com.metroalarm.domain.positioning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MovingApFilterTest {

    @Test
    fun onboardTrainWifiSeenAcrossMotionIsBlacklistedWhileStationaryApPasses() {
        val filter = MovingApFilter(minContinuousMoveSpanMs = 60_000L, minMoveSightingsForBlacklist = 3)
        val onboardBssid = "aa:bb:cc:00:00:01"
        val stationBssid = "11:22:33:44:55:66"

        filter.filterStationary(
            listOf(RadioObservation(SignalType.WIFI_BSSID, onboardBssid, -55, 0L)),
            isTrainMoving = true
        )
        filter.filterStationary(
            listOf(RadioObservation(SignalType.WIFI_BSSID, onboardBssid, -54, 40_000L)),
            isTrainMoving = true
        )
        val afterThird = filter.filterStationary(
            listOf(
                RadioObservation(SignalType.WIFI_BSSID, onboardBssid, -56, 80_000L),
                RadioObservation(SignalType.WIFI_BSSID, stationBssid, -62, 80_000L)
            ),
            isTrainMoving = true
        )

        assertTrue(filter.isOnboardAp(onboardBssid))
        assertFalse(filter.isOnboardAp(stationBssid))
        assertEquals(listOf(stationBssid), afterThird.map { it.identifier })
    }
}
