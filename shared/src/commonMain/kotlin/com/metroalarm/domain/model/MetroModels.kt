package com.metroalarm.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class WaterPoint(
    val x: Float,
    val y: Float
)

@Serializable
data class WaterPathSpec(
    val points: List<WaterPoint>,
    val closed: Boolean = false,
    val strokeWidthDp: Float = 5f
)

@Serializable
data class MetroCityPack(
    val id: String,
    val name: String,
    val version: Int = 1,
    val lines: List<MetroLine>,
    val stations: List<Station>,
    val edges: List<TrackEdge>,
    val transfers: List<TransferLink> = emptyList(),
    val waterPolygons: List<WaterPathSpec> = emptyList()
)

@Serializable
data class MetroLine(
    val id: String,
    val number: String,
    val name: String,
    val colorHex: String
)

@Serializable
data class Station(
    val id: String,
    val lineId: String,
    val name: String,
    val lat: Double? = null,
    val lon: Double? = null,
    val mapX: Float? = null,
    val mapY: Float? = null,
    val labelPos: String = "RIGHT",
    val isOutdoor: Boolean = false,
    val isClosedForRepair: Boolean = false,
    val defaultDwellSec: Int = 25
)

@Serializable
data class TrackEdge(
    val fromStationId: String,
    val toStationId: String,
    val avgTravelSec: Int,
    val minTravelSec: Int = (avgTravelSec * 0.78f).toInt().coerceAtLeast(35),
    val maxTravelSec: Int = (avgTravelSec * 1.45f).toInt().coerceAtLeast(avgTravelSec + 30),
    val isOutdoor: Boolean = false,
    val bidirectional: Boolean = true,
    val bendX: Float? = null,
    val bendY: Float? = null
)

@Serializable
data class TransferLink(
    val stationAId: String,
    val stationBId: String,
    val avgWalkSec: Int = 150,
    val recommendedCarHint: String? = null
)

data class DirectedTrackEdge(
    val fromStationId: String,
    val toStationId: String,
    val avgTravelSec: Int,
    val minTravelSec: Int,
    val maxTravelSec: Int,
    val isOutdoor: Boolean
)

sealed interface LegExitAction {
    data class Transfer(
        val targetLine: MetroLine,
        val targetStation: Station,
        val walkSec: Int,
        val recommendedCarHint: String? = null
    ) : LegExitAction

    data object FinalDestination : LegExitAction
}

data class SavedRoutePreset(
    val id: Long = 0,
    val cityPackId: String,
    val title: String,
    val originStationId: String,
    val destinationStationId: String,
    val preAlertStationsBefore: Int = 1,
    val createdAtMs: Long = 0L
)

data class RouteLeg(
    val legIndex: Int,
    val line: MetroLine,
    val stations: List<Station>,
    val edges: List<DirectedTrackEdge>,
    val exitAction: LegExitAction
) {
    val startStation: Station get() = stations.first()
    val targetStation: Station get() = stations.last()
    val stopsCount: Int get() = stations.drop(1).count { !it.isClosedForRepair }
    val estimatedDurationSec: Int
        get() = edges.sumOf { it.avgTravelSec } +
            stations.drop(1).dropLast(1).filter { !it.isClosedForRepair }.sumOf { it.defaultDwellSec }
}

data class RoutePlan(
    val cityPackId: String,
    val origin: Station,
    val destination: Station,
    val legs: List<RouteLeg>,
    val totalEstimatedSec: Int
) {
    val totalStops: Int get() = legs.sumOf { it.stopsCount }
    val transfersCount: Int get() = (legs.size - 1).coerceAtLeast(0)
}
