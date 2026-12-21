package com.metroalarm.domain.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Общий парсер и валидатор JSON-пакетов городов для Android и iOS.
 */
object MetroPackCodec {
    const val MAX_PACK_JSON_CHARS = 2 * 1024 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun decode(rawJson: String): Result<MetroCityPack> = runCatching {
        require(rawJson.length <= MAX_PACK_JSON_CHARS) { "Файл слишком большой (максимум 2 МБ)" }
        val pack = json.decodeFromString<MetroCityPack>(rawJson)
        validate(pack)
        pack
    }

    fun decodeOrNull(rawJson: String): MetroCityPack? = runCatching {
        json.decodeFromString<MetroCityPack>(rawJson)
    }.getOrNull()

    /**
     * Удобная обёртка для вызова из Swift без Result<T> generic interop.
     * Возвращает null при успехе или текст ошибки при невалидном пакете.
     */
    fun validateJsonError(rawJson: String): String? =
        decode(rawJson).exceptionOrNull()?.message

    fun encode(pack: MetroCityPack): String = json.encodeToString(pack)

    fun validate(pack: MetroCityPack) {
        require(pack.id.isNotBlank()) { "Пустой id пакета" }
        require(pack.lines.isNotEmpty()) { "Пакет должен содержать хотя бы одну линию" }
        require(pack.stations.size >= 2) { "Пакет должен содержать минимум 2 станции" }
        val lineIds = pack.lines.map { it.id }.toSet()
        val stationIds = pack.stations.map { it.id }.toSet()
        require(pack.stations.all { it.lineId in lineIds }) { "Есть станция с несуществующей линией" }
        require(pack.edges.all { it.fromStationId in stationIds && it.toStationId in stationIds }) {
            "Есть перегон с несуществующей станцией"
        }
        require(pack.transfers.all { it.stationAId in stationIds && it.stationBId in stationIds }) {
            "Есть пересадка с несуществующей станцией"
        }
        pack.waterPolygons.forEach { poly ->
            val minPoints = if (poly.closed) 3 else 2
            require(poly.points.size >= minPoints) {
                "Полигон водоёма содержит недостаточно точек"
            }
            require(poly.strokeWidthDp > 0f && poly.strokeWidthDp.isFinite()) {
                "Некорректная толщина линии водоёма"
            }
            require(poly.points.all { it.x.isFinite() && it.y.isFinite() && it.x in -0.5f..1.5f && it.y in -0.5f..1.5f }) {
                "Координаты водоёма вне допустимого диапазона"
            }
        }
    }
}
