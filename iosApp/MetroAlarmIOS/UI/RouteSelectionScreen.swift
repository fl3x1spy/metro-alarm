import MetroShared
import SwiftUI

struct RouteSelectionScreen: View {
    @ObservedObject var viewModel: MetroViewModel
    @Environment(\.colorScheme) private var colorScheme

    @State private var pickerTarget: PickerTarget?
    @State private var showFavoritesSheet = false
    @State private var showSaveFavoriteAlert = false
    @State private var favoriteTitleInput = ""

    private enum PickerTarget: Identifiable {
        case origin, destination
        var id: Int { self == .origin ? 0 : 1 }
    }

    private var palette: MetroPalette { MetroPalette.forScheme(colorScheme) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    if viewModel.deviceReadiness.issuesCount > 0 {
                        readinessCard
                    }

                    routeInputCard

                    if !viewModel.alternativePlans.isEmpty {
                        alternativesCard
                    } else if viewModel.noRouteBecauseClosed {
                        infoBanner("Маршрут недоступен из-за закрытых на ремонт станций", color: palette.error)
                    } else if viewModel.originStation?.id == viewModel.destinationStation?.id && viewModel.originStation != nil {
                        infoBanner("Выберите разные станции отправления и назначения", color: palette.warning)
                    }

                    alertSettingsCard

                    actionButtons
                }
                .padding(16)
            }
            .background(palette.background)
            .navigationTitle("Маршрут")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        showFavoritesSheet = true
                    } label: {
                        Label("Избранное", systemImage: "star.fill")
                    }
                }
            }
            .sheet(item: $pickerTarget) { target in
                if let pack = viewModel.selectedPack {
                    StationPickerSheet(
                        title: target == .origin ? "Откуда (посадка)" : "Куда (выход)",
                        pack: pack,
                        closedStationIds: viewModel.closedStationIds,
                        selectedStationId: target == .origin ? viewModel.originStation?.id : viewModel.destinationStation?.id
                    ) { station in
                        if target == .origin {
                            viewModel.setOrigin(station)
                        } else {
                            viewModel.setDestination(station)
                        }
                    }
                }
            }
            .sheet(isPresented: $showFavoritesSheet) {
                favoritesSheet
            }
            .alert("Сохранить в избранное", isPresented: $showSaveFavoriteAlert) {
                TextField("Название (например, На работу)", text: $favoriteTitleInput)
                Button("Отмена", role: .cancel) {}
                Button("Сохранить") {
                    viewModel.saveCurrentFavorite(title: favoriteTitleInput)
                    favoriteTitleInput = ""
                }
            }
        }
    }

    private var readinessCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(palette.warning)
                Text("Проверьте разрешения для фона")
                    .font(.subheadline.weight(.bold))
                Spacer()
                Button("Выдать") {
                    viewModel.requestAllPermissions()
                }
                .font(.caption.weight(.bold))
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
            }
            if viewModel.deviceReadiness.missingLocationPermission {
                Text("• Геолокация нужна для работы в фоне и наземных станций.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else if viewModel.deviceReadiness.missingAlwaysLocation {
                Text("• Для надёжной работы в кармане выберите «Всегда» в Настройках → Геолокация.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            if viewModel.deviceReadiness.missingNotificationPermission {
                Text("• Уведомления нужны для раннего предупреждения и резервного сигнала.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            if viewModel.deviceReadiness.motionDenied {
                Text("• Доступ к датчикам движения выключен — включите его в Настройках.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(14)
        .background(palette.warningContainer, in: RoundedRectangle(cornerRadius: 16))
    }

    private var routeInputCard: some View {
        let linesById = Dictionary(uniqueKeysWithValues: (viewModel.selectedPack?.lines ?? []).map { ($0.id, $0) })

        return VStack(spacing: 10) {
            StationSelectorRow(
                label: "Откуда (посадка)",
                station: viewModel.originStation,
                line: viewModel.originStation.flatMap { linesById[$0.lineId] },
                pinColor: palette.mapOriginPin
            ) {
                pickerTarget = .origin
            }

            HStack(spacing: 10) {
                Button {
                    viewModel.detectNearestStation()
                } label: {
                    if viewModel.isDetectingLocation {
                        ProgressView().controlSize(.small)
                    } else {
                        Label("Ближайшая", systemImage: "location.fill")
                            .font(.caption.weight(.semibold))
                    }
                }
                .buttonStyle(.bordered)
                .controlSize(.small)

                Spacer()

                Button {
                    viewModel.swapStations()
                } label: {
                    Label("Поменять", systemImage: "arrow.up.arrow.down")
                        .font(.caption.weight(.semibold))
                }
                .buttonStyle(.bordered)
                .controlSize(.small)

                if viewModel.computedPlan != nil {
                    Button {
                        favoriteTitleInput = ""
                        showSaveFavoriteAlert = true
                    } label: {
                        Image(systemName: "star")
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                }
            }

            StationSelectorRow(
                label: "Куда (выход)",
                station: viewModel.destinationStation,
                line: viewModel.destinationStation.flatMap { linesById[$0.lineId] },
                pinColor: palette.mapDestinationPin
            ) {
                pickerTarget = .destination
            }
        }
        .padding(14)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 18))
    }

    private var alternativesCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Варианты маршрута")
                .font(.headline)

            ForEach(Array(viewModel.alternativePlans.enumerated()), id: \.offset) { idx, plan in
                let isSelected = idx == viewModel.selectedPlanIndex
                Button {
                    viewModel.selectPlan(index: idx)
                } label: {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("~\(Int(plan.totalEstimatedSec) / 60) мин")
                                .font(.title3.weight(.bold).monospacedDigit())
                            Text("• \(Int(plan.totalStops)) ост.")
                                .font(.subheadline.monospacedDigit())
                            Text("• \(Int(plan.transfersCount)) перес.")
                                .font(.subheadline.monospacedDigit())
                            Spacer()
                            if isSelected {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(palette.primary)
                            }
                        }

                        HStack(spacing: 6) {
                            ForEach(Array(plan.legs.enumerated()), id: \.offset) { legIdx, leg in
                                Text(leg.line.number)
                                    .font(.caption2.weight(.bold))
                                    .foregroundStyle(contrastContentColor(forHex: leg.line.colorHex))
                                    .frame(width: 20, height: 20)
                                    .background(Color(metroHex: leg.line.colorHex), in: Circle())
                                if legIdx < plan.legs.count - 1 {
                                    Image(systemName: "arrow.right")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            if let firstTransfer = plan.legs.first?.exitAction as? LegExitActionTransfer {
                                Text("через «\(firstTransfer.targetStation.name)»")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        isSelected ? palette.primaryContainer : palette.surfaceVariant,
                        in: RoundedRectangle(cornerRadius: 14)
                    )
                    .foregroundStyle(isSelected ? palette.onPrimaryContainer : palette.onBackground)
                }
            }
        }
        .padding(14)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 18))
    }

    private var alertSettingsCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Оповещения")
                .font(.headline)

            VStack(alignment: .leading, spacing: 6) {
                Text("Раннее предупреждение за (остановок)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Picker(
                    "Предупреждение",
                    selection: Binding(
                        get: { Int(viewModel.settings.preAlertStationsBefore) },
                        set: { viewModel.updatePreAlert($0) }
                    )
                ) {
                    Text("Выкл").tag(0)
                    Text("1").tag(1)
                    Text("2").tag(2)
                    Text("3").tag(3)
                }
                .pickerStyle(.segmented)
            }

            Toggle(
                "Голосовое объявление (ru-RU)",
                isOn: Binding(
                    get: { viewModel.settings.enableTtsAnnouncement },
                    set: { viewModel.updateTtsEnabled($0) }
                )
            )
            .font(.subheadline)

            Toggle(
                "Автопереход на следующую ветку",
                isOn: Binding(
                    get: { viewModel.settings.autoContinueTransfer },
                    set: { viewModel.updateAutoTransfer($0) }
                )
            )
            .font(.subheadline)

            Button {
                viewModel.testAlarm()
            } label: {
                Label("Проверить звук и вибрацию", systemImage: "bell.and.waves.left.and.right")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
        }
        .padding(14)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 18))
    }

    private var actionButtons: some View {
        VStack(spacing: 10) {
            Button {
                viewModel.startRide(simulate: false)
            } label: {
                Label("Начать поездку", systemImage: "play.fill")
                    .font(.headline)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .disabled(viewModel.computedPlan == nil)

            if viewModel.developerModeEnabled {
                Button {
                    viewModel.startRide(simulate: true)
                } label: {
                    Label("Запустить симуляцию (Dev)", systemImage: "ladybug.fill")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .disabled(viewModel.computedPlan == nil)
            }
        }
    }

    private var favoritesSheet: some View {
        NavigationStack {
            Group {
                if viewModel.favoriteRoutes.isEmpty {
                    ContentUnavailableView(
                        "Нет избранных маршрутов",
                        systemImage: "star",
                        description: Text("Нажмите на звёздочку рядом с маршрутом, чтобы сохранить его.")
                    )
                } else {
                    List {
                        ForEach(viewModel.favoriteRoutes) { item in
                            Button {
                                viewModel.applyFavorite(item)
                                showFavoritesSheet = false
                            } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.title)
                                        .font(.body.weight(.semibold))
                                        .foregroundStyle(.primary)
                                    Text("Предупреждать за \(item.preAlertStationsBefore) ост.")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            .swipeActions {
                                Button("Удалить", role: .destructive) {
                                    viewModel.deleteFavorite(item)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Избранные маршруты")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { showFavoritesSheet = false }
                }
            }
        }
    }

    private func infoBanner(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.subheadline)
            .foregroundStyle(color)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(color.opacity(0.12), in: RoundedRectangle(cornerRadius: 12))
    }
}

private struct StationSelectorRow: View {
    let label: String
    let station: Station?
    let line: MetroLine?
    let pinColor: Color
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Circle().fill(pinColor).frame(width: 10, height: 10)
                VStack(alignment: .leading, spacing: 2) {
                    Text(label)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(station?.name ?? "Выберите станцию")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                }
                Spacer()
                if let line {
                    Text(line.number)
                        .font(.caption.weight(.bold))
                        .foregroundStyle(contrastContentColor(forHex: line.colorHex))
                        .frame(width: 24, height: 24)
                        .background(Color(metroHex: line.colorHex), in: Circle())
                }
                Image(systemName: "chevron.right")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            .padding(12)
            .background(Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 12))
        }
    }
}
