import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

struct MetroRideLiveActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: MetroRideAttributes.self) { context in
            LockScreenRideView(state: context.state)
                .activityBackgroundTint(Color(red: 0.08, green: 0.11, blue: 0.16))
                .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    HStack(spacing: 6) {
                        LineBadge(number: context.state.lineNumber, hex: context.state.lineColorHex)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(context.state.currentStationName)
                                .font(.caption.weight(.semibold))
                                .lineLimit(1)
                            Text(context.state.motionPhaseText)
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
                DynamicIslandExpandedRegion(.trailing) {
                    VStack(alignment: .trailing, spacing: 2) {
                        Text(context.state.stopsRemaining == 0 ? "Прибыли" : "\(context.state.stopsRemaining) ост.")
                            .font(.subheadline.weight(.bold).monospacedDigit())
                        Text("~\(max(0, context.state.estimatedMinutesRemaining)) мин")
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                }
                DynamicIslandExpandedRegion(.bottom) {
                    LiveActivityActionRow(state: context.state)
                }
            } compactLeading: {
                LineBadge(number: context.state.lineNumber, hex: context.state.lineColorHex)
            } compactTrailing: {
                if context.state.exitAlarmActive {
                    Image(systemName: "bell.and.waves.left.and.right.fill")
                        .foregroundStyle(.red)
                } else {
                    Text("\(context.state.stopsRemaining)")
                        .font(.caption.weight(.bold).monospacedDigit())
                }
            } minimal: {
                Image(systemName: context.state.exitAlarmActive ? "bell.fill" : "tram.fill")
                    .foregroundStyle(context.state.exitAlarmActive ? .red : colorFromHex(context.state.lineColorHex))
            }
        }
    }
}

private struct LockScreenRideView: View {
    let state: MetroRideAttributes.ContentState

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top) {
                HStack(spacing: 8) {
                    LineBadge(number: state.lineNumber, hex: state.lineColorHex)
                    VStack(alignment: .leading, spacing: 2) {
                        if state.exitAlarmActive {
                            Text("Пора выходить: \(state.targetStationName)")
                                .font(.headline.weight(.bold))
                                .foregroundStyle(.red)
                        } else if state.snoozeRemainingSec > 0 {
                            Text("Отложен: \(state.targetStationName)")
                                .font(.headline.weight(.semibold))
                                .foregroundStyle(.orange)
                        } else {
                            Text(state.currentStationName)
                                .font(.headline.weight(.semibold))
                                .foregroundStyle(.white)
                        }

                        if state.awaitingTransferConfirmation,
                           let trStation = state.transferStationName,
                           let trLine = state.transferLineNumber {
                            Text("Перейдите на «\(trStation)» (Линия \(trLine))")
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.8))
                        } else if state.snoozeRemainingSec > 0 {
                            Text("Повтор через ~\(state.snoozeRemainingSec) с")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.white.opacity(0.8))
                        } else {
                            Text("\(state.motionPhaseText) • цель: \(state.targetStationName)")
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.8))
                        }
                    }
                }

                Spacer()

                VStack(alignment: .trailing, spacing: 2) {
                    Text(state.stopsRemaining == 0 ? "0 ост." : "\(state.stopsRemaining) ост.")
                        .font(.title3.weight(.bold).monospacedDigit())
                        .foregroundStyle(.white)
                    Text("~\(max(0, state.estimatedMinutesRemaining)) мин")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.white.opacity(0.75))
                }
            }

            LiveActivityActionRow(state: state)
        }
        .padding(14)
    }
}

private struct LiveActivityActionRow: View {
    let state: MetroRideAttributes.ContentState

    var body: some View {
        HStack(spacing: 8) {
            if state.exitAlarmActive {
                Button(intent: DismissAlarmIntent()) {
                    Label("Выхожу", systemImage: "checkmark.circle.fill")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .tint(.green)

                Button(intent: SnoozeAlarmIntent()) {
                    Text("Отложить 15 с")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .tint(.orange)
            } else if state.awaitingTransferConfirmation {
                Button(intent: ConfirmTransferIntent()) {
                    Label("Я пересел", systemImage: "arrow.triangle.swap")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .tint(.blue)

                Button(intent: StopRideIntent()) {
                    Text("Стоп")
                        .font(.caption.weight(.semibold))
                }
                .buttonStyle(.bordered)
                .tint(.red)
            } else {
                if state.developerModeEnabled {
                    Button(intent: StepForwardIntent()) {
                        Text("+1 станция")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .tint(.blue)
                }

                Button(intent: StopRideIntent()) {
                    Label("Стоп", systemImage: "stop.fill")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .tint(.red)
            }
        }
    }
}

private struct LineBadge: View {
    let number: String
    let hex: String

    var body: some View {
        Text(number)
            .font(.caption.weight(.bold))
            .foregroundStyle(.white)
            .frame(width: 24, height: 24)
            .background(colorFromHex(hex), in: Circle())
    }
}

private func colorFromHex(_ hex: String) -> Color {
    let cleaned = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
    var int: UInt64 = 0
    guard Scanner(string: cleaned).scanHexInt64(&int) else {
        return Color(red: 0.30, green: 0.64, blue: 1.0)
    }
    let r = Double((int >> 16) & 0xFF) / 255.0
    let g = Double((int >> 8) & 0xFF) / 255.0
    let b = Double(int & 0xFF) / 255.0
    return Color(red: r, green: g, blue: b)
}
