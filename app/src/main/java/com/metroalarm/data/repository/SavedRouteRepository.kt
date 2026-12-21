package com.metroalarm.data.repository

import com.metroalarm.data.local.ClosedStationDao
import com.metroalarm.data.local.ClosedStationEntity
import com.metroalarm.data.local.SavedRouteDao
import com.metroalarm.data.local.SavedRouteEntity
import com.metroalarm.domain.model.SavedRoutePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SavedRouteRepository(
    private val savedRouteDao: SavedRouteDao,
    private val closedStationDao: ClosedStationDao
) {
    fun observeFavorites(cityPackId: String): Flow<List<SavedRoutePreset>> {
        return savedRouteDao.observeForCity(cityPackId).map { list ->
            list.map {
                SavedRoutePreset(
                    id = it.id,
                    cityPackId = it.cityPackId,
                    title = it.title,
                    originStationId = it.originStationId,
                    destinationStationId = it.destinationStationId,
                    preAlertStationsBefore = it.preAlertStationsBefore,
                    createdAtMs = it.createdAtMs
                )
            }
        }
    }

    suspend fun getFavoriteById(id: Long): SavedRoutePreset? {
        val it = savedRouteDao.getById(id) ?: return null
        return SavedRoutePreset(
            id = it.id,
            cityPackId = it.cityPackId,
            title = it.title,
            originStationId = it.originStationId,
            destinationStationId = it.destinationStationId,
            preAlertStationsBefore = it.preAlertStationsBefore,
            createdAtMs = it.createdAtMs
        )
    }

    suspend fun saveFavorite(
        cityPackId: String,
        title: String,
        originId: String,
        destinationId: String,
        preAlertStationsBefore: Int
    ) {
        savedRouteDao.upsert(
            SavedRouteEntity(
                cityPackId = cityPackId,
                title = title,
                originStationId = originId,
                destinationStationId = destinationId,
                preAlertStationsBefore = preAlertStationsBefore,
                createdAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun restoreFavorite(preset: SavedRoutePreset) {
        savedRouteDao.upsert(
            SavedRouteEntity(
                id = 0,
                cityPackId = preset.cityPackId,
                title = preset.title,
                originStationId = preset.originStationId,
                destinationStationId = preset.destinationStationId,
                preAlertStationsBefore = preset.preAlertStationsBefore,
                createdAtMs = if (preset.createdAtMs > 0L) preset.createdAtMs else System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteFavorite(id: Long) {
        savedRouteDao.deleteById(id)
    }

    fun observeClosedStationIds(cityPackId: String): Flow<Set<String>> {
        return closedStationDao.observeClosedIds(cityPackId).map { it.toSet() }
    }

    suspend fun setStationClosed(cityPackId: String, stationId: String, closed: Boolean) {
        if (closed) {
            closedStationDao.insert(
                ClosedStationEntity(
                    cityPackId = cityPackId,
                    stationId = stationId,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        } else {
            closedStationDao.delete(cityPackId, stationId)
        }
    }

    suspend fun clearAllClosedStations(cityPackId: String) {
        closedStationDao.clearForCity(cityPackId)
    }
}
