import MetroShared
import SwiftUI
import UIKit
import UniformTypeIdentifiers

struct MetroPacksScreen: View {
    @ObservedObject var viewModel: MetroViewModel
    @ObservedObject private var telemetryLogger: RideTelemetryLogger

    @State private var showImportPicker = false
    @State private var showClosedStationsSheet = false
    @State private var showTelemetrySheet = false
    @State private var exportedLogText = ""

    init(viewModel: MetroViewModel) {
        self.viewModel = viewModel
        _telemetryLogger = ObservedObject(wrappedValue: viewModel.telemetryLogger)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Города и схемы") {
                    ForEach(viewModel.packs, id: \.id) { pack in
                        Button {
                            viewModel.selectPack(pack.id)
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(pack.name)
                                        .foregroundStyle(.primary)
                                        .font(.body.weight(.medium))
                                    Text("v\(Int(pack.version)) • \(pack.lines.count) лин. • \(pack.stations.count) ст.")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                if pack.id == viewModel.selectedPack?.id {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(.blue)
                                }
                            }
                        }
                    }

                    Button {
                        showImportPicker = true
                    } label: {
                        Label("Импортировать JSON-пакет", systemImage: "doc.badge.plus")
                    }

                    Button {
                        showClosedStationsSheet = true
                    } label: {
                        HStack {
                            Label("Закрытые станции", systemImage: "wrench.and.screwdriver")
                            Spacer()
                            if !viewModel.closedStationIds.isEmpty {
                                Text("\(viewModel.closedStationIds.count)")
                                    .font(.caption.weight(.bold))
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 2)
                                    .background(Color.red.opacity(0.15), in: Capsule())
                                    .foregroundStyle(.red)
                            }
                        }
                    }
                }

                Section("Тема оформления") {
                    Picker(
                        "Тема",
                        selection: Binding(
                            get: { viewModel.themePreference },
                            set: { viewModel.setThemePreference($0) }
                        )
                    ) {
                        ForEach(ThemePreference.allCases) { pref in
                            Text(pref.title).tag(pref)
                        }
                    }
                    .pickerStyle(.segmented)
                }

                Section("Режим звука будильника") {
                    Picker(
                        "Вывод сигнала",
                        selection: Binding(
                            get: { viewModel.settings.outputMode },
                            set: { viewModel.updateOutputMode($0) }
                        )
                    ) {
                        Text("Наушники → динамик").tag(AlarmOutputMode.headphonesPreferredWithSpeakerFallback)
                        Text("Всегда динамик и вибро").tag(AlarmOutputMode.alwaysSpeakerAndVibration)
                        Text("Наушники или только вибро").tag(AlarmOutputMode.headphonesOrVibrationOnly)
                        Text("Только вибрация").tag(AlarmOutputMode.vibrationOnly)
                    }

                    Button {
                        viewModel.testAlarm()
                    } label: {
                        Label("Тестовый сигнал", systemImage: "bell.and.waves.left.and.right")
                    }
                }

                Section("Разрешения iOS") {
                    StatusRow(
                        title: "Геолокация для фона и GPS",
                        ok: !viewModel.deviceReadiness.missingLocationPermission && !viewModel.deviceReadiness.missingAlwaysLocation,
                        detail: viewModel.deviceReadiness.missingAlwaysLocation ? "Рекомендуется «Всегда»" : "OK"
                    )
                    StatusRow(
                        title: "Уведомления (Time Sensitive)",
                        ok: !viewModel.deviceReadiness.missingNotificationPermission,
                        detail: viewModel.deviceReadiness.missingNotificationPermission ? "Не выдано" : "OK"
                    )
                    StatusRow(
                        title: "Датчики движения (CoreMotion)",
                        ok: !viewModel.deviceReadiness.motionDenied,
                        detail: viewModel.deviceReadiness.motionDenied ? "Запрещено" : "OK"
                    )

                    Button("Запросить разрешения") {
                        viewModel.requestAllPermissions()
                    }

                    Button("Открыть настройки iOS") {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            UIApplication.shared.open(url)
                        }
                    }
                }

                Section("Режим разработчика") {
                    Toggle(
                        "Показать инструменты отладки",
                        isOn: Binding(
                            get: { viewModel.developerModeEnabled },
                            set: { viewModel.setDeveloperModeEnabled($0) }
                        )
                    )

                    if viewModel.developerModeEnabled {
                        Button("Воспроизвести последний лог (Replay)") {
                            viewModel.replayLatestTelemetry()
                        }
                        .disabled(!viewModel.hasSavedTelemetryLogs && telemetryLogger.entries.isEmpty)

                        Button("Показать телеметрию (JSONL)") {
                            exportedLogText = telemetryLogger.readLatestLogText(maxLines: 120)
                            showTelemetrySheet = true
                        }

                        Button("Очистить логи телеметрии", role: .destructive) {
                            viewModel.clearTelemetryLogs()
                        }

                        if viewModel.learnedFingerprintCount > 0 {
                            Button("Очистить кэш отпечатков (\(viewModel.learnedFingerprintCount))", role: .destructive) {
                                viewModel.clearFingerprints()
                            }
                        }
                    }
                }

                Section("О платформе iOS") {
                    Text("На iOS недоступно сканирование Wi-Fi BSSID и Cell-ID, поэтому в тоннеле используются CoreMotion (акселерометр + барометр), адаптивные тайминги перегонов, GPS на наземных станциях и резервные уведомления по ETA.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Города и настройки")
            .fileImporter(
                isPresented: $showImportPicker,
                allowedContentTypes: [.json],
                allowsMultipleSelection: false
            ) { result in
                switch result {
                case .success(let urls):
                    guard let url = urls.first else { return }
                    let accessing = url.startAccessingSecurityScopedResource()
                    defer { if accessing { url.stopAccessingSecurityScopedResource() } }
                    if let raw = try? String(contentsOf: url, encoding: .utf8) {
                        viewModel.importPack(rawJson: raw)
                    } else {
                        viewModel.showNotice("Не удалось прочитать выбранный файл")
                    }
                case .failure(let err):
                    viewModel.showNotice("Ошибка выбора файла: \(err.localizedDescription)")
                }
            }
            .sheet(isPresented: $showClosedStationsSheet) {
                closedStationsSheet
            }
            .sheet(isPresented: $showTelemetrySheet) {
                telemetrySheet
            }
        }
    }

    private var closedStationsSheet: some View {
        NavigationStack {
            List {
                if let pack = viewModel.selectedPack {
                    ForEach(pack.stations, id: \.id) { station in
                        Toggle(
                            station.name,
                            isOn: Binding(
                                get: { viewModel.closedStationIds.contains(station.id) },
                                set: { _ in viewModel.toggleStationClosed(station.id) }
                            )
                        )
                    }
                }
            }
            .navigationTitle("Закрытые станции")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Готово") { showClosedStationsSheet = false }
                }
                if !viewModel.closedStationIds.isEmpty {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("Сбросить") { viewModel.clearAllClosedStations() }
                    }
                }
            }
        }
    }

    private var telemetrySheet: some View {
        NavigationStack {
            ScrollView {
                Text(exportedLogText.isEmpty ? "Логи пусты. Запустите поездку или симуляцию." : exportedLogText)
                    .font(.system(.caption2, design: .monospaced))
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding()
            }
            .navigationTitle("Телеметрия JSONL")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { showTelemetrySheet = false }
                }
                if !exportedLogText.isEmpty {
                    ToolbarItem(placement: .topBarTrailing) {
                        ShareLink(item: exportedLogText) {
                            Image(systemName: "square.and.arrow.up")
                        }
                    }
                }
            }
        }
    }
}

private struct StatusRow: View {
    let title: String
    let ok: Bool
    let detail: String

    var body: some View {
        HStack {
            Image(systemName: ok ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                .foregroundStyle(ok ? .green : .orange)
            Text(title)
                .font(.subheadline)
            Spacer()
            Text(detail)
                .font(.caption)
                .foregroundStyle(.secondary)
        }
    }
}
