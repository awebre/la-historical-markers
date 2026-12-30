import SwiftUI
import UIKit
import VisionKit
import Shared

// MARK: - Editorial Typography Kicker

struct BrassKicker: View {
    let text: String

    var body: some View {
        Text(text.uppercased())
            .font(LahmTypography.kicker)
            .tracking(1.1)
            .foregroundColor(LahmColors.accent)
    }
}

// MARK: - Liquid Glass Modifiers (iOS 26+ Native + Graceful Material Fallback)

extension View {
    @ViewBuilder
    func lahmGlassCapsule(tint: Color? = nil, interactive: Bool = false) -> some View {
        if #available(iOS 26.0, *) {
            if let tint {
                if interactive {
                    self.glassEffect(.regular.tint(tint).interactive(), in: .capsule)
                } else {
                    self.glassEffect(.regular.tint(tint), in: .capsule)
                }
            } else {
                if interactive {
                    self.glassEffect(.regular.interactive(), in: .capsule)
                } else {
                    self.glassEffect(.regular, in: .capsule)
                }
            }
        } else {
            self
                .background {
                    if let tint {
                        Capsule()
                            .fill(tint.opacity(0.92))
                            .background(.ultraThinMaterial, in: Capsule())
                    } else {
                        Capsule()
                            .fill(.ultraThinMaterial)
                    }
                }
                .overlay(
                    Capsule()
                        .strokeBorder(Color.white.opacity(0.32), lineWidth: 0.75)
                )
                .shadow(color: Color.black.opacity(0.16), radius: 12, x: 0, y: 5)
        }
    }

    @ViewBuilder
    func lahmGlassCircle(tint: Color? = nil, interactive: Bool = true) -> some View {
        if #available(iOS 26.0, *) {
            if let tint {
                if interactive {
                    self.glassEffect(.regular.tint(tint).interactive(), in: .circle)
                } else {
                    self.glassEffect(.regular.tint(tint), in: .circle)
                }
            } else {
                if interactive {
                    self.glassEffect(.regular.interactive(), in: .circle)
                } else {
                    self.glassEffect(.regular, in: .circle)
                }
            }
        } else {
            self
                .background {
                    if let tint {
                        Circle()
                            .fill(tint.opacity(0.92))
                            .background(.ultraThinMaterial, in: Circle())
                    } else {
                        Circle()
                            .fill(.ultraThinMaterial)
                    }
                }
                .overlay(
                    Circle()
                        .strokeBorder(Color.white.opacity(0.34), lineWidth: 0.75)
                )
                .shadow(color: Color.black.opacity(0.20), radius: 10, x: 0, y: 4)
        }
    }

    @ViewBuilder
    func lahmGlassSurface(cornerRadius: CGFloat = 18) -> some View {
        if #available(iOS 26.0, *) {
            self.glassEffect(.regular, in: .rect(cornerRadius: cornerRadius))
        } else {
            self
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                        .strokeBorder(Color.white.opacity(0.28), lineWidth: 0.75)
                )
                .shadow(color: Color.black.opacity(0.18), radius: 14, x: 0, y: 6)
        }
    }
}

// MARK: - Cast-Metal Historical Marker Plaque Shapes & Icons

/// Single seamless continuous silhouette for the Rounded Roadside Sign Post map pin:
/// smoothly filleted arched crown + softly rounded cast-metal plaque + concave-filleted pedestal post.
/// Normalized to an 88×104 coordinate space with post base anchored at bottom-center.
private struct RoadsideSignPostShape: Shape {
    func path(in rect: CGRect) -> Path {
        let s = min(rect.width / 88.0, rect.height / 104.0)
        let ox = rect.minX + (rect.width - 88.0 * s) / 2.0
        let oy = rect.minY + (rect.height - 104.0 * s) / 2.0

        func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
            CGPoint(x: ox + x * s, y: oy + y * s)
        }

        var path = Path()
        // Smoothly filleted arched crown
        path.move(to: pt(26, 20))
        path.addCurve(to: pt(44, 7), control1: pt(30, 20), control2: pt(32, 7))
        path.addCurve(to: pt(62, 20), control1: pt(56, 7), control2: pt(58, 20))

        // Top-right generous rounded corner
        path.addLine(to: pt(65, 20))
        path.addCurve(to: pt(78, 33), control1: pt(72.5, 20), control2: pt(78, 25.5))

        // Right edge & bottom-right generous rounded corner
        path.addLine(to: pt(78, 57))
        path.addCurve(to: pt(65, 70), control1: pt(78, 64.5), control2: pt(72.5, 70))

        // Concave fillet flowing seamlessly into the cast-metal post
        path.addLine(to: pt(55, 70))
        path.addCurve(to: pt(50, 76), control1: pt(51.5, 70), control2: pt(50, 72.5))
        path.addLine(to: pt(49, 93))

        // Softly rounded post base cap anchored at (44, 98)
        path.addCurve(to: pt(44, 98), control1: pt(49, 96.5), control2: pt(46.8, 98))
        path.addCurve(to: pt(39, 93), control1: pt(41.2, 98), control2: pt(39, 96.5))

        // Post left side curving back into plaque bottom
        path.addLine(to: pt(38, 76))
        path.addCurve(to: pt(33, 70), control1: pt(38, 72.5), control2: pt(36.5, 70))

        // Bottom-left & top-left generous rounded corners
        path.addLine(to: pt(23, 70))
        path.addCurve(to: pt(10, 57), control1: pt(15.5, 70), control2: pt(10, 64.5))
        path.addLine(to: pt(10, 33))
        path.addCurve(to: pt(23, 20), control1: pt(10, 25.5), control2: pt(15.5, 20))
        path.closeSubpath()
        return path
    }
}

/// Crisp mini-plaque icon used in marker list rows, filter popover, and type selector.
/// Mirrors our rounded cast-metal roadside map pins with filleted arched crown, warm brass rim,
/// crown medallion dot, and 2 horizontal inscription bars inside.
struct MarkerIconPlaque: View {
    let type: MarkerType
    var size: CGFloat = 24

    var body: some View {
        let fill = LahmColors.plaqueFillColor(type)
        let rim = LahmColors.plaqueBrassRim
        let width = size
        let height = size * 0.94

        Canvas { context, canvasSize in
            let s = min(canvasSize.width / 88.0, canvasSize.height / 82.0)
            let ox = (canvasSize.width - 88.0 * s) / 2.0
            let oy = (canvasSize.height - 82.0 * s) / 2.0

            func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
                CGPoint(x: ox + x * s, y: oy + y * s)
            }

            // Single unified rounded plaque head (matches RoadsideSignPostShape head)
            var head = Path()
            head.move(to: pt(25, 21))
            head.addCurve(to: pt(44, 7), control1: pt(29.5, 21), control2: pt(31.5, 7))
            head.addCurve(to: pt(63, 21), control1: pt(56.5, 7), control2: pt(58.5, 21))
            head.addLine(to: pt(66, 21))
            head.addCurve(to: pt(80, 35), control1: pt(74, 21), control2: pt(80, 27))
            head.addLine(to: pt(80, 61))
            head.addCurve(to: pt(66, 75), control1: pt(80, 69), control2: pt(74, 75))
            head.addLine(to: pt(22, 75))
            head.addCurve(to: pt(8, 61), control1: pt(14, 75), control2: pt(8, 69))
            head.addLine(to: pt(8, 35))
            head.addCurve(to: pt(22, 21), control1: pt(8, 27), control2: pt(14, 21))
            head.closeSubpath()

            // Outer brass rim (drawn as double-width stroke underneath fill so inner half is clipped cleanly)
            context.stroke(
                head,
                with: .color(rim),
                style: StrokeStyle(lineWidth: max(1.4, 6.4 * s), lineCap: .round, lineJoin: .round)
            )
            context.fill(head, with: .color(fill))

            // Subtle rounded inner brass hairline
            let innerBox = CGRect(x: ox + 15.5 * s, y: oy + 28 * s, width: 57 * s, height: 40 * s)
            if innerBox.width > 4 && innerBox.height > 4 {
                context.stroke(
                    Path(roundedRect: innerBox, cornerRadius: 9 * s),
                    with: .color(rim.opacity(0.32)),
                    style: StrokeStyle(lineWidth: max(0.45, 1.2 * s))
                )
            }

            // Antique brass medallion dot centered in the arched crown
            let dotR = max(1.1, 4.3 * s)
            context.fill(
                Path(ellipseIn: CGRect(x: ox + 44 * s - dotR, y: oy + 19.5 * s - dotR, width: dotR * 2, height: dotR * 2)),
                with: .color(rim)
            )

            // Two horizontal inscription bars
            let inkColor = Color(hex: 0xFAF6F0, alpha: 0.82)
            let line1 = CGRect(x: ox + 25 * s, y: oy + 39.5 * s, width: 38 * s, height: max(1.0, 5.2 * s))
            let line2 = CGRect(x: ox + 31 * s, y: oy + 51.5 * s, width: 26 * s, height: max(1.0, 4.8 * s))
            context.fill(Path(roundedRect: line1, cornerRadius: line1.height / 2), with: .color(inkColor))
            context.fill(Path(roundedRect: line2, cornerRadius: line2.height / 2), with: .color(inkColor.opacity(0.82)))
        }
        .frame(width: width, height: height)
        .accessibilityHidden(true)
    }
}

/// Custom cast-metal Roadside Sign Post map pin: single continuous brass-rimmed silhouette
/// (rounded arched-crown plaque flowing seamlessly into its pedestal post) with bottom-anchored
/// spring selection pop and warm brass ground beacon.
struct PlaqueMapPin: View {
    let type: MarkerType
    var isSelected: Bool = false

    private let baseWidth: CGFloat = 32
    private let baseHeight: CGFloat = 38

    var body: some View {
        let fill = LahmColors.plaqueFillColor(type)
        let rim = LahmColors.plaqueBrassRim

        ZStack(alignment: .bottom) {
            // Subtle natural ground contact shadow right under the post base
            Ellipse()
                .fill(Color.black.opacity(isSelected ? 0.22 : 0.14))
                .frame(width: isSelected ? 12 : 8, height: isSelected ? 3.5 : 2.2)
                .blur(radius: isSelected ? 1.8 : 1.0)
                .offset(y: 1.5)

            // Single unified Roadside Sign Post canvas
            Canvas { context, canvasSize in
                let rect = CGRect(origin: .zero, size: canvasSize)
                let s = min(rect.width / 88.0, rect.height / 104.0)
                let ox = (rect.width - 88.0 * s) / 2.0
                let oy = (rect.height - 104.0 * s) / 2.0

                let silhouette = RoadsideSignPostShape().path(in: rect)

                // Outer brass rim (double-width stroke under cast-metal fill => crisp outer border, zero seam)
                context.stroke(
                    silhouette,
                    with: .color(rim),
                    style: StrokeStyle(
                        lineWidth: (isSelected ? 7.0 : 6.4) * s,
                        lineCap: .round,
                        lineJoin: .round
                    )
                )
                context.fill(silhouette, with: .color(fill))

                // Softly rounded inner antique-brass hairline frame
                let innerBox = CGRect(x: ox + 16.5 * s, y: oy + 26.5 * s, width: 55 * s, height: 37 * s)
                context.stroke(
                    Path(roundedRect: innerBox, cornerRadius: 9 * s),
                    with: .color(rim.opacity(0.32)),
                    style: StrokeStyle(lineWidth: max(0.5, 1.2 * s))
                )

                // Antique brass crown medallion dot
                let dotR = 4.2 * s
                context.fill(
                    Path(ellipseIn: CGRect(x: ox + 44 * s - dotR, y: oy + 18.5 * s - dotR, width: dotR * 2, height: dotR * 2)),
                    with: .color(rim)
                )

                // Crisp horizontal inscription lines
                let inkColor = Color(hex: 0xFAF6F0, alpha: 0.85)
                let line1 = CGRect(x: ox + 25.5 * s, y: oy + 38.5 * s, width: 37 * s, height: 5.0 * s)
                let line2 = CGRect(x: ox + 31.5 * s, y: oy + 49.5 * s, width: 25 * s, height: 4.5 * s)
                context.fill(Path(roundedRect: line1, cornerRadius: line1.height / 2), with: .color(inkColor))
                context.fill(Path(roundedRect: line2, cornerRadius: line2.height / 2), with: .color(inkColor.opacity(0.78)))

                // Subtle vertical fluted brass sheen down the cast-metal post
                var flute = Path()
                flute.move(to: CGPoint(x: ox + 44 * s, y: oy + 73.5 * s))
                flute.addLine(to: CGPoint(x: ox + 44 * s, y: oy + 92.5 * s))
                context.stroke(
                    flute,
                    with: .color(rim.opacity(0.38)),
                    style: StrokeStyle(lineWidth: 1.6 * s, lineCap: .round)
                )
            }
            .frame(width: baseWidth, height: baseHeight)
            .shadow(
                color: Color.black.opacity(isSelected ? 0.30 : 0.22),
                radius: isSelected ? 4.5 : 2.5,
                x: 0,
                y: isSelected ? 2.5 : 1.5
            )
            // Bottom-anchored spring pop keeps the sign post planted on the exact map coordinate
            .scaleEffect(isSelected ? 1.24 : 1.0, anchor: .bottom)
        }
        .frame(width: baseWidth, height: baseHeight, alignment: .bottom)
        .animation(.spring(response: 0.32, dampingFraction: 0.58), value: isSelected)
    }
}

// MARK: - Editorial Badges & Cards

struct LahmCard<Header: View, Body: View, Footer: View>: View {
    var bodyPadding: CGFloat = 14
    var fillHeight: Bool = true
    @ViewBuilder let header: () -> Header
    @ViewBuilder let bodyContent: () -> Body
    @ViewBuilder let footer: () -> Footer

    var body: some View {
        VStack(spacing: 0) {
            HStack(alignment: .center, spacing: 10) {
                header()
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity)
            .background(LahmColors.plaqueHeaderBar)

            VStack(alignment: .leading, spacing: 0) {
                bodyContent()
            }
            .padding(bodyPadding)
            .frame(
                maxWidth: .infinity,
                maxHeight: fillHeight ? .infinity : nil,
                alignment: .topLeading
            )
            .background(LahmColors.lightBackground)

            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 0.5)

            HStack {
                footer()
            }
            .padding(.horizontal, 16)
            .frame(maxWidth: .infinity)
            .frame(height: 58)
            .background(LahmColors.surfaceSecondary)
        }
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
        .shadow(color: Color.black.opacity(0.10), radius: 10, y: 4)
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
    }
}

struct LahmCardBadge: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.system(size: 12, weight: .semibold))
            .foregroundColor(LahmColors.primary)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(LahmColors.accent.opacity(0.20), in: Capsule())
            .overlay(
                Capsule()
                    .strokeBorder(LahmColors.accent.opacity(0.45), lineWidth: 0.8)
            )
    }
}

// MARK: - Warm Tactile Pill Buttons

enum LahmButtonStyle {
    case solid
    case tonal
    case ghost
}

struct LahmButton: View {
    let title: String
    let color: Color
    var style: LahmButtonStyle = .tonal
    var foregroundColor: Color? = nil
    var systemImage: String? = nil
    var fullWidth: Bool = false
    var floating: Bool = false
    var disabled: Bool = false
    var testId: String? = nil
    let action: () -> Void

    private var resolvedForeground: Color {
        if disabled {
            return LahmColors.textSecondary.opacity(0.55)
        }
        if let foregroundColor {
            return foregroundColor
        }
        switch style {
        case .solid:
            return LahmColors.onPrimary
        case .tonal, .ghost:
            return color
        }
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: 14, weight: .semibold))
                }
                Text(title)
                    .font(.system(size: 15, weight: .semibold))
                    .lineLimit(1)
            }
            .foregroundColor(resolvedForeground)
            .padding(.horizontal, style == .ghost ? 12 : (floating && !fullWidth ? 22 : 18))
            .padding(.vertical, style == .ghost ? 10 : (floating ? 12 : 11))
            .frame(minHeight: floating ? 46 : nil)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .background {
                switch style {
                case .solid:
                    Capsule()
                        .fill(disabled ? LahmColors.darkGrey.opacity(0.45) : color)
                case .tonal:
                    Capsule()
                        .fill(disabled ? LahmColors.surfaceSecondary : color.opacity(0.14))
                case .ghost:
                    Capsule()
                        .fill(Color.clear)
                }
            }
            .overlay {
                if style == .tonal {
                    Capsule()
                        .strokeBorder(
                            disabled ? LahmColors.separator : color.opacity(0.28),
                            lineWidth: 1
                        )
                }
            }
            .shadow(
                color: floating ? Color.black.opacity(disabled ? 0.08 : 0.20) : .clear,
                radius: floating ? 10 : 0,
                x: 0,
                y: floating ? 4 : 0
            )
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .modifier(OptionalTestId(testId: testId))
    }
}

struct OptionalAccessibilityLabel: ViewModifier {
    let label: String?
    func body(content: Content) -> some View {
        if let label {
            content.accessibilityLabel(label)
        } else {
            content
        }
    }
}

struct OptionalTestId: ViewModifier {
    let testId: String?
    func body(content: Content) -> some View {
        if let testId {
            content.accessibilityIdentifier(testId)
        } else {
            content
        }
    }
}

// MARK: - Editorial Alert & Form Inputs

struct LahmAlert: View {
    let text: String
    var onDismiss: (() -> Void)? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LahmColors.alert)
                Text("Looks like something went wrong")
                    .font(LahmTypography.serifRowTitle(15, weight: .bold))
                    .foregroundColor(LahmColors.textPrimary)
            }
            Text(text)
                .font(.system(size: 14))
                .foregroundColor(LahmColors.textSecondary)
                .fixedSize(horizontal: false, vertical: true)

            if let onDismiss {
                HStack {
                    Spacer()
                    LahmButton(title: "Dismiss", color: LahmColors.alert, style: .ghost, action: onDismiss)
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(LahmColors.alert.opacity(0.12), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.alert.opacity(0.38), lineWidth: 1.2)
        )
    }
}

struct FormGroup: View {
    let label: String
    @Binding var text: String
    var placeholder: String = ""
    var multiline: Bool = false
    var disabled: Bool = false
    var keyboardType: UIKeyboardType = .default
    var testId: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(LahmColors.textSecondary)
                .padding(.horizontal, 2)

            if multiline {
                ZStack(alignment: .topLeading) {
                    if text.isEmpty && !placeholder.isEmpty {
                        Text(placeholder)
                            .foregroundColor(LahmColors.textSecondary.opacity(0.65))
                            .font(.system(size: 15))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 12)
                            .allowsHitTesting(false)
                    }
                    TextEditor(text: $text)
                        .scrollContentBackground(.hidden)
                        .disabled(disabled)
                        .font(.system(size: 15))
                        .foregroundColor(LahmColors.textPrimary)
                        .frame(height: 148)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 6)
                        .modifier(OptionalTestId(testId: testId))
                }
                .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(LahmColors.primary.opacity(0.28), lineWidth: 1.5)
                )
            } else {
                TextField(placeholder, text: $text)
                    .disabled(disabled)
                    .keyboardType(keyboardType)
                    .textInputAutocapitalization(keyboardType == .emailAddress ? .never : .sentences)
                    .autocorrectionDisabled(keyboardType == .emailAddress || keyboardType == .numbersAndPunctuation)
                    .font(.system(size: 15))
                    .foregroundColor(LahmColors.textPrimary)
                    .padding(.horizontal, 13)
                    .padding(.vertical, 11)
                    .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(LahmColors.primary.opacity(0.28), lineWidth: 1.5)
                    )
                    .modifier(OptionalTestId(testId: testId))
            }
        }
        .padding(.top, 8)
    }
}

struct MarkerTypeSelector: View {
    @Binding var selectedType: MarkerType
    var disabled: Bool = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Marker Type:")
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(LahmColors.textSecondary)
                .padding(.horizontal, 2)

            HStack(spacing: 10) {
                MarkerIconPlaque(type: selectedType, size: 22)

                Picker("Marker Type", selection: $selectedType) {
                    Text(MarkerTypeHelpers.shared.description(type: .official)).tag(MarkerType.official)
                    Text(MarkerTypeHelpers.shared.description(type: .other)).tag(MarkerType.other)
                }
                .pickerStyle(.menu)
                .tint(LahmColors.textPrimary)
                .disabled(disabled)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityIdentifier(TestIds.shared.MARKER_TYPE_PICKER)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(LahmColors.primary.opacity(0.28), lineWidth: 1.5)
            )
        }
        .padding(.top, 8)
    }
}

struct LocationEntrySwitch: View {
    @Binding var useDeviceLocation: Bool

    var body: some View {
        Toggle(isOn: $useDeviceLocation) {
            Text("I would like to use my location")
                .font(.system(size: 15, weight: .medium))
                .foregroundColor(LahmColors.textPrimary)
        }
        .tint(LahmColors.goGreen)
        .accessibilityIdentifier(TestIds.shared.LOCATION_ENTRY_SWITCH)
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }
}

// MARK: - Centered Target Map Pin (fixed overlay while panning map underneath)

struct CenteredTargetMapPin: View {
    let type: MarkerType
    var isMoving: Bool = false

    var body: some View {
        ZStack {
            // Ground crosshair target dot anchored directly at the view's center (0, 0)
            ZStack {
                Circle()
                    .fill(LahmColors.primary.opacity(isMoving ? 0.24 : 0.14))
                    .frame(width: isMoving ? 18 : 12, height: isMoving ? 18 : 12)
                Circle()
                    .fill(LahmColors.primary)
                    .frame(width: 5, height: 5)
            }

            // Pin anchored so its bottom post tip lands directly on (0, 0) when resting,
            // lifting slightly while the map is being dragged underneath.
            PlaqueMapPin(type: type, isSelected: true)
                .offset(y: -21 + (isMoving ? -8 : 0))
        }
        .animation(.spring(response: 0.22, dampingFraction: 0.72), value: isMoving)
        .allowsHitTesting(false)
    }
}

// MARK: - Coordinate Input Fields (shared by SubmitMarkerView & AdminScreen)

struct CoordinateInputFields: View {
    let latitude: Double
    let longitude: Double
    var disabled: Bool = false
    var onValidityChange: ((Bool) -> Void)? = nil
    let onCoordinateChange: (_ latitude: Double, _ longitude: Double) -> Void

    @State private var latText: String
    @State private var lngText: String
    @State private var lastEmittedLat: Double? = nil
    @State private var lastEmittedLng: Double? = nil
    @State private var isValid = true
    @State private var pasteFeedback: String? = nil
    @State private var pasteFeedbackTask: Task<Void, Never>? = nil

    init(
        latitude: Double,
        longitude: Double,
        disabled: Bool = false,
        onValidityChange: ((Bool) -> Void)? = nil,
        onCoordinateChange: @escaping (_ latitude: Double, _ longitude: Double) -> Void
    ) {
        self.latitude = latitude
        self.longitude = longitude
        self.disabled = disabled
        self.onValidityChange = onValidityChange
        self.onCoordinateChange = onCoordinateChange
        _latText = State(initialValue: CoordinateUtils.shared.format(value: latitude))
        _lngText = State(initialValue: CoordinateUtils.shared.format(value: longitude))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                FormGroup(
                    label: "Latitude:",
                    text: Binding(
                        get: { latText },
                        set: { handleUserEdit(newLatText: $0, newLngText: lngText) }
                    ),
                    disabled: disabled,
                    keyboardType: .numbersAndPunctuation,
                    testId: TestIds.shared.MANUAL_LAT_INPUT
                )

                FormGroup(
                    label: "Longitude:",
                    text: Binding(
                        get: { lngText },
                        set: { handleUserEdit(newLatText: latText, newLngText: $0) }
                    ),
                    disabled: disabled,
                    keyboardType: .numbersAndPunctuation,
                    testId: TestIds.shared.MANUAL_LNG_INPUT
                )
            }

            HStack(spacing: 8) {
                Button {
                    pasteCoordinatePairFromClipboard()
                } label: {
                    Label("Paste lat, lng", systemImage: "doc.on.clipboard")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(LahmColors.primary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(LahmColors.surfaceSecondary, in: Capsule())
                        .overlay(
                            Capsule()
                                .strokeBorder(LahmColors.separator, lineWidth: 1)
                        )
                }
                .buttonStyle(.plain)
                .disabled(disabled)
                .fixedSize(horizontal: true, vertical: false)

                if let pasteFeedback {
                    Text(pasteFeedback)
                        .font(.system(size: 11.5, weight: .medium))
                        .foregroundColor(LahmColors.textSecondary)
                        .lineLimit(2)
                }

                Spacer(minLength: 0)
            }

            if !isValid {
                Text("Enter a valid latitude (-90 to 90) and longitude (-180 to 180).")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(LahmColors.alert)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .onChange(of: latitude) { _, _ in
            syncFromExternalIfNeeded()
        }
        .onChange(of: longitude) { _, _ in
            syncFromExternalIfNeeded()
        }
        .onDisappear {
            pasteFeedbackTask?.cancel()
        }
    }

    private func handleUserEdit(newLatText: String, newLngText: String) {
        latText = newLatText
        lngText = newLngText

        let parsedLat = CoordinateUtils.shared.parseLatitude(input: newLatText)?.doubleValue
        let parsedLng = CoordinateUtils.shared.parseLongitude(input: newLngText)?.doubleValue
        let valid = parsedLat != nil && parsedLng != nil
        if isValid != valid {
            isValid = valid
            onValidityChange?(valid)
        }

        if let parsedLat, let parsedLng {
            lastEmittedLat = parsedLat
            lastEmittedLng = parsedLng
            if abs(parsedLat - latitude) > 1e-7 || abs(parsedLng - longitude) > 1e-7 {
                onCoordinateChange(parsedLat, parsedLng)
            }
        }
    }

    private func syncFromExternalIfNeeded() {
        if let emittedLat = lastEmittedLat,
           let emittedLng = lastEmittedLng,
           abs(latitude - emittedLat) < 1e-7,
           abs(longitude - emittedLng) < 1e-7 {
            return
        }
        lastEmittedLat = nil
        lastEmittedLng = nil
        latText = CoordinateUtils.shared.format(value: latitude)
        lngText = CoordinateUtils.shared.format(value: longitude)
        if !isValid {
            isValid = true
            onValidityChange?(true)
        }
    }

    private func pasteCoordinatePairFromClipboard() {
        let raw = UIPasteboard.general.string ?? ""
        guard let pair = CoordinateUtils.shared.parsePair(input: raw) else {
            showTemporaryPasteFeedback("Clipboard doesn't contain a valid lat, lng pair")
            return
        }
        latText = CoordinateUtils.shared.format(value: pair.latitude)
        lngText = CoordinateUtils.shared.format(value: pair.longitude)
        lastEmittedLat = pair.latitude
        lastEmittedLng = pair.longitude
        if !isValid {
            isValid = true
            onValidityChange?(true)
        }
        onCoordinateChange(pair.latitude, pair.longitude)
        showTemporaryPasteFeedback("Coordinates pasted")
    }

    private func showTemporaryPasteFeedback(_ message: String) {
        pasteFeedbackTask?.cancel()
        pasteFeedback = message
        pasteFeedbackTask = Task { @MainActor in
            try? await Task.sleep(for: .seconds(2.5))
            guard !Task.isCancelled else { return }
            pasteFeedback = nil
        }
    }
}

// MARK: - Navigation Dialog Helper (shared by Explore Contextual GO Orb & AdminScreen)

struct MapNavigationDialogModifier: ViewModifier {
    @Binding var isPresented: Bool
    let latitude: Double
    let longitude: Double

    func body(content: Content) -> some View {
        content.confirmationDialog("Open Location in Maps", isPresented: $isPresented) {
            Button("Apple Maps") {
                if let url = URL(string: "http://maps.apple.com/?daddr=\(latitude),\(longitude)") {
                    UIApplication.shared.open(url)
                }
            }
            Button("Google Maps") {
                let appUrl = URL(string: "comgooglemaps://?daddr=\(latitude),\(longitude)&directionsmode=driving")
                let webUrl = URL(string: "https://www.google.com/maps/dir/?api=1&destination=\(latitude),\(longitude)")
                if let appUrl, UIApplication.shared.canOpenURL(appUrl) {
                    UIApplication.shared.open(appUrl)
                } else if let webUrl {
                    UIApplication.shared.open(webUrl)
                }
            }
            if let wazeUrl = URL(string: "waze://?ll=\(latitude),\(longitude)&navigate=yes"),
               UIApplication.shared.canOpenURL(wazeUrl) {
                Button("Waze") {
                    UIApplication.shared.open(wazeUrl)
                }
            }
            Button("Cancel", role: .cancel) {}
        }
    }
}

extension View {
    func mapNavigationDialog(isPresented: Binding<Bool>, latitude: Double, longitude: Double) -> some View {
        modifier(MapNavigationDialogModifier(isPresented: isPresented, latitude: latitude, longitude: longitude))
    }
}

struct LocationNavigationButton: View {
    let latitude: Double
    let longitude: Double
    var size: CGFloat = 56
    @State private var showChoices = false

    var body: some View {
        Button {
            showChoices = true
        } label: {
            VStack(spacing: 1) {
                Image(systemName: "arrow.triangle.turn.up.right.diamond.fill")
                    .font(.system(size: 18, weight: .semibold))
                Text("GO")
                    .font(.system(size: 11, weight: .heavy))
                    .tracking(0.6)
            }
            .foregroundColor(LahmColors.lightText)
            .frame(width: size, height: size)
            .lahmGlassCircle(tint: LahmColors.goGreen, interactive: true)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(TestIds.shared.VIEW_MARKER_GO_BUTTON)
        .mapNavigationDialog(isPresented: $showChoices, latitude: latitude, longitude: longitude)
    }
}

// MARK: - Photo Badges, VisionKit Live Text & Carousel

enum IconBadgeKind {
    case expand, trash, warning, refresh

    var systemImage: String {
        switch self {
        case .expand: return "arrow.up.left.and.arrow.down.right"
        case .trash: return "trash.fill"
        case .warning: return "exclamationmark.triangle.fill"
        case .refresh: return "arrow.clockwise"
        }
    }

    var background: Color {
        switch self {
        case .expand: return Color.black.opacity(0.55)
        case .trash: return LahmColors.red400
        case .warning: return LahmColors.yellow400
        case .refresh: return LahmColors.gray400
        }
    }
}

struct IconBadge: View {
    let kind: IconBadgeKind
    var testId: String? = nil
    var action: (() -> Void)? = nil

    var body: some View {
        let circle = Image(systemName: kind.systemImage)
            .font(.system(size: 13, weight: .semibold))
            .foregroundColor(.white)
            .frame(width: 32, height: 32)
            .background(kind.background, in: Circle())
            .overlay(
                Circle()
                    .strokeBorder(Color.white.opacity(0.25), lineWidth: 0.75)
            )
            .shadow(color: Color.black.opacity(0.2), radius: 3, y: 1)

        if let action {
            Button(action: action) { circle }
                .buttonStyle(.plain)
                .modifier(OptionalTestId(testId: testId))
        } else {
            circle.modifier(OptionalTestId(testId: testId))
        }
    }
}

/// UIImageView wrapper with native iOS VisionKit Live Text (`ImageAnalysisInteraction`).
struct LiveTextImageView: UIViewRepresentable {
    let image: UIImage
    var contentMode: UIView.ContentMode = .scaleAspectFill

    func makeUIView(context: Context) -> UIImageView {
        let imageView = UIImageView(image: image)
        imageView.contentMode = contentMode
        imageView.clipsToBounds = true
        imageView.isUserInteractionEnabled = true
        imageView.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        imageView.setContentCompressionResistancePriority(.defaultLow, for: .vertical)
        imageView.setContentHuggingPriority(.defaultLow, for: .horizontal)
        imageView.setContentHuggingPriority(.defaultLow, for: .vertical)
        if ImageAnalyzer.isSupported {
            let interaction = ImageAnalysisInteraction()
            interaction.preferredInteractionTypes = .textSelection
            imageView.addInteraction(interaction)
            context.coordinator.interaction = interaction
            context.coordinator.analyze(image: image)
        }
        return imageView
    }

    func updateUIView(_ uiView: UIImageView, context: Context) {
        if uiView.image !== image {
            uiView.image = image
            context.coordinator.analyze(image: image)
        }
        uiView.contentMode = contentMode
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    final class Coordinator {
        var interaction: ImageAnalysisInteraction?
        private let analyzer = ImageAnalyzer()
        private var task: Task<Void, Never>?

        func analyze(image: UIImage) {
            task?.cancel()
            guard let interaction, ImageAnalyzer.isSupported else { return }
            task = Task { @MainActor in
                let config = ImageAnalyzer.Configuration([.text])
                if let analysis = try? await analyzer.analyze(image, configuration: config) {
                    interaction.analysis = analysis
                }
            }
        }
    }
}

final class RemoteImageCache {
    static let shared = RemoteImageCache()

    private let memoryCache: NSCache<NSURL, UIImage> = {
        let cache = NSCache<NSURL, UIImage>()
        cache.countLimit = 100
        cache.totalCostLimit = 64 * 1024 * 1024
        return cache
    }()

    private let session: URLSession = {
        let config = URLSessionConfiguration.default
        config.urlCache = URLCache(
            memoryCapacity: 32 * 1024 * 1024,
            diskCapacity: 200 * 1024 * 1024,
            diskPath: "lahm_image_cache"
        )
        config.requestCachePolicy = .returnCacheDataElseLoad
        config.timeoutIntervalForRequest = 30
        config.timeoutIntervalForResource = 60
        return URLSession(configuration: config)
    }()

    func cachedImage(for url: URL) -> UIImage? {
        memoryCache.object(forKey: url as NSURL)
    }

    func loadImage(from url: URL) async throws -> UIImage {
        if let cached = memoryCache.object(forKey: url as NSURL) {
            return cached
        }
        let (data, response) = try await session.data(from: url)
        if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            throw URLError(.badServerResponse)
        }
        guard let image = UIImage(data: data) else {
            throw URLError(.cannotDecodeContentData)
        }
        let cost = Int(image.size.width * image.size.height * image.scale * image.scale * 4)
        memoryCache.setObject(image, forKey: url as NSURL, cost: cost)
        return image
    }
}

struct RemoteOrLocalImagePreview: View {
    let url: URL?
    let localImage: UIImage?
    var cornerRadius: CGFloat = 14
    @State private var loadedImage: UIImage?
    @State private var loadFailed = false
    @State private var retryCount = 0
    @State private var showFullScreen = false

    private var activeImage: UIImage? {
        localImage ?? loadedImage ?? url.flatMap { RemoteImageCache.shared.cachedImage(for: $0) }
    }

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Group {
                if let img = activeImage {
                    LiveTextImageView(image: img, contentMode: .scaleAspectFill)
                } else if loadFailed {
                    Rectangle()
                        .fill(LahmColors.surfaceSecondary)
                        .overlay(
                            VStack(spacing: 8) {
                                Image(systemName: "photo")
                                    .font(.system(size: 28))
                                    .foregroundColor(LahmColors.accent)
                                Text("Unable to load photo")
                                    .font(.system(size: 14, weight: .medium))
                                    .foregroundColor(LahmColors.textSecondary)
                                LahmButton(title: "Retry", color: LahmColors.primary, style: .tonal) {
                                    retryCount += 1
                                }
                            }
                        )
                } else {
                    Rectangle()
                        .fill(LahmColors.surfaceSecondary)
                        .overlay(ProgressView().tint(LahmColors.primary))
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .clipped()

            if activeImage != nil {
                IconBadge(kind: .expand, testId: TestIds.shared.PHOTO_EXPAND_BUTTON) {
                    showFullScreen = true
                }
                .padding(10)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1.2)
        )
        .task(id: "\(url?.absoluteString ?? "")-\(retryCount)") {
            guard localImage == nil, let url else { return }
            if let cached = RemoteImageCache.shared.cachedImage(for: url) {
                loadedImage = cached
                loadFailed = false
                return
            }
            loadFailed = false
            do {
                let img = try await RemoteImageCache.shared.loadImage(from: url)
                guard !Task.isCancelled else { return }
                loadedImage = img
            } catch {
                guard !Task.isCancelled else { return }
                loadFailed = true
            }
        }
        .fullScreenCover(isPresented: $showFullScreen) {
            FullScreenPhotoViewer(image: activeImage) {
                showFullScreen = false
            }
        }
    }
}

struct FullScreenPhotoViewer: View {
    let image: UIImage?
    var url: URL? = nil
    let onDismiss: () -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var loadedImage: UIImage? = nil
    @State private var loadFailed = false
    @State private var scale: CGFloat = 1.0
    @State private var lastScale: CGFloat = 1.0

    private var activeImage: UIImage? {
        image ?? loadedImage ?? url.flatMap { RemoteImageCache.shared.cachedImage(for: $0) }
    }

    private func close() {
        onDismiss()
        dismiss()
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            if let displayImage = activeImage {
                LiveTextImageView(image: displayImage, contentMode: .scaleAspectFit)
                    .scaleEffect(scale)
                    .gesture(
                        MagnificationGesture()
                            .onChanged { value in
                                scale = min(max(lastScale * value, 1.0), 4.0)
                            }
                            .onEnded { _ in
                                lastScale = scale
                            }
                    )
                    .onTapGesture(count: 2) {
                        withAnimation(.spring(response: 0.25, dampingFraction: 0.85)) {
                            if scale > 1.05 {
                                scale = 1.0
                                lastScale = 1.0
                            } else {
                                scale = 2.2
                                lastScale = 2.2
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if loadFailed {
                VStack(spacing: 10) {
                    Image(systemName: "photo")
                        .font(.system(size: 32))
                        .foregroundColor(.white.opacity(0.65))
                    Text("Unable to load photo")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundColor(.white.opacity(0.8))
                }
            } else {
                ProgressView()
                    .scaleEffect(1.2)
                    .tint(.white)
            }
        }
        .task(id: url?.absoluteString ?? "") {
            guard image == nil, let url else { return }
            if let cached = RemoteImageCache.shared.cachedImage(for: url) {
                loadedImage = cached
                loadFailed = false
                return
            }
            loadFailed = false
            do {
                let fetched = try await RemoteImageCache.shared.loadImage(from: url)
                guard !Task.isCancelled else { return }
                loadedImage = fetched
            } catch {
                guard !Task.isCancelled else { return }
                loadFailed = true
            }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            HStack {
                Spacer()
                Button(action: close) {
                    Image(systemName: "xmark")
                        .font(.system(size: 18, weight: .bold))
                        .foregroundColor(.white)
                        .frame(width: 44, height: 44)
                        .lahmGlassCircle(tint: Color.black.opacity(0.55), interactive: true)
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Close")
                .accessibilityIdentifier(TestIds.shared.PHOTO_FULLSCREEN_CLOSE)
            }
            .padding(.horizontal, 18)
            .padding(.top, 8)
            .padding(.bottom, 8)
            .background(Color.black)
        }
    }
}

struct PhotoCarousel: View {
    let photoUrls: [String]
    var height: CGFloat = 240
    @State private var selection = 0

    var body: some View {
        if !photoUrls.isEmpty {
            VStack(spacing: 10) {
                TabView(selection: $selection) {
                    ForEach(Array(photoUrls.enumerated()), id: \.offset) { index, urlString in
                        RemoteOrLocalImagePreview(url: URL(string: urlString), localImage: nil, cornerRadius: 14)
                            .tag(index)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                .frame(height: height)

                if photoUrls.count > 1 {
                    HStack(spacing: 7) {
                        ForEach(0..<photoUrls.count, id: \.self) { idx in
                            Capsule()
                                .fill(idx == selection ? LahmColors.primary : LahmColors.accent.opacity(0.42))
                                .frame(width: idx == selection ? 20 : 7, height: 7)
                                .animation(.spring(response: 0.25, dampingFraction: 0.8), value: selection)
                        }
                    }
                    .padding(.vertical, 2)
                }
            }
        }
    }
}

// MARK: - Keyboard Observer & Floating Liquid Glass Action Bar

func dismissActiveKeyboard() {
    UIApplication.shared.sendAction(
        #selector(UIResponder.resignFirstResponder),
        to: nil,
        from: nil,
        for: nil
    )
}

final class KeyboardObserver: ObservableObject {
    @Published var isVisible: Bool = false
    @Published var height: CGFloat = 0

    private var showObserver: NSObjectProtocol?
    private var changeObserver: NSObjectProtocol?
    private var hideObserver: NSObjectProtocol?

    init() {
        showObserver = NotificationCenter.default.addObserver(
            forName: UIResponder.keyboardWillShowNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            self?.handleKeyboard(notification: notification, showing: true)
        }
        changeObserver = NotificationCenter.default.addObserver(
            forName: UIResponder.keyboardWillChangeFrameNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self, self.isVisible else { return }
            self.handleKeyboard(notification: notification, showing: true)
        }
        hideObserver = NotificationCenter.default.addObserver(
            forName: UIResponder.keyboardWillHideNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            self?.handleKeyboard(notification: notification, showing: false)
        }
    }

    deinit {
        if let showObserver { NotificationCenter.default.removeObserver(showObserver) }
        if let changeObserver { NotificationCenter.default.removeObserver(changeObserver) }
        if let hideObserver { NotificationCenter.default.removeObserver(hideObserver) }
    }

    private func handleKeyboard(notification: Notification, showing: Bool) {
        let duration = (notification.userInfo?[UIResponder.keyboardAnimationDurationUserInfoKey] as? Double) ?? 0.25
        let newHeight: CGFloat
        if showing,
           let frame = notification.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect {
            let screenHeight = UIScreen.main.bounds.height
            let overlap = max(0, screenHeight - frame.minY)
            newHeight = overlap > 0 ? overlap : (frame.minY < screenHeight ? frame.height : 0)
        } else {
            newHeight = 0
        }
        let visible = showing && newHeight > 0
        withAnimation(.easeOut(duration: min(0.16, max(0.10, duration)))) {
            self.isVisible = visible
            self.height = visible ? newHeight : 0
        }
    }
}

struct DetachedGlassOrbButton: View {
    let systemImage: String
    let color: Color
    var size: CGFloat = 46
    var disabled: Bool = false
    var accessibilityLabelText: String? = nil
    var testId: String? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 16, weight: .bold))
                .foregroundColor(disabled ? LahmColors.textSecondary.opacity(0.45) : color)
                .frame(width: size, height: size)
                .lahmGlassCircle(interactive: !disabled)
                .shadow(color: Color.black.opacity(0.12), radius: 8, x: 0, y: 3)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .modifier(OptionalAccessibilityLabel(label: accessibilityLabelText))
        .modifier(OptionalTestId(testId: testId))
    }
}

struct DetachedGlassCluster<Content: View>: View {
    var height: CGFloat = 46
    @ViewBuilder let content: () -> Content

    var body: some View {
        HStack(spacing: 0) {
            content()
        }
        .frame(height: height)
        .lahmGlassCapsule(interactive: true)
        .shadow(color: Color.black.opacity(0.12), radius: 8, x: 0, y: 3)
    }
}

struct KeyboardDismissGlassButton: View {
    var action: () -> Void = dismissActiveKeyboard

    var body: some View {
        Button(action: action) {
            Image(systemName: "keyboard.chevron.compact.down")
                .font(.system(size: 17, weight: .semibold))
                .foregroundColor(LahmColors.primary)
                .frame(width: 44, height: 44)
                .lahmGlassCircle(interactive: true)
                .shadow(color: Color.black.opacity(0.12), radius: 8, x: 0, y: 3)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Dismiss Keyboard")
        .accessibilityIdentifier("keyboard_done_button")
    }
}

struct FloatingGlassActionBar<Content: View>: View {
    var bottomPadding: CGFloat = 12
    var horizontalPadding: CGFloat = 18
    var scrimColor: Color = LahmColors.lightBackground
    var showKeyboardDismiss: Bool = true
    var externalKeyboardVisible: Bool? = nil
    @ViewBuilder let content: () -> Content

    @StateObject private var keyboard = KeyboardObserver()

    private var isKeyboardVisible: Bool {
        externalKeyboardVisible ?? keyboard.isVisible
    }

    var body: some View {
        HStack(spacing: 10) {
            content()

            if showKeyboardDismiss && isKeyboardVisible {
                KeyboardDismissGlassButton()
                    .transition(.scale(scale: 0.78).combined(with: .opacity))
            }
        }
        .frame(maxWidth: .infinity)
        .animation(.spring(response: 0.28, dampingFraction: 0.82), value: isKeyboardVisible)
        .padding(.horizontal, horizontalPadding)
        .padding(.top, 18)
        .padding(.bottom, bottomPadding)
        .background(alignment: .bottom) {
            LinearGradient(
                colors: [
                    scrimColor.opacity(0.0),
                    scrimColor.opacity(0.72),
                    scrimColor.opacity(0.92),
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea(edges: .bottom)
            .allowsHitTesting(false)
        }
    }
}

// MARK: - Editorial Toast

struct ToastBanner: View {
    let message: String?

    var body: some View {
        if let message, !message.isEmpty {
            HStack(spacing: 8) {
                Image(systemName: "checkmark.circle.fill")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(LahmColors.accent)
                Text(message)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundColor(LahmColors.lightText)
                    .multilineTextAlignment(.leading)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 11)
            .background(Color(hex: 0x231911, alpha: 0.94), in: Capsule())
            .overlay(
                Capsule()
                    .strokeBorder(LahmColors.accent.opacity(0.4), lineWidth: 1)
            )
            .shadow(color: Color.black.opacity(0.24), radius: 10, y: 4)
            .padding(.horizontal, 20)
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}
