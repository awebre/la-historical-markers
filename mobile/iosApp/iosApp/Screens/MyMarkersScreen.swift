import MapKit
import SwiftUI
import Shared

private enum MyMarkersDetent: Equatable {
    case peek
    case medium
    case expanded
}

// MARK: - Passport Ink Stamp Medallion (Shared by My Markers & SavedMarkerModal)

struct PassportStampMedallion: View {
    let type: String
    let label: String
    var count: Int? = nil
    var isFilled: Bool = false
    var isMuted: Bool = false
    var isDimmed: Bool = false
    var diameter: CGFloat = 58
    var action: (() -> Void)? = nil

    private var ink: Color {
        SavedCategoryIcon.inkColor(forCategoryType: type)
    }

    private var activeStroke: Color {
        isMuted ? LahmColors.textSecondary.opacity(0.45) : ink
    }

    private var innerRingColor: Color {
        if isFilled {
            return LahmColors.lightText.opacity(0.42)
        }
        return isMuted ? LahmColors.textSecondary.opacity(0.22) : ink.opacity(0.36)
    }

    private var fillColor: Color {
        if isFilled {
            return ink
        }
        return isMuted ? LahmColors.surfaceSecondary.opacity(0.6) : ink.opacity(0.10)
    }

    private var glyphColor: Color {
        if isFilled {
            return LahmColors.lightText
        }
        return isMuted ? LahmColors.textSecondary.opacity(0.8) : ink
    }

    private var labelColor: Color {
        if isFilled {
            return ink
        }
        return isMuted ? LahmColors.textSecondary : LahmColors.textPrimary
    }

    var body: some View {
        let content = VStack(spacing: 6) {
            ZStack(alignment: .bottomTrailing) {
                ZStack {
                    Circle()
                        .fill(fillColor)

                    Circle()
                        .strokeBorder(activeStroke, lineWidth: isFilled ? 2.0 : 1.5)

                    Circle()
                        .inset(by: 4)
                        .strokeBorder(innerRingColor, lineWidth: 1.0)

                    PassportCategoryGlyph(
                        type: type,
                        size: diameter * 0.37,
                        color: glyphColor
                    )
                }
                .frame(width: diameter, height: diameter)
                .shadow(
                    color: isFilled ? ink.opacity(0.26) : Color.clear,
                    radius: 6,
                    y: 2
                )

                if let count {
                    Text("\(count)")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(isFilled ? ink : LahmColors.lightText)
                        .padding(.horizontal, 5.5)
                        .frame(minWidth: 21, minHeight: 21)
                        .background(
                            Capsule()
                                .fill(isFilled ? LahmColors.lightBackground : ink)
                        )
                        .overlay(
                            Capsule()
                                .strokeBorder(isFilled ? ink : LahmColors.lightBackground, lineWidth: 2)
                        )
                        .offset(x: 3, y: 3)
                }
            }
            .scaleEffect(isFilled ? 1.04 : 1.0)

            Text(label)
                .font(.system(size: 12, weight: isFilled ? .bold : .semibold))
                .foregroundColor(labelColor)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .multilineTextAlignment(.center)
        }
        .opacity(isDimmed ? 0.52 : 1.0)
        .animation(.spring(response: 0.26, dampingFraction: 0.78), value: isFilled)
        .animation(.easeInOut(duration: 0.18), value: isDimmed)

        if let action {
            Button(action: action) {
                content
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        } else {
            content
        }
    }
}

// MARK: - My Markers Screen

struct MyMarkersScreen: View {
    @EnvironmentObject private var appState: AppState
    // Offset slightly south of central Louisiana so the full state sits cleanly above the bottom drawer
    @State private var cameraPosition: MapCameraPosition = .region(
        MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: 30.15, longitude: Locations.shared.center.longitude),
            span: MKCoordinateSpan(latitudeDelta: 5.2, longitudeDelta: 5.2)
        )
    )
    @State private var sheetDetent: MyMarkersDetent = .medium
    @State private var selectedCategoryKey: String? = nil
    @State private var editingMarker: IdentifiableSavedMarker? = nil

    private var stats: [CategoryStat] {
        SavedMarkerStatsCalculator.shared.computeStats(savedMarkers: appState.savedMarkers)
    }

    private var selectedStat: CategoryStat? {
        guard let key = selectedCategoryKey else { return nil }
        return stats.first { $0.key == key }
    }

    private var displayedMarkers: [SavedMarker] {
        guard let active = selectedStat else { return appState.savedMarkers }
        return appState.savedMarkers.filter { marker in
            marker.categories.contains { cat in
                if active.type == SavedMarkerCategory.companion.TYPE_CUSTOM {
                    return cat.type == SavedMarkerCategory.companion.TYPE_CUSTOM &&
                        (cat.value ?? "").caseInsensitiveCompare(active.label) == .orderedSame
                }
                return cat.type == active.type
            }
        }
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            Map(position: $cameraPosition) {
                UserAnnotation()
                ForEach(displayedMarkers, id: \.id) { marker in
                    Annotation(marker.name, coordinate: marker.coordinate, anchor: .bottom) {
                        PlaqueMapPin(type: marker.type, isSelected: false)
                            .onTapGesture {
                                editingMarker = IdentifiableSavedMarker(marker)
                            }
                            .accessibilityLabel(marker.name)
                            .accessibilityAddTraits(.isButton)
                    }
                    .annotationTitles(.hidden)
                }
            }
            .mapStyle(.standard(elevation: .realistic))
            .ignoresSafeArea()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .accessibilityIdentifier(TestIds.shared.MY_MARKERS_MAP)

            // Isolated 120Hz draggable Field Log drawer
            MyMarkersBottomOverlay(
                sheetDetent: $sheetDetent,
                selectedCategoryKey: $selectedCategoryKey,
                totalSavedCount: appState.savedMarkers.count,
                displayedMarkers: displayedMarkers,
                selectedStatLabel: selectedStat?.label,
                stats: stats,
                authoredApprovalStatus: appState.authoredApprovalStatus,
                onSelectMarker: { marker in
                    let delta = Locations.shared.MARKER_ZOOM_DELTA * 2.5
                    withAnimation(.easeInOut(duration: 0.35)) {
                        cameraPosition = .region(
                            MKCoordinateRegion(
                                center: CLLocationCoordinate2D(
                                    latitude: marker.latitude - delta * 0.20,
                                    longitude: marker.longitude
                                ),
                                span: MKCoordinateSpan(latitudeDelta: delta, longitudeDelta: delta)
                            )
                        )
                    }
                    editingMarker = IdentifiableSavedMarker(marker)
                }
            )
        }
        .onChange(of: appState.savedMarkers.count) { _, _ in
            if let key = selectedCategoryKey, !stats.contains(where: { $0.key == key }) {
                selectedCategoryKey = nil
            }
        }
        .task(id: appState.selectedTab) {
            if appState.selectedTab == .myMarkers && appState.authSession.isSignedIn {
                await appState.syncAuthoredMarkers()
            }
        }
        .fullScreenCover(item: $editingMarker) { item in
            SavedMarkerModal(marker: item.marker) {
                editingMarker = nil
            }
            .environmentObject(appState)
        }
    }
}

private struct MyMarkersBottomOverlay: View {
    @Binding var sheetDetent: MyMarkersDetent
    @Binding var selectedCategoryKey: String?
    let totalSavedCount: Int
    let displayedMarkers: [SavedMarker]
    let selectedStatLabel: String?
    let stats: [CategoryStat]
    let authoredApprovalStatus: [Int32: Bool]
    let onSelectMarker: (SavedMarker) -> Void

    @State private var dragOffset: CGFloat = 0

    private func rubberBandedHeight(_ proposed: CGFloat, min minH: CGFloat, max maxH: CGFloat) -> CGFloat {
        if proposed < minH {
            let over = minH - proposed
            return minH - (over * 0.22) / (1.0 + over / 140.0)
        } else if proposed > maxH {
            let over = proposed - maxH
            return maxH + (over * 0.22) / (1.0 + over / 140.0)
        }
        return proposed
    }

    private func resolveDetent(
        baseHeight: CGFloat,
        translationY: CGFloat,
        velocityY: CGFloat,
        peekHeight: CGFloat,
        mediumHeight: CGFloat,
        expandedHeight: CGFloat
    ) -> MyMarkersDetent {
        if abs(translationY) < 6 && abs(velocityY) < 60 {
            switch sheetDetent {
            case .peek: return .medium
            case .medium: return .expanded
            case .expanded: return .medium
            }
        }

        let currentHeight = baseHeight - translationY

        if velocityY < -420 {
            if velocityY < -1500 {
                return .expanded
            }
            switch sheetDetent {
            case .peek: return currentHeight > (mediumHeight + expandedHeight) / 2 ? .expanded : .medium
            case .medium, .expanded: return .expanded
            }
        } else if velocityY > 420 {
            if velocityY > 1500 {
                return .peek
            }
            switch sheetDetent {
            case .expanded: return currentHeight < (peekHeight + mediumHeight) / 2 ? .peek : .medium
            case .medium, .peek: return .peek
            }
        }

        let candidates: [(MyMarkersDetent, CGFloat)] = [
            (.peek, peekHeight),
            (.medium, mediumHeight),
            (.expanded, expandedHeight)
        ]
        return candidates.min { abs($0.1 - currentHeight) < abs($1.1 - currentHeight) }?.0 ?? .medium
    }

    var body: some View {
        GeometryReader { geo in
            let safeBottom = geo.safeAreaInsets.bottom
            let fullHeight = geo.size.height + safeBottom
            let dockClearance: CGFloat = 82 + safeBottom

            let peekHeight = max(dockClearance + 78, fullHeight * 0.22)
            let mediumHeight = max(dockClearance + 250, fullHeight * 0.45)
            let expandedHeight = fullHeight * 0.78

            let baseHeight: CGFloat = {
                switch sheetDetent {
                case .peek: return peekHeight
                case .medium: return mediumHeight
                case .expanded: return expandedHeight
                }
            }()

            let currentSheetHeight = rubberBandedHeight(
                baseHeight - dragOffset,
                min: peekHeight,
                max: expandedHeight
            )

            let sheetDrag = DragGesture(minimumDistance: 0, coordinateSpace: .global)
                .onChanged { value in
                    var transaction = Transaction()
                    transaction.disablesAnimations = true
                    withTransaction(transaction) {
                        dragOffset = value.translation.height
                    }
                }
                .onEnded { value in
                    let nextDetent = resolveDetent(
                        baseHeight: baseHeight,
                        translationY: value.translation.height,
                        velocityY: value.velocity.height,
                        peekHeight: peekHeight,
                        mediumHeight: mediumHeight,
                        expandedHeight: expandedHeight
                    )
                    if nextDetent != sheetDetent {
                        let generator = UIImpactFeedbackGenerator(style: .light)
                        generator.impactOccurred(intensity: 0.65)
                    }
                    withAnimation(.interactiveSpring(response: 0.36, dampingFraction: 0.86, blendDuration: 0.15)) {
                        sheetDetent = nextDetent
                        dragOffset = 0
                    }
                }

            VStack(spacing: 0) {
                Spacer(minLength: 0)

                VStack(spacing: 0) {
                    // Draggable Grabber + Header Zone
                    VStack(spacing: 0) {
                        Capsule()
                            .fill(LahmColors.darkGrey.opacity(0.75))
                            .frame(width: 40, height: 4.5)
                            .padding(.top, 10)
                            .padding(.bottom, 8)

                        HStack(alignment: .bottom) {
                            VStack(alignment: .leading, spacing: 2) {
                                BrassKicker(text: "MY FIELD LOG")
                                Text("Saved Markers")
                                    .font(LahmTypography.serifHeading(20, weight: .bold))
                                    .foregroundColor(LahmColors.textPrimary)
                            }
                            Spacer()
                            LahmCardBadge(
                                text: "\(totalSavedCount) saved"
                            )
                        }
                        .padding(.horizontal, 18)
                        .padding(.bottom, 12)
                    }
                    .frame(maxWidth: .infinity)
                    .contentShape(Rectangle())
                    .highPriorityGesture(sheetDrag)

                    Rectangle()
                        .fill(LahmColors.separator)
                        .frame(height: 0.5)

                    SavedMarkerStatsView(
                        displayedMarkers: displayedMarkers,
                        selectedCategoryKey: $selectedCategoryKey,
                        selectedStatLabel: selectedStatLabel,
                        stats: stats,
                        authoredApprovalStatus: authoredApprovalStatus,
                        bottomClearance: dockClearance,
                        onSelectMarker: onSelectMarker
                    )
                }
                .frame(maxWidth: .infinity)
                .frame(height: currentSheetHeight, alignment: .top)
                .background(
                    UnevenRoundedRectangle(
                        topLeadingRadius: 26,
                        bottomLeadingRadius: 0,
                        bottomTrailingRadius: 0,
                        topTrailingRadius: 26,
                        style: .continuous
                    )
                    .fill(LahmColors.lightBackground)
                )
                .overlay(alignment: .top) {
                    UnevenRoundedRectangle(
                        topLeadingRadius: 26,
                        bottomLeadingRadius: 0,
                        bottomTrailingRadius: 0,
                        topTrailingRadius: 26,
                        style: .continuous
                    )
                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                    .allowsHitTesting(false)
                }
                .clipShape(
                    UnevenRoundedRectangle(
                        topLeadingRadius: 26,
                        bottomLeadingRadius: 0,
                        bottomTrailingRadius: 0,
                        topTrailingRadius: 26,
                        style: .continuous
                    )
                )
                .shadow(color: Color.black.opacity(0.18), radius: 18, x: 0, y: -4)
            }
            .frame(width: geo.size.width, height: fullHeight, alignment: .bottom)
            .ignoresSafeArea(edges: .bottom)
        }
    }
}

private struct SavedMarkerStatsView: View {
    let displayedMarkers: [SavedMarker]
    @Binding var selectedCategoryKey: String?
    let selectedStatLabel: String?
    let stats: [CategoryStat]
    let authoredApprovalStatus: [Int32: Bool]
    let bottomClearance: CGFloat
    let onSelectMarker: (SavedMarker) -> Void

    private func toggleFilter(_ stat: CategoryStat) {
        let generator = UIImpactFeedbackGenerator(style: .light)
        generator.impactOccurred(intensity: 0.6)
        withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
            if selectedCategoryKey == stat.key {
                selectedCategoryKey = nil
            } else {
                selectedCategoryKey = stat.key
            }
        }
    }

    var body: some View {
        ScrollView {
            if stats.isEmpty {
                VStack(spacing: 8) {
                    MarkerIconPlaque(type: .official, size: 32)
                        .opacity(0.75)
                    Text("Nothing to see here yet...")
                        .font(LahmTypography.serifRowTitle(16, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)
                        .accessibilityIdentifier(TestIds.shared.MY_MARKERS_EMPTY)
                    Text("Save markers while exploring to track visits and collections.")
                        .font(.system(size: 13))
                        .foregroundColor(LahmColors.textSecondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 28)
                }
                .frame(maxWidth: .infinity)
                .padding(.top, 24)
                .padding(.bottom, bottomClearance)
            } else {
                VStack(alignment: .leading, spacing: 18) {
                    // Passport Ink Stamps Strip (centered when <= 4, horizontally scrollable when > 4)
                    if stats.count <= 4 {
                        HStack(alignment: .top, spacing: 10) {
                            ForEach(stats, id: \.key) { stat in
                                let isSelected = selectedCategoryKey == stat.key
                                let isDimmed = selectedCategoryKey != nil && !isSelected
                                PassportStampMedallion(
                                    type: stat.type,
                                    label: stat.label,
                                    count: Int(stat.markerCount),
                                    isFilled: isSelected,
                                    isDimmed: isDimmed,
                                    diameter: 58
                                ) {
                                    toggleFilter(stat)
                                }
                                .frame(maxWidth: .infinity)
                            }
                        }
                        .padding(.top, 4)
                    } else {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(alignment: .top, spacing: 16) {
                                ForEach(stats, id: \.key) { stat in
                                    let isSelected = selectedCategoryKey == stat.key
                                    let isDimmed = selectedCategoryKey != nil && !isSelected
                                    PassportStampMedallion(
                                        type: stat.type,
                                        label: stat.label,
                                        count: Int(stat.markerCount),
                                        isFilled: isSelected,
                                        isDimmed: isDimmed,
                                        diameter: 58
                                    ) {
                                        toggleFilter(stat)
                                    }
                                    .frame(width: 72)
                                }
                            }
                            .padding(.horizontal, 4)
                            .padding(.top, 4)
                        }
                    }

                    if !displayedMarkers.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                BrassKicker(
                                    text: selectedStatLabel != nil
                                        ? "SAVED LOCATIONS · \(selectedStatLabel!.uppercased())"
                                        : "SAVED LOCATIONS"
                                )
                                Spacer()
                                if selectedCategoryKey != nil {
                                    Button {
                                        withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                                            selectedCategoryKey = nil
                                        }
                                    } label: {
                                        Text("Show All")
                                            .font(.system(size: 12, weight: .semibold))
                                            .foregroundColor(LahmColors.primary)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.horizontal, 2)

                            VStack(spacing: 0) {
                                ForEach(Array(displayedMarkers.enumerated()), id: \.element.id) { index, marker in
                                    Button {
                                        onSelectMarker(marker)
                                    } label: {
                                        HStack(spacing: 12) {
                                            MarkerIconPlaque(type: marker.type, size: 22)

                                            VStack(alignment: .leading, spacing: 2) {
                                                HStack(spacing: 6) {
                                                    Text(marker.name)
                                                        .font(LahmTypography.serifRowTitle(15, weight: .semibold))
                                                        .foregroundColor(LahmColors.textPrimary)
                                                        .multilineTextAlignment(.leading)

                                                    if let isApproved = authoredApprovalStatus[marker.id] {
                                                        Text(isApproved ? "Live" : "Pending")
                                                            .font(.system(size: 10, weight: .bold))
                                                            .foregroundColor(isApproved ? LahmColors.secondaryPin : LahmColors.primary)
                                                            .padding(.horizontal, 6)
                                                            .padding(.vertical, 2)
                                                            .background(
                                                                (isApproved ? LahmColors.secondaryPin : LahmColors.accent).opacity(0.18),
                                                                in: Capsule()
                                                            )
                                                    }
                                                }

                                                let labels = marker.categories.map { $0.displayLabel }.filter { !$0.isEmpty }
                                                if !labels.isEmpty {
                                                    Text(labels.joined(separator: " • "))
                                                        .font(.system(size: 12, weight: .medium))
                                                        .foregroundColor(LahmColors.textSecondary)
                                                        .lineLimit(1)
                                                }
                                            }
                                            .frame(maxWidth: .infinity, alignment: .leading)

                                            Image(systemName: "chevron.right")
                                                .font(.system(size: 11, weight: .semibold))
                                                .foregroundColor(LahmColors.darkGrey)
                                        }
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 12)
                                        .contentShape(Rectangle())
                                    }
                                    .buttonStyle(.plain)

                                    if index < displayedMarkers.count - 1 {
                                        Rectangle()
                                            .fill(LahmColors.separator)
                                            .frame(height: 0.5)
                                            .padding(.leading, 48)
                                            .padding(.trailing, 14)
                                    }
                                }
                            }
                            .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                            )
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 14)
                .padding(.bottom, bottomClearance)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
