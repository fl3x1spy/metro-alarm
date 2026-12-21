import Foundation
import GRDB
import MetroShared

struct SavedRouteRecord: Identifiable, Hashable {
    let id: Int64
    let cityPackId: String
    let title: String
    let originStationId: String
    let destinationStationId: String
    let preAlertStationsBefore: Int
    let createdAtMs: Int64
}

/// Локальная SQLite-база данных (схема идентична Android Room v2).
final class MetroDatabase {
    private let dbQueue: DatabaseQueue

    init() throws {
        let fm = FileManager.default
        let appSupport = try fm.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        )
        let dbDir = appSupport.appendingPathComponent("database", isDirectory: true)
        try fm.createDirectory(at: dbDir, withIntermediateDirectories: true)
        let dbURL = dbDir.appendingPathComponent("metro_alarm.sqlite")
        dbQueue = try DatabaseQueue(path: dbURL.path)
        try migrator.migrate(dbQueue)
    }

    private var migrator: DatabaseMigrator {
        var migrator = DatabaseMigrator()
        migrator.registerMigration("v1_initial_schema") { db in
            try db.execute(sql: """
                CREATE TABLE IF NOT EXISTS city_packs (
                    id TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    version INTEGER NOT NULL,
                    rawJson TEXT NOT NULL,
                    importedAtMs INTEGER NOT NULL
                )
            """)
            try db.execute(sql: """
                CREATE TABLE IF NOT EXISTS station_fingerprints (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    cityPackId TEXT NOT NULL,
                    stationId TEXT NOT NULL,
                    signalType TEXT NOT NULL,
                    identifier TEXT NOT NULL,
                    rssiAvg REAL NOT NULL,
                    hitCount INTEGER NOT NULL,
                    lastSeenAtMs INTEGER NOT NULL
                )
            """)
            try db.execute(sql: """
                CREATE INDEX IF NOT EXISTS idx_fp_city_type_id
                ON station_fingerprints(cityPackId, signalType, identifier)
            """)
            try db.execute(sql: """
                CREATE INDEX IF NOT EXISTS idx_fp_city_station
                ON station_fingerprints(cityPackId, stationId)
            """)
            try db.execute(sql: """
                CREATE TABLE IF NOT EXISTS edge_timing_stats (
                    cityPackId TEXT NOT NULL,
                    fromStationId TEXT NOT NULL,
                    toStationId TEXT NOT NULL,
                    smoothedTravelSec REAL NOT NULL,
                    sampleCount INTEGER NOT NULL,
                    updatedAtMs INTEGER NOT NULL,
                    PRIMARY KEY (cityPackId, fromStationId, toStationId)
                )
            """)
            try db.execute(sql: """
                CREATE TABLE IF NOT EXISTS saved_routes (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    cityPackId TEXT NOT NULL,
                    title TEXT NOT NULL,
                    originStationId TEXT NOT NULL,
                    destinationStationId TEXT NOT NULL,
                    preAlertStationsBefore INTEGER NOT NULL,
                    createdAtMs INTEGER NOT NULL
                )
            """)
            try db.execute(sql: """
                CREATE UNIQUE INDEX IF NOT EXISTS idx_saved_routes_unique
                ON saved_routes(cityPackId, originStationId, destinationStationId)
            """)
            try db.execute(sql: """
                CREATE TABLE IF NOT EXISTS closed_stations (
                    cityPackId TEXT NOT NULL,
                    stationId TEXT NOT NULL,
                    updatedAtMs INTEGER NOT NULL,
                    PRIMARY KEY (cityPackId, stationId)
                )
            """)
        }
        return migrator
    }

    // MARK: - City Packs

    func ensureDefaultPackLoaded() throws {
        guard let url = Bundle.main.url(forResource: "spb_metro_pack", withExtension: "json"),
              let raw = try? String(contentsOf: url, encoding: .utf8),
              let assetPack = MetroPackCodec.shared.decodeOrNull(rawJson: raw) else {
            return
        }
        let existingVersion: Int? = try dbQueue.read { db in
            try Int.fetchOne(db, sql: "SELECT version FROM city_packs WHERE id = ?", arguments: [assetPack.id])
        }
        if let v = existingVersion, v >= Int(assetPack.version) {
            return
        }
        _ = try importPack(rawJson: raw)
    }

    func fetchCityPacks() throws -> [MetroCityPack] {
        try dbQueue.read { db in
            let rows = try Row.fetchAll(db, sql: "SELECT rawJson FROM city_packs ORDER BY importedAtMs ASC")
            return rows.compactMap { row in
                guard let raw: String = row["rawJson"] else { return nil }
                return MetroPackCodec.shared.decodeOrNull(rawJson: raw)
            }
        }
    }

    func importPack(rawJson: String) throws -> MetroCityPack {
        if let errorMessage = MetroPackCodec.shared.validateJsonError(rawJson: rawJson) {
            throw NSError(domain: "MetroPack", code: 1, userInfo: [NSLocalizedDescriptionKey: errorMessage])
        }
        guard let pack = MetroPackCodec.shared.decodeOrNull(rawJson: rawJson) else {
            throw NSError(domain: "MetroPack", code: 2, userInfo: [NSLocalizedDescriptionKey: "Не удалось разобрать JSON-пакет"])
        }
        let now = PlatformClock.shared.currentTimeMillis()
        try dbQueue.write { db in
            try db.execute(
                sql: """
                    INSERT OR REPLACE INTO city_packs (id, name, version, rawJson, importedAtMs)
                    VALUES (?, ?, ?, ?, ?)
                """,
                arguments: [pack.id, pack.name, Int(pack.version), rawJson, now]
            )
        }
        return pack
    }

    func loadCalibratedPack(cityPackId: String) throws -> MetroCityPack? {
        try dbQueue.read { db in
            guard let raw = try String.fetchOne(
                db,
                sql: "SELECT rawJson FROM city_packs WHERE id = ? LIMIT 1",
                arguments: [cityPackId]
            ),
                  let basePack = MetroPackCodec.shared.decodeOrNull(rawJson: raw) else {
                return nil
            }
            let rows = try Row.fetchAll(
                db,
                sql: "SELECT fromStationId, toStationId, smoothedTravelSec FROM edge_timing_stats WHERE cityPackId = ?",
                arguments: [cityPackId]
            )
            if rows.isEmpty { return basePack }

            var stats: [String: Float] = [:]
            for row in rows {
                let from: String = row["fromStationId"]
                let to: String = row["toStationId"]
                let sec: Double = row["smoothedTravelSec"]
                stats["\(from)->\(to)"] = Float(sec)
            }

            let updatedEdges: [TrackEdge] = basePack.edges.map { edge in
                let forward = stats["\(edge.fromStationId)->\(edge.toStationId)"]
                let backward = edge.bidirectional ? stats["\(edge.toStationId)->\(edge.fromStationId)"] : nil
                let merged: Float?
                switch (forward, backward) {
                case let (f?, b?): merged = (f + b) / 2.0
                case let (f?, nil): merged = f
                case let (nil, b?): merged = b
                default: merged = nil
                }
                guard let m = merged else { return edge }
                let avg = Int32(min(max(Int(m), 35), 600))
                let minSec = Int32(max(Int(Float(avg) * 0.78), 35))
                let maxSec = Int32(max(Int(Float(avg) * 1.45), Int(avg) + 30))
                return TrackEdge(
                    fromStationId: edge.fromStationId,
                    toStationId: edge.toStationId,
                    avgTravelSec: avg,
                    minTravelSec: minSec,
                    maxTravelSec: maxSec,
                    isOutdoor: edge.isOutdoor,
                    bidirectional: edge.bidirectional,
                    bendX: edge.bendX,
                    bendY: edge.bendY
                )
            }

            return MetroCityPack(
                id: basePack.id,
                name: basePack.name,
                version: basePack.version,
                lines: basePack.lines,
                stations: basePack.stations,
                edges: updatedEdges,
                transfers: basePack.transfers,
                waterPolygons: basePack.waterPolygons
            )
        }
    }

    func recordObservedEdgeDuration(
        cityPackId: String,
        fromStationId: String,
        toStationId: String,
        observedTravelSec: Int
    ) throws {
        guard (30...600).contains(observedTravelSec) else { return }
        let now = PlatformClock.shared.currentTimeMillis()
        try dbQueue.write { db in
            let existing = try Row.fetchOne(
                db,
                sql: """
                    SELECT smoothedTravelSec, sampleCount FROM edge_timing_stats
                    WHERE cityPackId = ? AND fromStationId = ? AND toStationId = ?
                """,
                arguments: [cityPackId, fromStationId, toStationId]
            )
            let smoothed: Double
            let sampleCount: Int
            if let existing {
                let prev: Double = existing["smoothedTravelSec"]
                let count: Int = existing["sampleCount"]
                smoothed = prev * 0.75 + Double(observedTravelSec) * 0.25
                sampleCount = count + 1
            } else {
                smoothed = Double(observedTravelSec)
                sampleCount = 1
            }
            try db.execute(
                sql: """
                    INSERT OR REPLACE INTO edge_timing_stats
                    (cityPackId, fromStationId, toStationId, smoothedTravelSec, sampleCount, updatedAtMs)
                    VALUES (?, ?, ?, ?, ?, ?)
                """,
                arguments: [cityPackId, fromStationId, toStationId, smoothed, sampleCount, now]
            )
        }
    }

    // MARK: - Favorites

    func fetchFavorites(cityPackId: String) throws -> [SavedRouteRecord] {
        try dbQueue.read { db in
            let rows = try Row.fetchAll(
                db,
                sql: "SELECT * FROM saved_routes WHERE cityPackId = ? ORDER BY createdAtMs DESC",
                arguments: [cityPackId]
            )
            return rows.map { row in
                SavedRouteRecord(
                    id: row["id"],
                    cityPackId: row["cityPackId"],
                    title: row["title"],
                    originStationId: row["originStationId"],
                    destinationStationId: row["destinationStationId"],
                    preAlertStationsBefore: row["preAlertStationsBefore"],
                    createdAtMs: row["createdAtMs"]
                )
            }
        }
    }

    func saveFavorite(
        cityPackId: String,
        title: String,
        originId: String,
        destinationId: String,
        preAlertStationsBefore: Int
    ) throws {
        let now = PlatformClock.shared.currentTimeMillis()
        try dbQueue.write { db in
            try db.execute(
                sql: """
                    INSERT OR REPLACE INTO saved_routes
                    (cityPackId, title, originStationId, destinationStationId, preAlertStationsBefore, createdAtMs)
                    VALUES (?, ?, ?, ?, ?, ?)
                """,
                arguments: [cityPackId, title, originId, destinationId, preAlertStationsBefore, now]
            )
        }
    }

    func restoreFavorite(_ record: SavedRouteRecord) throws {
        let ts = record.createdAtMs > 0 ? record.createdAtMs : PlatformClock.shared.currentTimeMillis()
        try dbQueue.write { db in
            try db.execute(
                sql: """
                    INSERT OR REPLACE INTO saved_routes
                    (cityPackId, title, originStationId, destinationStationId, preAlertStationsBefore, createdAtMs)
                    VALUES (?, ?, ?, ?, ?, ?)
                """,
                arguments: [
                    record.cityPackId,
                    record.title,
                    record.originStationId,
                    record.destinationStationId,
                    record.preAlertStationsBefore,
                    ts
                ]
            )
        }
    }

    func deleteFavorite(id: Int64) throws {
        try dbQueue.write { db in
            try db.execute(sql: "DELETE FROM saved_routes WHERE id = ?", arguments: [id])
        }
    }

    // MARK: - Closed Stations

    func fetchClosedStationIds(cityPackId: String) throws -> Set<String> {
        try dbQueue.read { db in
            let ids = try String.fetchAll(
                db,
                sql: "SELECT stationId FROM closed_stations WHERE cityPackId = ?",
                arguments: [cityPackId]
            )
            return Set(ids)
        }
    }

    func setStationClosed(cityPackId: String, stationId: String, closed: Bool) throws {
        let now = PlatformClock.shared.currentTimeMillis()
        try dbQueue.write { db in
            if closed {
                try db.execute(
                    sql: """
                        INSERT OR REPLACE INTO closed_stations (cityPackId, stationId, updatedAtMs)
                        VALUES (?, ?, ?)
                    """,
                    arguments: [cityPackId, stationId, now]
                )
            } else {
                try db.execute(
                    sql: "DELETE FROM closed_stations WHERE cityPackId = ? AND stationId = ?",
                    arguments: [cityPackId, stationId]
                )
            }
        }
    }

    func clearAllClosedStations(cityPackId: String) throws {
        try dbQueue.write { db in
            try db.execute(sql: "DELETE FROM closed_stations WHERE cityPackId = ?", arguments: [cityPackId])
        }
    }

    // MARK: - Fingerprints (резерв под BLE/iBeacon и совместимость экспорта с Android)

    func fingerprintCount(cityPackId: String) throws -> Int {
        try dbQueue.read { db in
            try Int.fetchOne(
                db,
                sql: "SELECT COUNT(*) FROM station_fingerprints WHERE cityPackId = ?",
                arguments: [cityPackId]
            ) ?? 0
        }
    }

    func clearFingerprints(cityPackId: String) throws {
        try dbQueue.write { db in
            try db.execute(sql: "DELETE FROM station_fingerprints WHERE cityPackId = ?", arguments: [cityPackId])
        }
    }
}
