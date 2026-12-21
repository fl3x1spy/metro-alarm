package com.metroalarm.domain.routing

import com.metroalarm.domain.model.DirectedTrackEdge
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.model.MetroCityPack
import com.metroalarm.domain.model.MetroLine
import com.metroalarm.domain.model.RouteLeg
import com.metroalarm.domain.model.RoutePlan
import com.metroalarm.domain.model.Station

/**
 * Построитель маршрутов по графу метрополитена на базе алгоритма Дейкстры.
 * Учитывает время перегонов, закрытые станции (проезд транзитом без остановки),
 * время стоянок на открытых станциях и поиск альтернативных маршрутов.
 */
class RoutePlanner {

    private class MinIntHeap {
        private val items = ArrayList<Pair<String, Int>>()

        fun isNotEmpty(): Boolean = items.isNotEmpty()

        fun add(element: Pair<String, Int>) {
            items.add(element)
            var i = items.lastIndex
            while (i > 0) {
                val parent = (i - 1) / 2
                if (items[i].second >= items[parent].second) break
                val tmp = items[i]
                items[i] = items[parent]
                items[parent] = tmp
                i = parent
            }
        }

        fun poll(): Pair<String, Int>? {
            if (items.isEmpty()) return null
            val top = items[0]
            val last = items.removeAt(items.lastIndex)
            if (items.isNotEmpty()) {
                items[0] = last
                var i = 0
                while (true) {
                    val left = 2 * i + 1
                    val right = 2 * i + 2
                    var smallest = i
                    if (left < items.size && items[left].second < items[smallest].second) smallest = left
                    if (right < items.size && items[right].second < items[smallest].second) smallest = right
                    if (smallest == i) break
                    val tmp = items[i]
                    items[i] = items[smallest]
                    items[smallest] = tmp
                    i = smallest
                }
            }
            return top
        }
    }

    private sealed interface GraphStep {
        val toId: String
        val costSec: Int

        data class Ride(
            val edge: DirectedTrackEdge,
            override val costSec: Int
        ) : GraphStep {
            override val toId: String get() = edge.toStationId
        }

        data class Transfer(
            override val toId: String,
            val walkSec: Int,
            val recommendedCarHint: String?,
            override val costSec: Int
        ) : GraphStep
    }

    fun findRoute(
        pack: MetroCityPack,
        fromStationId: String,
        toStationId: String,
        transferPenaltySec: Int = 60,
        closedStationIds: Set<String> = emptySet()
    ): RoutePlan? {
        return findSingleRoute(
            pack = pack,
            fromStationId = fromStationId,
            toStationId = toStationId,
            transferPenaltySec = transferPenaltySec,
            closedStationIds = closedStationIds,
            blockedTransferPairs = emptySet()
        )
    }

    fun findAlternativeRoutes(
        pack: MetroCityPack,
        fromStationId: String,
        toStationId: String,
        closedStationIds: Set<String> = emptySet(),
        maxRoutes: Int = 3
    ): List<RoutePlan> {
        val primary = findSingleRoute(
            pack = pack,
            fromStationId = fromStationId,
            toStationId = toStationId,
            transferPenaltySec = 60,
            closedStationIds = closedStationIds,
            blockedTransferPairs = emptySet()
        ) ?: return emptyList()

        val candidates = ArrayList<RoutePlan>()
        candidates.add(primary)

        // Вариант с приоритетом минимума пересадок
        findSingleRoute(
            pack = pack,
            fromStationId = fromStationId,
            toStationId = toStationId,
            transferPenaltySec = 900,
            closedStationIds = closedStationIds,
            blockedTransferPairs = emptySet()
        )?.let { candidates.add(it) }

        // Варианты в обход каждого пересадочного узла основного маршрута
        for (leg in primary.legs) {
            val exit = leg.exitAction
            if (exit is LegExitAction.Transfer) {
                val blocked = setOf(
                    leg.targetStation.id to exit.targetStation.id,
                    exit.targetStation.id to leg.targetStation.id
                )
                findSingleRoute(
                    pack = pack,
                    fromStationId = fromStationId,
                    toStationId = toStationId,
                    transferPenaltySec = 60,
                    closedStationIds = closedStationIds,
                    blockedTransferPairs = blocked
                )?.let { candidates.add(it) }
            }
        }

        val seenSignatures = HashSet<String>()
        return candidates
            .filter { plan ->
                val sig = plan.legs.joinToString("|") { leg ->
                    leg.stations.joinToString(",") { it.id }
                }
                seenSignatures.add(sig)
            }
            .sortedWith(compareBy<RoutePlan> { it.totalEstimatedSec }.thenBy { it.transfersCount })
            .take(maxRoutes)
    }

    private fun findSingleRoute(
        pack: MetroCityPack,
        fromStationId: String,
        toStationId: String,
        transferPenaltySec: Int,
        closedStationIds: Set<String>,
        blockedTransferPairs: Set<Pair<String, String>>
    ): RoutePlan? {
        if (fromStationId == toStationId) return null

        val effectiveClosed = closedStationIds + pack.stations.filter { it.isClosedForRepair }.map { it.id }
        if (fromStationId in effectiveClosed || toStationId in effectiveClosed) return null

        val stationMap = pack.stations.associateBy { it.id }
            .mapValues { (id, st) -> if (id in effectiveClosed) st.copy(isClosedForRepair = true) else st }
        val lineMap = pack.lines.associateBy { it.id }

        if (fromStationId !in stationMap || toStationId !in stationMap) return null

        val adjacency = buildAdjacency(
            pack = pack,
            stationMap = stationMap,
            transferPenaltySec = transferPenaltySec,
            closedStationIds = effectiveClosed,
            blockedTransferPairs = blockedTransferPairs
        )

        val dist = HashMap<String, Int>(pack.stations.size).apply { put(fromStationId, 0) }
        val prevStep = HashMap<String, Pair<String, GraphStep>>()
        val queue = MinIntHeap()
        queue.add(fromStationId to 0)

        while (queue.isNotEmpty()) {
            val (currentId, currentCost) = queue.poll() ?: break
            if (currentCost > (dist[currentId] ?: Int.MAX_VALUE)) continue
            if (currentId == toStationId) break

            for (step in adjacency[currentId].orEmpty()) {
                val nextCost = currentCost + step.costSec
                if (nextCost < (dist[step.toId] ?: Int.MAX_VALUE)) {
                    dist[step.toId] = nextCost
                    prevStep[step.toId] = currentId to step
                    queue.add(step.toId to nextCost)
                }
            }
        }

        if (!prevStep.containsKey(toStationId)) return null

        val rawSteps = ArrayList<Pair<String, GraphStep>>()
        var cursor = toStationId
        while (cursor != fromStationId) {
            val (prevId, step) = prevStep[cursor] ?: return null
            rawSteps.add(prevId to step)
            cursor = prevId
        }
        rawSteps.reverse()

        val trimmedSteps = trimTerminalTransfers(rawSteps)
        if (trimmedSteps.isEmpty()) return null

        val legs = splitIntoLegs(trimmedSteps, stationMap, lineMap)
        if (legs.isEmpty()) return null

        val totalSec = legs.sumOf { it.estimatedDurationSec } +
            legs.mapNotNull { (it.exitAction as? LegExitAction.Transfer)?.walkSec }.sum()

        return RoutePlan(
            cityPackId = pack.id,
            origin = legs.first().startStation,
            destination = legs.last().targetStation,
            legs = legs,
            totalEstimatedSec = totalSec
        )
    }

    private fun buildAdjacency(
        pack: MetroCityPack,
        stationMap: Map<String, Station>,
        transferPenaltySec: Int,
        closedStationIds: Set<String>,
        blockedTransferPairs: Set<Pair<String, String>>
    ): Map<String, List<GraphStep>> {
        val map = HashMap<String, MutableList<GraphStep>>()

        fun addRide(fromId: String, toId: String, avgSec: Int, minSec: Int, maxSec: Int, isOutdoor: Boolean) {
            val targetClosed = toId in closedStationIds
            // Закрытую станцию поезд проезжает транзитом (без времени стоянки, быстрее на ~10с)
            val dwell = if (targetClosed) 0 else (stationMap[toId]?.defaultDwellSec ?: 25)
            val rideTime = if (targetClosed) (avgSec - 10).coerceAtLeast(25) else avgSec
            val edge = DirectedTrackEdge(fromId, toId, rideTime, minSec, maxSec, isOutdoor)
            map.getOrPut(fromId) { mutableListOf() }.add(GraphStep.Ride(edge, rideTime + dwell))
        }

        for (edge in pack.edges) {
            addRide(
                edge.fromStationId,
                edge.toStationId,
                edge.avgTravelSec,
                edge.minTravelSec,
                edge.maxTravelSec,
                edge.isOutdoor
            )
            if (edge.bidirectional) {
                addRide(
                    edge.toStationId,
                    edge.fromStationId,
                    edge.avgTravelSec,
                    edge.minTravelSec,
                    edge.maxTravelSec,
                    edge.isOutdoor
                )
            }
        }

        for (transfer in pack.transfers) {
            if (transfer.stationAId in closedStationIds || transfer.stationBId in closedStationIds) continue
            if ((transfer.stationAId to transfer.stationBId) in blockedTransferPairs) continue
            val cost = transfer.avgWalkSec + transferPenaltySec
            map.getOrPut(transfer.stationAId) { mutableListOf() }
                .add(GraphStep.Transfer(transfer.stationBId, transfer.avgWalkSec, transfer.recommendedCarHint, cost))
            map.getOrPut(transfer.stationBId) { mutableListOf() }
                .add(GraphStep.Transfer(transfer.stationAId, transfer.avgWalkSec, transfer.recommendedCarHint, cost))
        }

        return map
    }

    private fun trimTerminalTransfers(
        steps: List<Pair<String, GraphStep>>
    ): List<Pair<String, GraphStep>> {
        var start = 0
        var end = steps.size
        while (start < end && steps[start].second is GraphStep.Transfer) {
            start++
        }
        while (end > start && steps[end - 1].second is GraphStep.Transfer) {
            end--
        }
        return steps.subList(start, end)
    }

    private fun splitIntoLegs(
        steps: List<Pair<String, GraphStep>>,
        stationMap: Map<String, Station>,
        lineMap: Map<String, MetroLine>
    ): List<RouteLeg> {
        val legs = mutableListOf<RouteLeg>()
        var currentStations = mutableListOf<Station>()
        var currentEdges = mutableListOf<DirectedTrackEdge>()
        var legIndex = 0

        for (i in steps.indices) {
            val (fromId, step) = steps[i]
            when (step) {
                is GraphStep.Ride -> {
                    if (currentStations.isEmpty()) {
                        currentStations.add(stationMap.getValue(fromId))
                    }
                    currentStations.add(stationMap.getValue(step.edge.toStationId))
                    currentEdges.add(step.edge)
                }

                is GraphStep.Transfer -> {
                    if (currentStations.isNotEmpty() && currentEdges.isNotEmpty()) {
                        val line = lineMap.getValue(currentStations.first().lineId)
                        val targetStation = stationMap.getValue(step.toId)
                        val targetLine = lineMap.getValue(targetStation.lineId)
                        legs.add(
                            RouteLeg(
                                legIndex = legIndex++,
                                line = line,
                                stations = currentStations.toList(),
                                edges = currentEdges.toList(),
                                exitAction = LegExitAction.Transfer(
                                    targetLine = targetLine,
                                    targetStation = targetStation,
                                    walkSec = step.walkSec,
                                    recommendedCarHint = step.recommendedCarHint
                                )
                            )
                        )
                        currentStations = mutableListOf()
                        currentEdges = mutableListOf()
                    }
                }
            }
        }

        if (currentStations.isNotEmpty() && currentEdges.isNotEmpty()) {
            val line = lineMap.getValue(currentStations.first().lineId)
            legs.add(
                RouteLeg(
                    legIndex = legIndex,
                    line = line,
                    stations = currentStations.toList(),
                    edges = currentEdges.toList(),
                    exitAction = LegExitAction.FinalDestination
                )
            )
        }

        return legs
    }
}
