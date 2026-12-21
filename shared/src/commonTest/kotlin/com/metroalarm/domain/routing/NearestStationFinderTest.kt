package com.metroalarm.domain.routing

import com.metroalarm.domain.model.MetroPackCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NearestStationFinderTest {

    private val finder = NearestStationFinder()

    private fun loadSpbPack() = MetroPackCodec.decode(loadSpbPackJson()).getOrThrow()

    @Test
    fun findsNevskyProspektNearKazanCathedralCoordinates() {
        val pack = loadSpbPack()
        val match = finder.findNearest(pack, 59.9344, 30.3248)
        assertNotNull(match)
        assertEquals("l2_nevsky", match.station.id)
    }

    @Test
    fun returnsNullWhenUserIsInAnotherCityBeyondMaxDistance() {
        val pack = loadSpbPack()
        val match = finder.findNearest(pack, 55.7558, 37.6173)
        assertNull(match)
    }
}
