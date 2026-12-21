import ActivityKit
import Foundation
import MetroShared

final class LiveActivityManager {
    private var currentActivity: Activity<MetroRideAttributes>?

    func startOrUpdate(state: RideSessionState, developerModeEnabled: Bool) {
        guard ActivityAuthorizationInfo().areActivitiesEnabled,
              let plan = state.plan,
              let snap = state.snapshot else {
            return
        }

        let now = PlatformClock.shared.currentTimeMillis()
        let snoozeSec = max(0, Int((state.snoozeUntilMs - now) / 1000))
        let transferAction = snap.leg.exitAction as? LegExitActionTransfer

        let contentState = MetroRideAttributes.ContentState(
            currentStationName: snap.currentStationName,
            targetStationName: snap.leg.targetStation.name,
            lineNumber: snap.leg.line.number,
            lineColorHex: snap.leg.line.colorHex,
            stopsRemaining: Int(snap.stopsRemaining),
            estimatedMinutesRemaining: max(0, Int(snap.estimatedSecondsRemaining) / 60),
            motionPhaseText: motionPhaseLabel(snap.motionPhase),
            isTransferLeg: transferAction != nil,
            transferLineNumber: transferAction?.targetLine.number,
            transferStationName: transferAction?.targetStation.name,
            awaitingTransferConfirmation: state.awaitingTransferConfirmation,
            exitAlarmActive: state.exitAlarmActive,
            snoozeRemainingSec: snoozeSec,
            developerModeEnabled: developerModeEnabled
        )

        if let activity = currentActivity {
            Task {
                await activity.update(ActivityContent(state: contentState, staleDate: nil))
            }
        } else {
            let attributes = MetroRideAttributes(
                originName: plan.origin.name,
                destinationName: plan.destination.name
            )
            currentActivity = try? Activity.request(
                attributes: attributes,
                content: ActivityContent(state: contentState, staleDate: nil),
                pushType: nil
            )
        }
    }

    func end() {
        guard let activity = currentActivity else { return }
        currentActivity = nil
        Task {
            await activity.end(nil, dismissalPolicy: .immediate)
        }
    }

    private func motionPhaseLabel(_ phase: MotionPhase) -> String {
        switch phase {
        case .atStation: return "На станции"
        case .accelerating: return "Разгон"
        case .cruising: return "В перегоне"
        case .braking: return "Торможение"
        case .tunnelStop: return "Остановка в тоннеле"
        default: return "В пути"
        }
    }
}
