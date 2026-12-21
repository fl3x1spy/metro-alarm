package com.metroalarm.data.repository

import android.content.Context
import com.metroalarm.data.local.CityPackDao
import com.metroalarm.data.local.CityPackEntity
import com.metroalarm.data.local.EdgeTimingDao
import com.metroalarm.data.local.EdgeTimingStatEntity
import com.metroalarm.domain.model.MetroCityPack
import com.metroalarm.domain.model.MetroPackCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class CityPackRepository(
    private val context: Context,
    private val cityPackDao: CityPackDao,
    private val edgeTimingDao: EdgeTimingDao
) {
    fun observeCityPacks(): Flow<List<MetroCityPack>> {
        return cityPackDao.observeAll().map { entities ->
            entities.mapNotNull { entity ->
                MetroPackCodec.decodeOrNull(entity.rawJson)
            }
        }
    }

    suspend fun ensureDefaultPackLoaded() {
        val raw = context.assets.open("packs/spb_metro_pack.json")
            .bufferedReader()
            .use { it.readText() }
        val assetPack = MetroPackCodec.decodeOrNull(raw) ?: return
        val existing = cityPackDao.getById(assetPack.id)
        if (existing != null && existing.version >= assetPack.version) return
        importFromJson(raw)
    }

    suspend fun importFromJson(rawJson: String): Result<MetroCityPack> = withContext(Dispatchers.IO) {
        MetroPackCodec.decode(rawJson).mapCatching { pack ->
            cityPackDao.upsert(
                CityPackEntity(
                    id = pack.id,
                    name = pack.name,
                    version = pack.version,
                    rawJson = rawJson,
                    importedAtMs = System.currentTimeMillis()
                )
            )
            pack
        }
    }

    suspend fun loadCalibratedPack(cityPackId: String): MetroCityPack? {
        val entity = cityPackDao.getById(cityPackId) ?: return null
        val basePack = MetroPackCodec.decodeOrNull(entity.rawJson) ?: return null
        val stats = edgeTimingDao.getAllForCity(cityPackId)
            .associateBy { it.fromStationId to it.toStationId }

        if (stats.isEmpty()) return basePack

        val updatedEdges = basePack.edges.map { edge ->
            val forward = stats[edge.fromStationId to edge.toStationId]
            val backward = if (edge.bidirectional) stats[edge.toStationId to edge.fromStationId] else null
            val merged = when {
                forward != null && backward != null ->
                    (forward.smoothedTravelSec + backward.smoothedTravelSec) / 2f
                forward != null -> forward.smoothedTravelSec
                backward != null -> backward.smoothedTravelSec
                else -> null
            }
            if (merged != null) {
                val avg = merged.toInt().coerceIn(35, 600)
                edge.copy(
                    avgTravelSec = avg,
                    minTravelSec = (avg * 0.78f).toInt().coerceAtLeast(35),
                    maxTravelSec = (avg * 1.45f).toInt().coerceAtLeast(avg + 30)
                )
            } else {
                edge
            }
        }
        return basePack.copy(edges = updatedEdges)
    }

    suspend fun recordObservedEdgeDuration(
        cityPackId: String,
        fromStationId: String,
        toStationId: String,
        observedTravelSec: Int
    ) {
        if (observedTravelSec !in 30..600) return
        val existing = edgeTimingDao.getOne(cityPackId, fromStationId, toStationId)
        val newSmoothed = if (existing == null) {
            observedTravelSec.toFloat()
        } else {
            existing.smoothedTravelSec * 0.75f + observedTravelSec * 0.25f
        }
        edgeTimingDao.upsert(
            EdgeTimingStatEntity(
                cityPackId = cityPackId,
                fromStationId = fromStationId,
                toStationId = toStationId,
                smoothedTravelSec = newSmoothed,
                sampleCount = (existing?.sampleCount ?: 0) + 1,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }
}
