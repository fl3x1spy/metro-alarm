import ActivityKit
import Foundation

public struct MetroRideAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        public var currentStationName: String
        public var targetStationName: String
        public var lineNumber: String
        public var lineColorHex: String
        public var stopsRemaining: Int
        public var estimatedMinutesRemaining: Int
        public var motionPhaseText: String
        public var isTransferLeg: Bool
        public var transferLineNumber: String?
        public var transferStationName: String?
        public var awaitingTransferConfirmation: Bool
        public var exitAlarmActive: Bool
        public var snoozeRemainingSec: Int
        public var developerModeEnabled: Bool

        public init(
            currentStationName: String,
            targetStationName: String,
            lineNumber: String,
            lineColorHex: String,
            stopsRemaining: Int,
            estimatedMinutesRemaining: Int,
            motionPhaseText: String,
            isTransferLeg: Bool,
            transferLineNumber: String? = nil,
            transferStationName: String? = nil,
            awaitingTransferConfirmation: Bool = false,
            exitAlarmActive: Bool = false,
            snoozeRemainingSec: Int = 0,
            developerModeEnabled: Bool = false
        ) {
            self.currentStationName = currentStationName
            self.targetStationName = targetStationName
            self.lineNumber = lineNumber
            self.lineColorHex = lineColorHex
            self.stopsRemaining = stopsRemaining
            self.estimatedMinutesRemaining = estimatedMinutesRemaining
            self.motionPhaseText = motionPhaseText
            self.isTransferLeg = isTransferLeg
            self.transferLineNumber = transferLineNumber
            self.transferStationName = transferStationName
            self.awaitingTransferConfirmation = awaitingTransferConfirmation
            self.exitAlarmActive = exitAlarmActive
            self.snoozeRemainingSec = snoozeRemainingSec
            self.developerModeEnabled = developerModeEnabled
        }
    }

    public var originName: String
    public var destinationName: String

    public init(originName: String, destinationName: String) {
        self.originName = originName
        self.destinationName = destinationName
    }
}
