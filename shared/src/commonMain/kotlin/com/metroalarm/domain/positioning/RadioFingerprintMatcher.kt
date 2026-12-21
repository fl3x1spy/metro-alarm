package com.metroalarm.domain.positioning

import com.metroalarm.domain.model.Station

/**
 * Сопоставляет текущие очищенные радио-наблюдения (стационарные Wi-Fi BSSID и Cell-ID)
 * с накопленными отпечатками станций на активной ветке маршрута.
 */
class RadioFingerprintMatcher {

    data class MatchResult(
        val stationIndex: Int,
        val stationId: String,
        val score: Float,
        val sourceSummary: String
    )

    fun matchOnLeg(
        legStations: List<Station>,
        observations: List<RadioObservation>,
        profiles: Map<String, StationFingerprintProfile>
    ): MatchResult? {
        if (observations.isEmpty() || profiles.isEmpty()) return null

        var bestIndex = -1
        var bestScore = 0f
        var bestSummary = ""

        for (index in legStations.indices) {
            val station = legStations[index]
            val profile = profiles[station.id] ?: continue

            var score = 0f
            var wifiHits = 0
            var cellHits = 0

            for (obs in observations) {
                val rssiFactor = ((obs.rssiDbm + 100f) / 45f).coerceIn(0.35f, 1.3f)
                when (obs.type) {
                    SignalType.WIFI_BSSID -> {
                        val w = profile.wifiBssids[obs.identifier]
                        if (w != null) {
                            score += w * rssiFactor
                            wifiHits++
                        }
                    }

                    SignalType.CELL_ID -> {
                        val w = profile.cellIds[obs.identifier]
                        if (w != null) {
                            score += w * 1.4f * rssiFactor
                            cellHits++
                        }
                    }
                }
            }

            // Порог защиты от случайного одиночного шума
            val confident = cellHits >= 1 || wifiHits >= 2 || score >= 1.6f
            if (confident && score > bestScore) {
                bestScore = score
                bestIndex = index
                bestSummary = buildString {
                    if (wifiHits > 0) append("Wi-Fi×$wifiHits")
                    if (wifiHits > 0 && cellHits > 0) append(" + ")
                    if (cellHits > 0) append("Cell×$cellHits")
                }
            }
        }

        return if (bestIndex >= 0) {
            MatchResult(
                stationIndex = bestIndex,
                stationId = legStations[bestIndex].id,
                score = bestScore,
                sourceSummary = bestSummary
            )
        } else {
            null
        }
    }
}
