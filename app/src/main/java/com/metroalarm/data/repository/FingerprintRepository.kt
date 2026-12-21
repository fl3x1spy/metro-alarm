package com.metroalarm.data.repository

import com.metroalarm.data.local.FingerprintDao
import com.metroalarm.data.local.StationFingerprintEntity
import com.metroalarm.domain.positioning.RadioObservation
import com.metroalarm.domain.positioning.SignalType
import com.metroalarm.domain.positioning.StationFingerprintProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ExportedFingerprintItem(
    val stationId: String,
    val signalType: String,
    val identifier: String,
    val rssiAvg: Float,
    val hitCount: Int
)

@Serializable
data class ExportedFingerprintBundle(
    val cityPackId: String,
    val items: List<ExportedFingerprintItem>
)

class FingerprintRepository(
    private val fingerprintDao: FingerprintDao
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }
    fun observeFingerprintCount(cityPackId: String): Flow<Int> =
        fingerprintDao.observeCount(cityPackId)

    suspend fun loadStationProfiles(cityPackId: String): Map<String, StationFingerprintProfile> {
        val all = fingerprintDao.getAllForCity(cityPackId)
        return all.groupBy { it.stationId }.mapValues { (stationId, items) ->
            val wifiWeights = HashMap<String, Float>()
            val cellWeights = HashMap<String, Float>()
            for (item in items) {
                val weight = (1f + item.hitCount * 0.25f).coerceAtMost(3.0f)
                when (item.signalType) {
                    SignalType.WIFI_BSSID.name -> wifiWeights[item.identifier] = weight
                    SignalType.CELL_ID.name -> cellWeights[item.identifier] = weight
                }
            }
            StationFingerprintProfile(
                stationId = stationId,
                wifiBssids = wifiWeights,
                cellIds = cellWeights
            )
        }
    }

    suspend fun learnStationObservations(
        cityPackId: String,
        stationId: String,
        observations: List<RadioObservation>
    ) {
        val now = System.currentTimeMillis()
        for (obs in observations) {
            val existing = fingerprintDao.findExact(
                cityPackId = cityPackId,
                stationId = stationId,
                signalType = obs.type.name,
                identifier = obs.identifier
            )
            if (existing == null) {
                fingerprintDao.upsert(
                    StationFingerprintEntity(
                        cityPackId = cityPackId,
                        stationId = stationId,
                        signalType = obs.type.name,
                        identifier = obs.identifier,
                        rssiAvg = obs.rssiDbm.toFloat(),
                        hitCount = 1,
                        lastSeenAtMs = now
                    )
                )
            } else {
                fingerprintDao.upsert(
                    existing.copy(
                        rssiAvg = existing.rssiAvg * 0.7f + obs.rssiDbm * 0.3f,
                        hitCount = existing.hitCount + 1,
                        lastSeenAtMs = now
                    )
                )
            }
        }
    }

    suspend fun clearCityFingerprints(cityPackId: String) {
        fingerprintDao.clearForCity(cityPackId)
    }

    suspend fun exportFingerprintsJson(cityPackId: String): String = withContext(Dispatchers.IO) {
        val list = fingerprintDao.getAllForCity(cityPackId)
        val bundle = ExportedFingerprintBundle(
            cityPackId = cityPackId,
            items = list.map {
                ExportedFingerprintItem(
                    stationId = it.stationId,
                    signalType = it.signalType,
                    identifier = it.identifier,
                    rssiAvg = it.rssiAvg,
                    hitCount = it.hitCount
                )
            }
        )
        json.encodeToString(bundle)
    }

    suspend fun importFingerprintsJson(rawJson: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(rawJson.length <= MAX_FP_JSON_CHARS) { "Файл слишком большой (максимум 4 МБ)" }
            val bundle = json.decodeFromString<ExportedFingerprintBundle>(rawJson)
            require(bundle.cityPackId.isNotBlank()) { "Пустой cityPackId в файле отпечатков" }
            val validSignalTypes = SignalType.entries.map { it.name }.toSet()
            val now = System.currentTimeMillis()
            val entities = bundle.items.map { item ->
                require(item.stationId.isNotBlank() && item.identifier.isNotBlank()) {
                    "Найдена запись отпечатка без stationId или identifier"
                }
                require(item.signalType in validSignalTypes) {
                    "Неизвестный тип сигнала: ${item.signalType}"
                }
                StationFingerprintEntity(
                    cityPackId = bundle.cityPackId,
                    stationId = item.stationId,
                    signalType = item.signalType,
                    identifier = item.identifier,
                    rssiAvg = item.rssiAvg,
                    hitCount = item.hitCount.coerceAtLeast(1),
                    lastSeenAtMs = now
                )
            }
            fingerprintDao.mergeBatch(entities, now)
        }
    }

    companion object {
        private const val MAX_FP_JSON_CHARS = 4 * 1024 * 1024
    }
}
