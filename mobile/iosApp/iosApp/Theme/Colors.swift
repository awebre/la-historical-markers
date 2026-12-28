import SwiftUI
import UIKit
import Shared

enum LahmColors {
    // Adaptive Surfaces
    static let mediumBackground = Color.adaptive(light: 0xF0E7DA, dark: 0x17120D) // warm linen / espresso
    static let lightBackground = Color.adaptive(light: 0xFAF6F0, dark: 0x231B14)  // parchment card/sheet
    static let surfaceSecondary = Color.adaptive(light: 0xF3ECE0, dark: 0x2E241B) // soft sand inputs/pills

    // Brand & Semantic Palette
    static let primary = Color.adaptive(light: 0x5C3A1E, dark: 0xD8A962)          // cast-bronze / burnished brass
    static let primaryDark = Color.adaptive(light: 0x432812, dark: 0xB88642)      // deep bronze / antique gold
    static let accent = Color.adaptive(light: 0xC89B54, dark: 0xD8A962)           // antique brass
    static let onPrimary = Color.adaptive(light: 0xFAF6F0, dark: 0x1C130B)        // text/icons on primary fill

    static let secondaryPin = Color.adaptive(light: 0x1E6B3A, dark: 0x45A366)     // Louisiana cypress green
    static let goGreen = Color.adaptive(light: 0x1E6B3A, dark: 0x45A366)          // GO navigation orb
    static let goBlue = goGreen                                                   // legacy alias -> cypress green
    static let checkGreen = Color.adaptive(light: 0x1E6B3A, dark: 0x45A366)       // saved checkmark

    static let alert = Color.adaptive(light: 0xC0483A, dark: 0xE26D60)            // warm terracotta destructive
    static let red500 = Color.adaptive(light: 0xC0483A, dark: 0xE26D60)           // Privacy Policy & Submit Feedback
    static let red400 = Color.adaptive(light: 0xC0483A, dark: 0xE26D60)           // trash badge
    static let yellow400 = Color.adaptive(light: 0xD49A2A, dark: 0xE6B44C)        // warning badge
    static let gray400 = Color.adaptive(light: 0x8E7F70, dark: 0x9B8C7D)          // refresh badge
    static let gray600 = Color.adaptive(light: 0x6E5C4C, dark: 0x9A8978)          // expand badge & placeholder

    // Text & Chrome
    static let lightText = Color(hex: 0xFAF6F0)
    static let textPrimary = Color.adaptive(light: 0x231911, dark: 0xF5EDE3)
    static let textSecondary = Color.adaptive(light: 0x6E5C4C, dark: 0xB3A18F)
    static let grey = Color.adaptive(light: 0xF3ECE0, dark: 0x1E1610)             // subtle surface footer
    static let darkGrey = Color.adaptive(light: 0xC7B9A7, dark: 0x57483A)         // subtle border/disabled

    static let separator = Color(UIColor { traits in
        if traits.userInterfaceStyle == .dark {
            return UIColor(red: 245.0 / 255.0, green: 237.0 / 255.0, blue: 227.0 / 255.0, alpha: 0.12)
        } else {
            return UIColor(red: 92.0 / 255.0, green: 58.0 / 255.0, blue: 30.0 / 255.0, alpha: 0.14)
        }
    })

    // Cast-metal plaque colors (consistent heritage identity in both light & dark modes)
    static let plaqueBronzeFill = Color.adaptive(light: 0x432812, dark: 0x56351A)
    static let plaqueCypressFill = Color.adaptive(light: 0x1E6B3A, dark: 0x247A44)
    static let plaqueBrassRim = Color.adaptive(light: 0xD4AA63, dark: 0xE6C27A)
    static let plaqueHeaderBar = Color.adaptive(light: 0x432812, dark: 0x2A1B10)

    static func markerColor(_ type: MarkerType) -> Color {
        switch type {
        case .official: return primaryDark
        case .other: return secondaryPin
        }
    }

    static func plaqueFillColor(_ type: MarkerType) -> Color {
        switch type {
        case .official: return plaqueBronzeFill
        case .other: return plaqueCypressFill
        }
    }
}

enum LahmTypography {
    static func serifTitle(_ size: CGFloat = 24, weight: Font.Weight = .bold) -> Font {
        .system(size: size, weight: weight, design: .serif)
    }

    static func serifHeading(_ size: CGFloat = 20, weight: Font.Weight = .bold) -> Font {
        .system(size: size, weight: weight, design: .serif)
    }

    static func serifRowTitle(_ size: CGFloat = 16, weight: Font.Weight = .semibold) -> Font {
        .system(size: size, weight: weight, design: .serif)
    }

    static let kicker: Font = .system(size: 10, weight: .bold, design: .default)
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }

    static func adaptive(light: UInt32, dark: UInt32, alpha: CGFloat = 1.0) -> Color {
        Color(UIColor { traits in
            UIColor(hex: traits.userInterfaceStyle == .dark ? dark : light, alpha: alpha)
        })
    }
}

extension UIColor {
    convenience init(hex: UInt32, alpha: CGFloat = 1.0) {
        let r = CGFloat((hex >> 16) & 0xFF) / 255.0
        let g = CGFloat((hex >> 8) & 0xFF) / 255.0
        let b = CGFloat(hex & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b, alpha: alpha)
    }
}
