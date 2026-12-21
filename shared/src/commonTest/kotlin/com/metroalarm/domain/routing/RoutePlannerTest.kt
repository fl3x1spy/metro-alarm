package com.metroalarm.domain.routing

import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.model.MetroPackCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoutePlannerTest {

    private val planner = RoutePlanner()

    private fun loadSpbPack() = MetroPackCodec.decode(loadSpbPackJson()).getOrThrow()

    @Test
    fun singleLineRouteBuildsOneLegEndingAtFinalDestination() {
        val pack = loadSpbPack()
        val plan = planner.findRoute(pack, "l1_devyatkino", "l1_vosstaniya")

        assertNotNull(plan)
        assertEquals(1, plan.legs.size)
        assertEquals(9, plan.totalStops)
        assertEquals(0, plan.transfersCount)
        assertTrue(plan.legs.first().exitAction is LegExitAction.FinalDestination)
    }

    @Test
    fun multiLineRouteSplitsIntoLegsAtSpbTransferHub() {
        val pack = loadSpbPack()
        val plan = planner.findRoute(pack, "l1_devyatkino", "l2_moskovskaya")

        assertNotNull(plan)
        assertEquals(2, plan.legs.size)
        assertEquals(1, plan.transfersCount)

        val firstExit = plan.legs[0].exitAction
        assertTrue(firstExit is LegExitAction.Transfer)
        assertEquals("l1_tekhnologichesky", plan.legs[0].targetStation.id)
        assertEquals("l2_tekhnologichesky", firstExit.targetStation.id)
        assertEquals("l2_moskovskaya", plan.legs[1].targetStation.id)
    }

    @Test
    fun sameOriginAndDestinationReturnsNull() {
        val pack = loadSpbPack()
        assertNull(planner.findRoute(pack, "l2_nevsky", "l2_nevsky"))
    }

    @Test
    fun brownLine6ConnectsYugoZapadnayaToLine1ViaPutilovskayaTransfer() {
        val pack = loadSpbPack()
        val plan = planner.findRoute(pack, "l6_yugo_zapadnaya", "l1_narvskaya")

        assertNotNull(plan)
        assertEquals(6, pack.lines.size)
        assertEquals(2, plan.legs.size)
        assertEquals("l6_putilovskaya", plan.legs[0].targetStation.id)
        val transfer = plan.legs[0].exitAction as LegExitAction.Transfer
        assertEquals("l1_kirovsky", transfer.targetStation.id)
        assertEquals("l1_narvskaya", plan.legs[1].targetStation.id)
    }

    @Test
    fun findAlternativeRoutesReturnsMultipleDistinctOptions() {
        val pack = loadSpbPack()
        val routes = planner.findAlternativeRoutes(pack, "l1_devyatkino", "l2_sennaya", maxRoutes = 3)
        assertTrue(routes.size >= 2)
    }

    @Test
    fun closedStationCannotBeDestinationAndIsSkippedInStopsCount() {
        val pack = loadSpbPack()
        val closed = setOf("l2_frunzenskaya")
        assertNull(planner.findRoute(pack, "l2_tekhnologichesky", "l2_frunzenskaya", closedStationIds = closed))

        val passThrough = planner.findRoute(pack, "l2_tekhnologichesky", "l2_moskovskie_vorota", closedStationIds = closed)
        assertNotNull(passThrough)
        assertEquals(1, passThrough.totalStops)
    }
}
