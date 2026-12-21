package com.metroalarm.domain.routing

import com.metroalarm.domain.model.MetroCityPack
import com.metroalarm.domain.model.Station
import com.metroalarm.domain.positioning.HybridPositionTracker

data class NearestStationMatch(
    val station: Station,
    val distanceMeters: Int
)

/**
 * Находит ближайшую станцию метро по наземным координатам (GPS/Network)
 * до спуска под землю.
 */
class NearestStationFinder {

    fun findNearest(
        pack: MetroCityPack,
        lat: Double,
        lon: Double,
        maxDistanceMeters: Double = 5_000.0
    ): NearestStationMatch? {
        var bestStation: Station? = null
        var bestDist = Double.MAX_VALUE

        for (station in pack.stations) {
            val sLat = station.lat ?: continue
            val sLon = station.lon ?: continue
            val dist = HybridPositionTracker.haversineMeters(lat, lon, sLat, sLon)
            if (dist < bestDist) {
                bestDist = dist
                bestStation = station
            }
        }

        val found = bestStation ?: return null
        if (bestDist > maxDistanceMeters) return null
        return NearestStationMatch(
            station = found,
            distanceMeters = bestDist.toInt()
        )
    }
}
