import SwiftUI

@main
struct MetroAlarmIOSApp: App {
    @StateObject private var viewModel = MetroViewModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootContainerView(viewModel: viewModel)
                .environmentObject(viewModel.rideCoordinator)
                .environmentObject(viewModel.telemetryLogger)
                .environmentObject(viewModel.alarmController)
                .preferredColorScheme(viewModel.themePreference.colorScheme)
                .onChange(of: scenePhase) { _, phase in
                    if phase == .active {
                        viewModel.refreshDeviceReadiness()
                    }
                }
        }
    }
}

private struct RootContainerView: View {
    @ObservedObject var viewModel: MetroViewModel
    @ObservedObject private var rideCoordinator: RideCoordinator
    @Environment(\.colorScheme) private var colorScheme

    init(viewModel: MetroViewModel) {
        self.viewModel = viewModel
        _rideCoordinator = ObservedObject(wrappedValue: viewModel.rideCoordinator)
    }

    private var palette: MetroPalette { MetroPalette.forScheme(colorScheme) }

    var body: some View {
        ZStack {
            if rideCoordinator.state.isActive && !viewModel.showTabsDuringRide {
                ActiveRideScreen(
                    viewModel: viewModel,
                    onOpenTabs: { viewModel.showTabsDuringRide = true }
                )
            } else {
                VStack(spacing: 0) {
                    if rideCoordinator.state.isActive, let snap = rideCoordinator.state.snapshot {
                        ActiveRideBanner(
                            stationName: snap.currentStationName,
                            stopsRemaining: Int(snap.stopsRemaining),
                            palette: palette
                        ) {
                            viewModel.showTabsDuringRide = false
                        }
                    }

                    TabView(selection: $viewModel.selectedTab) {
                        InteractiveMetroMapScreen(viewModel: viewModel)
                            .tabItem {
                                Label("Карта", systemImage: "map.fill")
                            }
                            .tag(0)

                        RouteSelectionScreen(viewModel: viewModel)
                            .tabItem {
                                Label("Маршрут", systemImage: "tram.fill")
                            }
                            .tag(1)

                        MetroPacksScreen(viewModel: viewModel)
                            .tabItem {
                                Label("Настройки", systemImage: "gearshape.fill")
                            }
                            .tag(2)
                    }
                    .tint(palette.primary)
                }
            }

            if rideCoordinator.state.exitAlarmActive,
               let snap = rideCoordinator.state.snapshot {
                AlarmOverlayView(
                    leg: snap.leg,
                    onDismiss: { rideCoordinator.dismissAlarmAndAcknowledge() },
                    onSnooze: { rideCoordinator.snoozeAlarm(seconds: 15) },
                    onOpenRoute: { viewModel.showTabsDuringRide = false }
                )
                .transition(.opacity)
                .zIndex(50)
            }

            if let message = viewModel.noticeMessage {
                VStack {
                    Spacer()
                    Text(message)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(Color.black.opacity(0.84), in: Capsule())
                        .padding(.bottom, 76)
                        .padding(.horizontal, 20)
                }
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .zIndex(40)
            }
        }
        .animation(.easeInOut(duration: 0.2), value: rideCoordinator.state.exitAlarmActive)
        .animation(.easeInOut(duration: 0.2), value: viewModel.noticeMessage)
        .alert(
            "Вы прибыли!",
            isPresented: Binding(
                get: { !rideCoordinator.state.isActive && rideCoordinator.state.completed },
                set: { if !$0 { rideCoordinator.clearCompletedFlag() } }
            )
        ) {
            Button("Готово") {
                rideCoordinator.clearCompletedFlag()
            }
        } message: {
            Text("Будильник отключён. Станция назначения: \(rideCoordinator.state.plan?.destination.name ?? "")")
        }
    }
}

private struct ActiveRideBanner: View {
    let stationName: String
    let stopsRemaining: Int
    let palette: MetroPalette
    let onReturn: () -> Void

    var body: some View {
        Button(action: onReturn) {
            HStack {
                Image(systemName: "tram.fill")
                Text("Едем: \(stationName) • до выхода \(stopsRemaining) ост.")
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                Spacer()
                Text("Вернуться")
                    .font(.caption.weight(.bold))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Color.white.opacity(0.22), in: Capsule())
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(palette.primary)
        }
    }
}
