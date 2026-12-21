import Foundation
import MetroShared

struct TelemetryEntry: Codable, Identifiable, Hashable {
    var id: String { "\(timestampMs)-\(kind)-\(message)" }
    let timestampMs: Int64
    let kind: String
    let message: String
}

/// Пишет диагностический JSONL-лог поездки в Application Support/telemetry/
/// для анализа срабатываний акселерометра, барометра и будильника на iPhone.
final class RideTelemetryLogger: ObservableObject {
    @Published private(set) var entries: [TelemetryEntry] = []

    private let maxInMemory = 300
    private var activeLogURL: URL?
    private let encoder = JSONEncoder()
    private let queue = DispatchQueue(label: "com.metroalarm.ios.telemetry")

    private var telemetryDirectory: URL? {
        let fm = FileManager.default
        guard let base = try? fm.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        ) else {
            return nil
        }
        let dir = base.appendingPathComponent("telemetry", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    func startNewSession(routeLabel: String, isReplay: Bool = false) {
        queue.sync {
            if isReplay {
                activeLogURL = nil
            } else if let dir = telemetryDirectory {
                let fmt = DateFormatter()
                fmt.locale = Locale(identifier: "en_US_POSIX")
                fmt.dateFormat = "yyyyMMdd_HHmmss"
                let stamp = fmt.string(from: Date())
                activeLogURL = dir.appendingPathComponent("ride_\(stamp).jsonl")
            }
        }
        DispatchQueue.main.async {
            self.entries = []
        }
        log(kind: "SESSION_START", message: routeLabel)
    }

    func log(kind: String, message: String, timestampMs: Int64 = PlatformClock.shared.currentTimeMillis()) {
        let entry = TelemetryEntry(timestampMs: timestampMs, kind: kind, message: message)
        queue.async { [weak self] in
            guard let self else { return }
            if let url = self.activeLogURL,
               let data = try? self.encoder.encode(entry),
               var line = String(data: data, encoding: .utf8) {
                line.append("\n")
                let lineData = Data(line.utf8)
                if FileManager.default.fileExists(atPath: url.path),
                   let handle = try? FileHandle(forWritingTo: url) {
                    defer { try? handle.close() }
                    _ = try? handle.seekToEnd()
                    try? handle.write(contentsOf: lineData)
                } else {
                    try? lineData.write(to: url)
                }
            }
        }
        DispatchQueue.main.async {
            var next = self.entries
            if next.count >= self.maxInMemory {
                next.removeFirst()
            }
            next.append(entry)
            self.entries = next
        }
    }

    func listSavedLogs() -> [URL] {
        guard let dir = telemetryDirectory,
              let files = try? FileManager.default.contentsOfDirectory(
                at: dir,
                includingPropertiesForKeys: [.contentModificationDateKey],
                options: [.skipsHiddenFiles]
              ) else {
            return []
        }
        return files
            .filter { $0.pathExtension == "jsonl" && !$0.lastPathComponent.hasPrefix("replay_") }
            .sorted { lhs, rhs in
                let d1 = (try? lhs.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast
                let d2 = (try? rhs.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast
                return d1 > d2
            }
    }

    func hasSavedLogs() -> Bool {
        !listSavedLogs().isEmpty
    }

    func readLatestLogText(maxLines: Int = 300) -> String {
        guard let latest = listSavedLogs().first,
              let raw = try? String(contentsOf: latest, encoding: .utf8) else {
            return ""
        }
        let lines = raw.split(separator: "\n", omittingEmptySubsequences: true)
        return lines.suffix(maxLines).joined(separator: "\n")
    }

    func clearAllLogs() {
        queue.sync {
            activeLogURL = nil
            for url in listSavedLogs() {
                try? FileManager.default.removeItem(at: url)
            }
        }
        DispatchQueue.main.async {
            self.entries = []
        }
    }
}
