import MetroShared
import SwiftUI

struct AlarmOverlayView: View {
    let leg: RouteLeg
    let onDismiss: () -> Void
    let onSnooze: () -> Void
    let onOpenRoute: () -> Void

    @State private var pulseScale: CGFloat = 1.0

    private var transferAction: LegExitActionTransfer? {
        leg.exitAction as? LegExitActionTransfer
    }

    var body: some View {
        ZStack {
            Color(hex: 0x14090D)
                .ignoresSafeArea()

            VStack(spacing: 24) {
                Spacer()

                Image(systemName: "bell.and.waves.left.and.right.fill")
                    .font(.system(size: 62))
                    .foregroundStyle(Color(hex: 0xFF8A80))
                    .scaleEffect(pulseScale)
                    .onAppear {
                        withAnimation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true)) {
                            pulseScale = 1.14
                        }
                    }

                VStack(spacing: 8) {
                    Text(transferAction != nil ? "ПОРА НА ПЕРЕСАДКУ" : "ПОРА ВЫХОДИТЬ")
                        .font(.caption.weight(.bold))
                        .tracking(1.6)
                        .foregroundStyle(Color(hex: 0xFF8A80))

                    Text(leg.targetStation.name)
                        .font(.system(size: 34, weight: .heavy))
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                }

                if let tr = transferAction {
                    VStack(spacing: 8) {
                        HStack(spacing: 8) {
                            Text(tr.targetLine.number)
                                .font(.caption.weight(.bold))
                                .foregroundStyle(contrastContentColor(forHex: tr.targetLine.colorHex))
                                .frame(width: 24, height: 24)
                                .background(Color(metroHex: tr.targetLine.colorHex), in: Circle())
                            Text("Переход на Линию \(tr.targetLine.number) — \(tr.targetLine.name)")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                        }
                        Text("Целевая станция: \(tr.targetStation.name)")
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.85))
                        if let hint = tr.recommendedCarHint {
                            Text("Совет по вагону: \(hint)")
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(Color(hex: 0xFFD54F))
                        }
                        Text("~\(max(1, Int(tr.walkSec) / 60)) мин пешком")
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.7))
                    }
                    .padding(16)
                    .frame(maxWidth: .infinity)
                    .background(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 18))
                } else {
                    VStack(spacing: 6) {
                        Text("\(leg.startStation.name) → \(leg.targetStation.name)")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.9))
                        Text("Конечная точка маршрута")
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.7))
                    }
                }

                Spacer()

                SwipeToConfirmAlarmBar(
                    hint: transferAction != nil ? "Свайп вправо → на пересадку" : "Свайп вправо → выхожу",
                    onConfirmed: onDismiss
                )

                Button(action: onDismiss) {
                    Text(transferAction != nil ? "Выхожу на пересадку" : "Я проснулся / Выхожу")
                        .font(.headline.weight(.bold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(Color(hex: 0x1B7A43), in: RoundedRectangle(cornerRadius: 16))
                }

                Button(action: onSnooze) {
                    VStack(spacing: 2) {
                        Text("Отложить на 15 сек")
                            .font(.subheadline.weight(.semibold))
                        Text("Повторно зазвенит через 15 сек")
                            .font(.caption2)
                            .opacity(0.8)
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .overlay(
                        RoundedRectangle(cornerRadius: 16)
                            .stroke(Color.white.opacity(0.65), lineWidth: 1.5)
                    )
                }

                Button("Открыть маршрут", action: onOpenRoute)
                    .font(.footnote)
                    .foregroundStyle(.white.opacity(0.75))
            }
            .padding(24)
        }
    }
}

private struct SwipeToConfirmAlarmBar: View {
    let hint: String
    let onConfirmed: () -> Void

    @State private var dragX: CGFloat = 0
    private let trackHeight: CGFloat = 60
    private let thumbSize: CGFloat = 52

    var body: some View {
        GeometryReader { geo in
            let maxOffset = max(1, geo.size.width - thumbSize - 8)
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(Color.white.opacity(0.14))
                    .frame(height: trackHeight)

                Text(hint)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white.opacity(0.85))
                    .frame(maxWidth: .infinity)

                Circle()
                    .fill(Color(hex: 0x1B7A43))
                    .frame(width: thumbSize, height: thumbSize)
                    .overlay(
                        Image(systemName: "chevron.right.2")
                            .font(.headline.weight(.bold))
                            .foregroundStyle(.white)
                    )
                    .offset(x: 4 + dragX)
                    .gesture(
                        DragGesture()
                            .onChanged { value in
                                dragX = min(max(0, value.translation.width), maxOffset)
                            }
                            .onEnded { _ in
                                if dragX >= maxOffset * 0.72 {
                                    onConfirmed()
                                }
                                withAnimation(.spring(duration: 0.25)) {
                                    dragX = 0
                                }
                            }
                    )
            }
        }
        .frame(height: trackHeight)
    }
}
