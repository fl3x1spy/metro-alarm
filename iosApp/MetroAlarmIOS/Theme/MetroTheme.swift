import SwiftUI

enum ThemePreference: String, CaseIterable, Identifiable {
    case system = "SYSTEM"
    case light = "LIGHT"
    case dark = "DARK"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .system: return "Системная"
        case .light: return "Светлая"
        case .dark: return "Тёмная"
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

struct MetroPalette {
    let background: Color
    let surface: Color
    let surfaceVariant: Color
    let onBackground: Color
    let onSurfaceVariant: Color
    let primary: Color
    let primaryContainer: Color
    let onPrimaryContainer: Color
    let success: Color
    let successContainer: Color
    let warning: Color
    let warningContainer: Color
    let error: Color
    let errorContainer: Color

    let mapBackground: Color
    let mapWater: Color
    let mapPanelSurface: Color
    let mapCardSurface: Color
    let mapPillSurface: Color
    let mapLabelText: Color
    let mapLabelDimmed: Color
    let mapLabelHalo: Color
    let mapStationStroke: Color
    let mapClosedStation: Color
    let mapOriginPin: Color
    let mapDestinationPin: Color
    let mapTransferBridge: Color

    let alarmBackground: Color
    let alarmAccent: Color
    let alarmButtonContainer: Color

    static let dark = MetroPalette(
        background: Color(hex: 0x0F131A),
        surface: Color(hex: 0x171D26),
        surfaceVariant: Color(hex: 0x212936),
        onBackground: Color(hex: 0xE8EDF5),
        onSurfaceVariant: Color(hex: 0xAAB4C4),
        primary: Color(hex: 0x4DA3FF),
        primaryContainer: Color(hex: 0x0E3A66),
        onPrimaryContainer: Color(hex: 0xD6E9FF),
        success: Color(hex: 0x4ADE80),
        successContainer: Color(hex: 0x104024),
        warning: Color(hex: 0xFFB74D),
        warningContainer: Color(hex: 0x4A2E06),
        error: Color(hex: 0xFF6B6B),
        errorContainer: Color(hex: 0x5A1D22),
        mapBackground: Color(hex: 0x1A1D23),
        mapWater: Color(hex: 0x28343F),
        mapPanelSurface: Color(hex: 0x13161B),
        mapCardSurface: Color(hex: 0x20242C),
        mapPillSurface: Color(hex: 0x232832),
        mapLabelText: Color(hex: 0xE6EAF0),
        mapLabelDimmed: Color(hex: 0x8C96A6),
        mapLabelHalo: Color(hex: 0x13161B, alpha: 0.8),
        mapStationStroke: Color(hex: 0x1A1D23),
        mapClosedStation: Color(hex: 0xE57373),
        mapOriginPin: Color(hex: 0xE53935),
        mapDestinationPin: Color(hex: 0x1E88E5),
        mapTransferBridge: Color(hex: 0xF0F4FA),
        alarmBackground: Color(hex: 0x14090D),
        alarmAccent: Color(hex: 0xFF8A80),
        alarmButtonContainer: Color(hex: 0x1B7A43)
    )

    static let light = MetroPalette(
        background: Color(hex: 0xF6F8FC),
        surface: .white,
        surfaceVariant: Color(hex: 0xE9EEF6),
        onBackground: Color(hex: 0x181E27),
        onSurfaceVariant: Color(hex: 0x4E5B6E),
        primary: Color(hex: 0x005EB8),
        primaryContainer: Color(hex: 0xD6E7FF),
        onPrimaryContainer: Color(hex: 0x001D3A),
        success: Color(hex: 0x1B7A43),
        successContainer: Color(hex: 0xD7F3E2),
        warning: Color(hex: 0xC77700),
        warningContainer: Color(hex: 0xFFF0D1),
        error: Color(hex: 0xD32F2F),
        errorContainer: Color(hex: 0xFFDAD6),
        mapBackground: Color(hex: 0xF1F4F9),
        mapWater: Color(hex: 0xCFE2F3),
        mapPanelSurface: .white,
        mapCardSurface: Color(hex: 0xF6F8FC),
        mapPillSurface: Color(hex: 0xEAF0F8),
        mapLabelText: Color(hex: 0x1C222B),
        mapLabelDimmed: Color(hex: 0x6B7686),
        mapLabelHalo: Color(hex: 0xF1F4F9, alpha: 0.8),
        mapStationStroke: Color(hex: 0xF1F4F9),
        mapClosedStation: Color(hex: 0xC62828),
        mapOriginPin: Color(hex: 0xD32F2F),
        mapDestinationPin: Color(hex: 0x005EB8),
        mapTransferBridge: .white,
        alarmBackground: Color(hex: 0x14090D),
        alarmAccent: Color(hex: 0xFF8A80),
        alarmButtonContainer: Color(hex: 0x1B7A43)
    )

    static func forScheme(_ scheme: ColorScheme) -> MetroPalette {
        scheme == .dark ? .dark : .light
    }
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b, opacity: alpha)
    }

    init(metroHex: String) {
        let cleaned = metroHex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var value: UInt64 = 0
        guard Scanner(string: cleaned).scanHexInt64(&value) else {
            self = Color(hex: 0x4DA3FF)
            return
        }
        self.init(hex: UInt32(value & 0xFFFFFF))
    }
}

func contrastContentColor(forHex hex: String) -> Color {
    let cleaned = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
    var value: UInt64 = 0
    guard Scanner(string: cleaned).scanHexInt64(&value) else { return .white }
    let r = Double((value >> 16) & 0xFF) / 255.0
    let g = Double((value >> 8) & 0xFF) / 255.0
    let b = Double(value & 0xFF) / 255.0
    let luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
    return luminance > 0.55 ? Color(hex: 0x141820) : .white
}
