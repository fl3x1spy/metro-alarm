import AppIntents
import Foundation

public extension Notification.Name {
    static let metroRideCommand = Notification.Name("com.metroalarm.ios.rideCommand")
}

public enum MetroRideCommand: String {
    case stepForward
    case confirmTransfer
    case dismissAlarm
    case snoozeAlarm
    case stopRide
}

public final class RideCommandDispatcher: @unchecked Sendable {
    public static let shared = RideCommandDispatcher()
    private init() {}

    public func dispatch(_ command: MetroRideCommand) {
        NotificationCenter.default.post(
            name: .metroRideCommand,
            object: nil,
            userInfo: ["command": command.rawValue]
        )
    }
}

public struct StepForwardIntent: LiveActivityIntent {
    public static var title: LocalizedStringResource = "+1 станция"
    public static var openAppWhenRun: Bool = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        RideCommandDispatcher.shared.dispatch(.stepForward)
        return .result()
    }
}

public struct ConfirmTransferIntent: LiveActivityIntent {
    public static var title: LocalizedStringResource = "Я пересел"
    public static var openAppWhenRun: Bool = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        RideCommandDispatcher.shared.dispatch(.confirmTransfer)
        return .result()
    }
}

public struct DismissAlarmIntent: LiveActivityIntent {
    public static var title: LocalizedStringResource = "Выхожу"
    public static var openAppWhenRun: Bool = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        RideCommandDispatcher.shared.dispatch(.dismissAlarm)
        return .result()
    }
}

public struct SnoozeAlarmIntent: LiveActivityIntent {
    public static var title: LocalizedStringResource = "Отложить 15 с"
    public static var openAppWhenRun: Bool = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        RideCommandDispatcher.shared.dispatch(.snoozeAlarm)
        return .result()
    }
}

public struct StopRideIntent: LiveActivityIntent {
    public static var title: LocalizedStringResource = "Стоп"
    public static var openAppWhenRun: Bool = false

    public init() {}

    public func perform() async throws -> some IntentResult {
        RideCommandDispatcher.shared.dispatch(.stopRide)
        return .result()
    }
}
