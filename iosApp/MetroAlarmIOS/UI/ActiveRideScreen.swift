import MetroShared
import SwiftUI

struct ActiveRideScreen: View {
    @ObservedObject var viewModel: MetroViewModel
    let onOpenTabs: () -> Void

    @ObservedObject private var rideCoordinator: RideCoordinator
    @Environment(\.colorScheme) private var colorScheme
    @State private var showStopDialog = false

    init(viewModel: MetroViewModel, onOpenTabs: @escaping () -> Void) {
        self.viewModel = viewModel
        self.onOpenTabs = onOpenTabs
        _rideCoordinator = ObservedObject(wrappedValue: viewModel.rideCoordinator)
    }

    private var palette: MetroPalette { MetroPalette.forScheme(colorScheme) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    if let snap = rideCoordinator.state.snapshot {
                        headerCard(snap: snap)

                        if rideCoordinator.state.awaitingTransferConfirmation,
                           let tr = snap.leg.exitAction as? LegExitActionTransfer {
                            transferCard(transfer: tr)
                        }

                        statusChipsCard(snap: snap)

                        timelineCard(snap: snap)

                        if viewModel.developerModeEnabled {
                            devControlsCard(snap: snap)
                        }

                        Button(role: .destructive) {
                            showStopDialog = true
                        } label: {
                            Label("Остановить поездку", systemImage: "stop.circle.fill")
                                .font(.headline)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 6)
                        }
                        .buttonStyle(.bordered)
                    } else {
                        ProgressView("Инициализация отслеживания…")
                    }
                }
                .padding(16)
            }
            .background(palette.background)
            .navigationTitle(rideCoordinator.state.isSimulating ? "Симуляция поездки" : "Поездка активна")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        onOpenTabs()
                    } label: {
                        Label("Схема", systemImage: "map")
                    }
                }
            }
            .alert("Завершить отслеживание поездки?", isPresented: $showStopDialog) {
                Button("Отмена", role: .cancel) {}
                Button("Завершить", role: .destructive) {
                    rideCoordinator.stopRide(markCompleted: false)
                }
            } message: {
                Text("Будильник на станции выхода не сработает.")
            }
        }
    }

    private func headerCard(snap: TrackingSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(snap.leg.line.number)
                    .font(.headline.weight(.bold))
                    .foregroundStyle(contrastContentColor(forHex: snap.leg.line.colorHex))
                    .frame(width: 32, height: 32)
                    .background(Color(metroHex: snap.leg.line.colorHex), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text("Текущая: \(snap.currentStationName)")
                        .font(.headline)
                    Text("Цель: \(snap.leg.targetStation.name)")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                VStack(alignment: .trailing) {
                    Text("\(Int(snap.stopsRemaining))")
                        .font(.system(size: 32, weight: .heavy).monospacedDigit())
                        .foregroundStyle(palette.primary)
                    Text("ост.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }

            HStack {
                Label("~\(max(0, Int(snap.estimatedSecondsRemaining) / 60)) мин", systemImage: "clock")
                    .font(.subheadline.monospacedDigit())
                Spacer()
                if rideCoordinator.state.snoozeUntilMs > 0 {
                    let remain = max(0, Int((rideCoordinator.state.snoozeUntilMs - PlatformClock.shared.currentTimeMillis()) / 1000))
                    Text("Отложен: \(remain) с")
                        .font(.caption.weight(.bold).monospacedDigit())
                        .foregroundStyle(palette.warning)
                }
            }
        }
        .padding(16)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 18))
    }

    private func transferCard(transfer: LegExitActionTransfer) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("ПОРА НА ПЕРЕСАДКУ")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.primary)
            Text("Перейдите на «\(transfer.targetStation.name)» (Линия \(transfer.targetLine.number) — \(transfer.targetLine.name))")
                .font(.headline)
            if let hint = transfer.recommendedCarHint {
                Text("Совет по вагону: \(hint)")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            Text("~\(max(1, Int(transfer.walkSec) / 60)) мин пешком")
                .font(.caption)
                .foregroundStyle(.secondary)

            Button {
                rideCoordinator.confirmTransferAndStartNextLeg()
            } label: {
                Label("Я пересел, продолжить", systemImage: "checkmark.circle.fill")
                    .font(.headline)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 4)
            }
            .buttonStyle(.borderedProminent)
        }
        .padding(16)
        .background(palette.primaryContainer, in: RoundedRectangle(cornerRadius: 18))
    }

    private func statusChipsCard(snap: TrackingSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                StatusChip(text: motionPhaseText(snap.motionPhase), color: palette.primary)
                StatusChip(text: confidenceText(snap.confidence), color: confidenceColor(snap.confidence))
            }
            if let anchor = snap.lastAnchorSource {
                Text("Последний сигнал: \(anchor)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                Text("Опорные датчики: CoreMotion + барометр + GPS")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 16))
    }

    private func timelineCard(snap: TrackingSnapshot) -> some View {
        let currentIdx = Int(snap.mostLikelyStationIndex)
        let lineColor = Color(metroHex: snap.leg.line.colorHex)

        return VStack(alignment: .leading, spacing: 0) {
            Text("Нажмите на станцию, чтобы скорректировать позицию")
                .font(.caption)
                .foregroundStyle(.secondary)
                .padding(.bottom, 10)

            ForEach(Array(snap.leg.stations.enumerated()), id: \.offset) { idx, station in
                let isCurrent = idx == currentIdx
                let isPassed = idx < currentIdx
                let isTarget = idx == snap.leg.stations.count - 1
                let prob = idx < snap.probabilities.count ? Int(round(snap.probabilities[idx].floatValue * 100)) : 0

                Button {
                    rideCoordinator.correctStation(stationIndex: idx)
                } label: {
                    HStack(spacing: 12) {
                        ZStack {
                            Circle()
                                .fill(isCurrent ? lineColor : (isPassed ? lineColor.opacity(0.35) : Color.secondary.opacity(0.25)))
                                .frame(width: isCurrent ? 16 : 10, height: isCurrent ? 16 : 10)
                            if isCurrent {
                                Circle().stroke(.white, lineWidth: 2).frame(width: 16, height: 16)
                            }
                        }
                        .frame(width: 20)

                        VStack(alignment: .leading, spacing: 1) {
                            Text(station.name)
                                .font(.subheadline.weight(isCurrent || isTarget ? .bold : .regular))
                                .foregroundStyle(isPassed ? .secondary : .primary)
                            if station.isClosedForRepair {
                                Text("Проезд без остановки")
                                    .font(.caption2)
                                    .foregroundStyle(palette.error)
                            }
                        }

                        Spacer()

                        if isTarget {
                            Text("Выход")
                                .font(.caption2.weight(.bold))
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(palette.primaryContainer, in: Capsule())
                        } else if prob >= 10 {
                            Text("\(prob)%")
                                .font(.caption2.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                    }
                    .padding(.vertical, 8)
                }
            }
        }
        .padding(14)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 18))
    }

    private func devControlsCard(snap: TrackingSnapshot) -> some View {
        HStack(spacing: 10) {
            Button {
                rideCoordinator.stepForwardOneStation()
            } label: {
                Label("+1 станция", systemImage: "forward.fill")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)

            Button {
                viewModel.testAlarm()
            } label: {
                Label("Тест сигнала", systemImage: "bell.fill")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
        }
    }

    private func motionPhaseText(_ phase: MotionPhase) -> String {
        switch phase {
        case .atStation: return "На станции"
        case .accelerating: return "Разгон"
        case .cruising: return "В перегоне"
        case .braking: return "Торможение"
        case .tunnelStop: return "Остановка в тоннеле"
        default: return "Движение"
        }
    }

    private func confidenceText(_ confidence: PositionConfidence) -> String {
        switch confidence {
        case .high: return "Точность: высокая"
        case .medium: return "Точность: средняя"
        default: return "Точность: низкая"
        }
    }

    private func confidenceColor(_ confidence: PositionConfidence) -> Color {
        switch confidence {
        case .high: return palette.success
        case .medium: return palette.warning
        default: return palette.error
        }
    }
}

private struct StatusChip: View {
    let text: String
    let color: Color

    var body: some View {
        Text(text)
            .font(.caption.weight(.semibold))
            .foregroundStyle(color)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(color.opacity(0.14), in: Capsule())
    }
}
