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

private let draftsFilterKey = "__DRAFTS__"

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
    @State private var draftToDelete: DraftMarker? = nil

    private var visibleOutcomes: [SubmissionOutcomeDto] {
        appState.submissionOutcomes.filter { outcome in
            !(outcome.isRejected && appState.container.savedMarkersRepository.findAuthoredMarker(markerId: outcome.originalMarkerId) != nil)
        }
    }

    private var stats: [CategoryStat] {
        var list = SavedMarkerStatsCalculator.shared.computeStats(savedMarkers: appState.savedMarkers)
        let outcomeCount = visibleOutcomes.count
        if outcomeCount > 0 {
            if let idx = list.firstIndex(where: { $0.type == SavedMarkerCategory.companion.TYPE_AUTHORED }) {
                let existing = list[idx]
                list[idx] = CategoryStat(
                    key: existing.key,
                    type: existing.type,
                    label: existing.label,
                    markerCount: existing.markerCount + Int32(outcomeCount),
                    isCustom: false
                )
            } else {
                list.append(
                    CategoryStat(
                        key: SavedMarkerCategory.companion.TYPE_AUTHORED,
                        type: SavedMarkerCategory.companion.TYPE_AUTHORED,
                        label: SavedMarkerCategory.companion.TYPE_AUTHORED,
                        markerCount: Int32(outcomeCount),
                        isCustom: false
                    )
                )
            }
        }
        if !appState.draftMarkers.isEmpty {
            let draftsStat = CategoryStat(
                key: draftsFilterKey,
                type: SavedCategoryIcon.draftsCategoryType,
                label: "Drafts",
                markerCount: Int32(appState.draftMarkers.count),
                isCustom: false
            )
            list.insert(draftsStat, at: 0)
        }
        return list
    }

    private var displayedOutcomes: [SubmissionOutcomeDto] {
        if selectedCategoryKey == nil || selectedCategoryKey == SavedMarkerCategory.companion.TYPE_AUTHORED {
            return visibleOutcomes
        }
        return []
    }

    private var isDraftsOnlyFilter: Bool {
        selectedCategoryKey == draftsFilterKey
    }

    private var selectedStat: CategoryStat? {
        guard let key = selectedCategoryKey else { return nil }
        return stats.first { $0.key == key }
    }

    private var displayedMarkers: [SavedMarker] {
        if isDraftsOnlyFilter { return [] }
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

    private var displayedDrafts: [DraftMarker] {
        if selectedCategoryKey == nil || isDraftsOnlyFilter {
            return appState.draftMarkers
        }
        return []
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
                ForEach(displayedDrafts.filter { $0.hasLocation }, id: \.id) { draft in
                    if let lat = draft.latitude?.doubleValue, let lng = draft.longitude?.doubleValue {
                        Annotation(
                            draft.displayTitle,
                            coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                            anchor: .bottom
                        ) {
                            DraftMapPin()
                                .onTapGesture {
                                    appState.resumeDraft(draft)
                                }
                                .accessibilityLabel("Draft: \(draft.displayTitle)")
                                .accessibilityAddTraits(.isButton)
                        }
                        .annotationTitles(.hidden)
                    }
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
                totalDraftCount: appState.draftMarkers.count,
                displayedMarkers: displayedMarkers,
                displayedDrafts: displayedDrafts,
                displayedOutcomes: displayedOutcomes,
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
                },
                onResumeDraft: { draft in
                    appState.resumeDraft(draft)
                },
                onDeleteDraft: { draft in
                    draftToDelete = draft
                },
                onOpenTargetMarker: { targetId in
                    appState.openMarkerInExplore(markerId: targetId)
                },
                onDismissOutcome: { outcome in
                    Task { await appState.dismissSubmissionOutcome(id: outcome.id) }
                }
            )
        }
        .onChange(of: appState.savedMarkers.count) { _, _ in
            if let key = selectedCategoryKey, !stats.contains(where: { $0.key == key }) {
                selectedCategoryKey = nil
            }
        }
        .onChange(of: appState.draftMarkers.count) { _, _ in
            if let key = selectedCategoryKey, !stats.contains(where: { $0.key == key }) {
                selectedCategoryKey = nil
            }
        }
        .onChange(of: appState.submissionOutcomes.count) { _, _ in
            if let key = selectedCategoryKey, !stats.contains(where: { $0.key == key }) {
                selectedCategoryKey = nil
            }
        }
        .onChange(of: appState.openMyMarkersDraftsTrigger) { _, newValue in
            guard newValue > 0, !appState.draftMarkers.isEmpty else { return }
            selectedCategoryKey = draftsFilterKey
            sheetDetent = .expanded
        }
        .onChange(of: appState.openMyMarkersAuthoredTrigger) { _, newValue in
            guard newValue > 0 else { return }
            selectedCategoryKey = SavedMarkerCategory.companion.TYPE_AUTHORED
            sheetDetent = .expanded
            Task { await appState.syncAuthoredMarkers() }
        }
        .task(id: appState.selectedTab) {
            if appState.selectedTab == .myMarkers && appState.authSession.isSignedIn {
                await appState.syncAuthoredMarkers()
            }
        }
        .alert(
            "Delete Draft?",
            isPresented: Binding(
                get: { draftToDelete != nil },
                set: { if !$0 { draftToDelete = nil } }
            ),
            presenting: draftToDelete
        ) { draft in
            Button("Cancel", role: .cancel) {
                draftToDelete = nil
            }
            Button("Delete", role: .destructive) {
                appState.deleteDraft(id: draft.id, deleteRemoteUploads: true)
                draftToDelete = nil
                appState.showToast("Draft deleted")
            }
        } message: { draft in
            Text("Delete \"\(draft.displayTitle)\"? Any unsent photos stored with this draft will be removed.")
        }
        .fullScreenCover(item: $editingMarker) { item in
            SavedMarkerModal(marker: item.marker) {
                editingMarker = nil
            }
            .environmentObject(appState)
        }
    }
}

private struct DraftMapPin: View {
    private let accent = SavedCategoryIcon.inkColor(forCategoryType: SavedCategoryIcon.draftsCategoryType)

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Circle()
                    .fill(accent)
                    .frame(width: 30, height: 30)
                    .overlay(
                        Circle().strokeBorder(LahmColors.lightBackground, lineWidth: 2)
                    )
                    .shadow(color: Color.black.opacity(0.28), radius: 3, y: 2)
                Image(systemName: "square.and.pencil")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(LahmColors.lightText)
            }
            TrianglePointer()
                .fill(accent)
                .frame(width: 10, height: 6)
                .offset(y: -1)
        }
    }
}

private struct TrianglePointer: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.midX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

private struct MyMarkersBottomOverlay: View {
    @Binding var sheetDetent: MyMarkersDetent
    @Binding var selectedCategoryKey: String?
    let totalSavedCount: Int
    let totalDraftCount: Int
    let displayedMarkers: [SavedMarker]
    let displayedDrafts: [DraftMarker]
    let displayedOutcomes: [SubmissionOutcomeDto]
    let selectedStatLabel: String?
    let stats: [CategoryStat]
    let authoredApprovalStatus: [Int32: Bool]
    let onSelectMarker: (SavedMarker) -> Void
    let onResumeDraft: (DraftMarker) -> Void
    let onDeleteDraft: (DraftMarker) -> Void
    let onOpenTargetMarker: (Int32) -> Void
    let onDismissOutcome: (SubmissionOutcomeDto) -> Void

    private var headerBadgeText: String {
        if totalDraftCount > 0 && totalSavedCount > 0 {
            return "\(totalDraftCount) \(totalDraftCount == 1 ? "draft" : "drafts") · \(totalSavedCount) saved"
        } else if totalDraftCount > 0 {
            return "\(totalDraftCount) \(totalDraftCount == 1 ? "draft" : "drafts")"
        } else {
            return "\(totalSavedCount) saved"
        }
    }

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
            let mediumHeight = max(dockClearance + 330, fullHeight * 0.50)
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
                                text: headerBadgeText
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
                        displayedDrafts: displayedDrafts,
                        displayedOutcomes: displayedOutcomes,
                        selectedCategoryKey: $selectedCategoryKey,
                        selectedStatLabel: selectedStatLabel,
                        stats: stats,
                        authoredApprovalStatus: authoredApprovalStatus,
                        bottomClearance: dockClearance,
                        onSelectMarker: onSelectMarker,
                        onResumeDraft: onResumeDraft,
                        onDeleteDraft: onDeleteDraft,
                        onOpenTargetMarker: onOpenTargetMarker,
                        onDismissOutcome: onDismissOutcome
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
    @EnvironmentObject private var appState: AppState
    let displayedMarkers: [SavedMarker]
    let displayedDrafts: [DraftMarker]
    let displayedOutcomes: [SubmissionOutcomeDto]
    @Binding var selectedCategoryKey: String?
    let selectedStatLabel: String?
    let stats: [CategoryStat]
    let authoredApprovalStatus: [Int32: Bool]
    let bottomClearance: CGFloat
    let onSelectMarker: (SavedMarker) -> Void
    let onResumeDraft: (DraftMarker) -> Void
    let onDeleteDraft: (DraftMarker) -> Void
    let onOpenTargetMarker: (Int32) -> Void
    let onDismissOutcome: (SubmissionOutcomeDto) -> Void

    private static let draftTimestampFormatter: RelativeDateTimeFormatter = {
        let formatter = RelativeDateTimeFormatter()
        formatter.unitsStyle = .abbreviated
        return formatter
    }()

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

    private func formattedDraftMeta(_ draft: DraftMarker) -> String {
        var parts: [String] = []
        let photoCount = draft.photos.count
        if photoCount > 0 {
            parts.append(photoCount == 1 ? "1 photo" : "\(photoCount) photos")
        }
        if !draft.hasLocation {
            parts.append("No location")
        }
        if draft.updatedAtEpochMs > 0 {
            let date = Date(timeIntervalSince1970: Double(draft.updatedAtEpochMs) / 1000.0)
            parts.append("Saved \(Self.draftTimestampFormatter.localizedString(for: date, relativeTo: Date()))")
        }
        return parts.joined(separator: " • ")
    }

    var body: some View {
        ScrollView {
            if stats.isEmpty && displayedDrafts.isEmpty && displayedOutcomes.isEmpty {
                VStack(spacing: 8) {
                    MarkerIconPlaque(type: .official, size: 32)
                        .opacity(0.75)
                    Text("Nothing to see here yet...")
                        .font(LahmTypography.serifRowTitle(16, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)
                        .accessibilityIdentifier(TestIds.shared.MY_MARKERS_EMPTY)
                    Text("Save markers while exploring, or save a draft when you're offline.")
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
                                .accessibilityIdentifier(
                                    stat.key == draftsFilterKey ? TestIds.shared.SAVED_CATEGORY_DRAFTS : stat.key
                                )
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
                                    .accessibilityIdentifier(
                                        stat.key == draftsFilterKey ? TestIds.shared.SAVED_CATEGORY_DRAFTS : stat.key
                                    )
                                    .frame(width: 72)
                                }
                            }
                            .padding(.horizontal, 4)
                            .padding(.top, 4)
                        }
                    }

                    // Prominent Unsent Drafts section
                    if !displayedDrafts.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                BrassKicker(text: "UNSENT DRAFTS")
                                Spacer()
                                if selectedCategoryKey == draftsFilterKey && stats.count > 1 {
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

                            VStack(spacing: 10) {
                                ForEach(displayedDrafts, id: \.id) { draft in
                                    DraftMarkerRowCard(
                                        draft: draft,
                                        subtitle: formattedDraftMeta(draft),
                                        onResume: { onResumeDraft(draft) },
                                        onDelete: { onDeleteDraft(draft) }
                                    )
                                }
                            }
                        }
                    }

                    // Submission outcomes (Merged / Removed) inside Authored lifecycle
                    if !displayedOutcomes.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                BrassKicker(text: "SUBMISSION UPDATES")
                                Spacer()
                                if selectedCategoryKey == SavedMarkerCategory.companion.TYPE_AUTHORED && displayedMarkers.isEmpty {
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

                            VStack(spacing: 10) {
                                ForEach(displayedOutcomes, id: \.id) { outcome in
                                    SubmissionOutcomeCard(
                                        outcome: outcome,
                                        onOpenTarget: {
                                            if let targetId = outcome.targetMarkerId?.int32Value {
                                                onOpenTargetMarker(targetId)
                                            }
                                        },
                                        onDismiss: {
                                            onDismissOutcome(outcome)
                                        }
                                    )
                                }
                            }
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
                                    let authored = appState.container.savedMarkersRepository.findAuthoredMarker(markerId: marker.id)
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
                                                        let isRejected = authored?.isRejected == true
                                                        Text(isRejected ? "Needs Changes" : isApproved ? "Live" : "Pending")
                                                            .font(.system(size: 10, weight: .bold))
                                                            .foregroundColor(isRejected ? LahmColors.alert : isApproved ? LahmColors.secondaryPin : LahmColors.primary)
                                                            .padding(.horizontal, 6)
                                                            .padding(.vertical, 2)
                                                            .background(
                                                                (isRejected ? LahmColors.alert : isApproved ? LahmColors.secondaryPin : LahmColors.accent).opacity(0.18),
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

                                    if appState.authSession.isSignedIn, let authored, authored.isRejected {
                                        HStack(alignment: .center, spacing: 10) {
                                            if let note = authored.activeRejectionReason {
                                                Text(note)
                                                    .font(.system(size: 12.5))
                                                    .foregroundColor(LahmColors.textSecondary)
                                                    .fixedSize(horizontal: false, vertical: true)
                                                    .frame(maxWidth: .infinity, alignment: .leading)
                                            } else {
                                                Spacer(minLength: 0)
                                            }
                                            Button {
                                                appState.pendingResubmission = authored
                                                appState.selectedTab = .explore
                                            } label: {
                                                Text("Edit & Resubmit")
                                                    .font(.system(size: 12.5, weight: .semibold))
                                                    .foregroundColor(LahmColors.onPrimary)
                                                    .padding(.horizontal, 12)
                                                    .padding(.vertical, 7)
                                                    .background(LahmColors.primary, in: Capsule())
                                                    .contentShape(Capsule())
                                            }
                                            .buttonStyle(.plain)
                                            .accessibilityIdentifier(TestIds.shared.MY_MARKERS_EDIT_RESUBMIT_BUTTON)
                                        }
                                        .padding(.horizontal, 14)
                                        .padding(.bottom, 10)
                                    }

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

private struct DraftMarkerRowCard: View {
    let draft: DraftMarker
    let subtitle: String
    let onResume: () -> Void
    let onDelete: () -> Void

    private var thumbnail: UIImage? {
        guard let first = draft.photos.first else { return nil }
        return DraftPhotoStore.shared.loadThumbnail(fileName: first.localFileName, maxPixelSize: 144)
    }

    private let accent = SavedCategoryIcon.inkColor(forCategoryType: SavedCategoryIcon.draftsCategoryType)

    var body: some View {
        HStack(spacing: 12) {
            if let image = thumbnail {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
                    .frame(width: 48, height: 48)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(LahmColors.separator, lineWidth: 1)
                    )
            } else {
                ZStack {
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(accent.opacity(0.14))
                    Image(systemName: "square.and.pencil")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundColor(accent)
                }
                .frame(width: 48, height: 48)
            }

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(draft.displayTitle)
                        .font(LahmTypography.serifRowTitle(15, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)
                        .lineLimit(1)

                    Text("Draft")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(accent)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(accent.opacity(0.16), in: Capsule())
                }

                if !subtitle.isEmpty {
                    Text(subtitle)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(LahmColors.textSecondary)
                        .lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            Button(action: onResume) {
                Text("Resume")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundColor(LahmColors.onPrimary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(LahmColors.primary, in: Capsule())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier(TestIds.shared.DRAFT_CARD_RESUME_BUTTON)

            Button(action: onDelete) {
                Image(systemName: "trash")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundColor(LahmColors.alert)
                    .frame(width: 32, height: 32)
                    .background(LahmColors.alert.opacity(0.10), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Delete draft")
            .accessibilityIdentifier(TestIds.shared.DRAFT_CARD_DELETE_BUTTON)
        }
        .padding(12)
        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(accent.opacity(0.45), lineWidth: 1.2)
        )
        .contentShape(Rectangle())
        .onTapGesture(perform: onResume)
    }
}

private struct SubmissionOutcomeCard: View {
    let outcome: SubmissionOutcomeDto
    let onOpenTarget: () -> Void
    let onDismiss: () -> Void

    private var accent: Color {
        if outcome.isPhotoApproved {
            return LahmColors.secondaryPin
        } else if outcome.isPhotoRejected {
            return LahmColors.alert
        } else if outcome.isMerged {
            return LahmColors.primary
        } else {
            return LahmColors.alert
        }
    }

    private var iconName: String {
        if outcome.isPhotoApproved {
            return "photo.badge.checkmark"
        } else if outcome.isPhotoRejected {
            return "photo.badge.exclamationmark"
        } else if outcome.isMerged {
            return "arrow.triangle.merge"
        } else {
            return "xmark.circle.fill"
        }
    }

    private var badgeTitle: String {
        if outcome.isPhotoApproved {
            return "Photo Live"
        } else if outcome.isPhotoRejected {
            return "Photo Not Added"
        } else if outcome.isRejected {
            return "Needs Changes"
        } else if outcome.isMerged {
            return "Merged"
        } else {
            return "Removed"
        }
    }

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(accent.opacity(0.14))
                Image(systemName: iconName)
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundColor(accent)
            }
            .frame(width: 40, height: 40)

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(outcome.markerName)
                        .font(LahmTypography.serifRowTitle(15, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)
                        .lineLimit(2)

                    Text(badgeTitle)
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(accent)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(accent.opacity(0.16), in: Capsule())
                        .fixedSize(horizontal: true, vertical: false)
                }

                if outcome.isPhotoApproved {
                    Text("Your photo for \(outcome.markerName) is now live")
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    if outcome.targetMarkerId != nil {
                        Button(action: onOpenTarget) {
                            HStack(spacing: 4) {
                                Text("View live marker")
                                    .font(.system(size: 12, weight: .semibold))
                                Image(systemName: "arrow.right")
                                    .font(.system(size: 10.5, weight: .semibold))
                            }
                            .foregroundColor(LahmColors.primary)
                        }
                        .buttonStyle(.plain)
                        .padding(.top, 2)
                    }
                } else if outcome.isPhotoRejected {
                    Text("Your photo for \(outcome.markerName) wasn't added")
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    let note = (outcome.moderatorNote ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    if !note.isEmpty {
                        Text(note)
                            .font(.system(size: 12))
                            .foregroundColor(LahmColors.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 6)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                            )
                            .padding(.top, 2)
                    }
                } else if outcome.isMerged {
                    let targetName = (outcome.targetMarkerName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    Text(targetName.isEmpty ? "Combined into an existing marker." : "Merged into \"\(targetName)\"")
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary)
                    if outcome.targetMarkerId != nil {
                        Button(action: onOpenTarget) {
                            HStack(spacing: 4) {
                                Text("View live marker")
                                    .font(.system(size: 12, weight: .semibold))
                                Image(systemName: "arrow.right")
                                    .font(.system(size: 10.5, weight: .semibold))
                            }
                            .foregroundColor(LahmColors.primary)
                        }
                        .buttonStyle(.plain)
                        .padding(.top, 2)
                    }
                } else {
                    let note = (outcome.moderatorNote ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    Text(note.isEmpty ? (outcome.isRejected ? "Rejected by a moderator." : "Removed by a moderator.") : note)
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(LahmColors.textSecondary)
                    .frame(width: 28, height: 28)
                    .background(LahmColors.lightBackground, in: Circle())
                    .overlay(Circle().strokeBorder(LahmColors.separator, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Dismiss update")
        }
        .padding(12)
        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(accent.opacity(0.35), lineWidth: 1)
        )
    }
}
