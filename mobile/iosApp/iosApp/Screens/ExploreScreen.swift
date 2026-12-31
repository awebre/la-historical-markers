import MapKit
import PhotosUI
import SwiftUI
import Shared

private enum SheetDetent: Equatable {
    case peek
    case medium
    case expanded
}

struct ExploreScreen: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var locationManager: LocationManager

    @State private var cameraPosition: MapCameraPosition = .region(Locations.shared.defaultRegion.mkRegion)
    @State private var currentRegion: RegionDto = Locations.shared.defaultRegion
    @State private var debouncedRegion: RegionDto = Locations.shared.defaultRegion
    @State private var lastRegion: RegionDto = Locations.shared.defaultRegion
    @State private var debouncedUserLocation: UserLocationDto? = nil

    @State private var filters: [MarkerFilterOption] = MarkerTypeHelpers.shared.defaultFilters()
    @State private var showFilterPopover = false
    @State private var isSearching = false
    @State private var preSearchRegion: RegionDto?
    @State private var searchQuery = ""
    @State private var searchResults: [MarkerDto] = []
    @State private var searchTask: Task<Void, Never>?
    @State private var searchLoading = false
    @State private var searchFailed = false
    @State private var searchSheetHeight: CGFloat = 0

    @State private var cachedMarkers: [MarkerDto]? = nil
    @State private var isLoading = false
    @State private var hasError = false

    @State private var selectedMarker: MarkerDto? = nil
    @State private var lastPinTap: ContinuousClock.Instant?
    @State private var isAdding = false
    @State private var resubmittingMarker: MarkerDto?
    @State private var manualPan = UUID()
    @State private var activeDraft: DraftMarker? = nil
    @State private var locationRequest = UUID()
    @State private var submitSessionId = UUID()
    @State private var newMarkerLocation: UserLocationDto? = nil
    @State private var submitSheetCompact = true
    @State private var isManualLocationStep = false
    @State private var showNewMarkerPin = false
    @State private var confirmReplaceMarker: MarkerDto?
    @State private var confirmReplaceDraft: DraftMarker? = nil

    @State private var sheetDetent: SheetDetent = .medium
    @State private var mapScreenSize: CGSize = UIScreen.main.bounds.size
    @State private var mapSafeTop: CGFloat = 59
    @State private var mapSafeBottom: CGFloat = 34

    @State private var regionDebounceTask: Task<Void, Never>? = nil
    @State private var locationDebounceTask: Task<Void, Never>? = nil
    @State private var fetchTask: Task<Void, Never>? = nil
    @State private var suppressManualPinTask: Task<Void, Never>? = nil
    @State private var didInitializeLocation = false
    @State private var cameraNudgeSign: Double = 1
    @State private var isManualPinMoving = false
    @State private var suppressManualPinUpdates = false

    private var selectedFilterTypes: [MarkerType] {
        filters.filter { $0.isSelected }.map { $0.type }
    }

    private var filteredSearchResults: [MarkerDto] {
        let types = selectedFilterTypes
        return searchResults.filter { types.contains($0.type) }
    }

    private var displayedMarkers: [MarkerDto]? {
        guard isSearching else { return cachedMarkers }
        var markers = filteredSearchResults
        if let selectedMarker, !markers.contains(where: { $0.id == selectedMarker.id }) {
            markers.append(selectedMarker)
        }
        return markers
    }

    private var isDetailOrSubmit: Bool {
        isAdding || selectedMarker != nil
    }

    private var hasActiveCustomFilter: Bool {
        filters.contains { !$0.isSelected }
    }

    private var visiblePinAnchorPoint: CGPoint {
        let screenW = max(1, mapScreenSize.width)
        let screenH = max(1, mapScreenSize.height)
        let sheetH = estimatedSheetHeight(
            isAddingMode: isAdding,
            isCompactSubmit: submitSheetCompact,
            isDetailMode: isAdding || selectedMarker != nil,
            detent: sheetDetent
        )
        let visibleTop = mapSafeTop + 6
        let visibleBottom = max(visibleTop + 56, screenH - sheetH)
        let targetAnchorY = (visibleTop + visibleBottom) / 2.0 + 18.0
        return CGPoint(x: screenW / 2.0, y: targetAnchorY)
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            // Full-bleed edge-to-edge Map (isolated from sheet drag state so 120Hz drags never re-diff pins)
            MapReader { proxy in
                ZStack {
                    Map(position: $cameraPosition) {
                        UserAnnotation()

                        if !isAdding, let markers = displayedMarkers {
                            ForEach(markers, id: \.id) { marker in
                                Annotation(marker.name, coordinate: marker.coordinate, anchor: .bottom) {
                                    PlaqueMapPin(
                                        type: marker.type,
                                        isSelected: selectedMarker?.id == marker.id
                                    )
                                    .onTapGesture {
                                        lastPinTap = .now
                                        selectMarkerAndNavigate(marker)
                                    }
                                    .accessibilityLabel(marker.name)
                                    .accessibilityAddTraits(.isButton)
                                }
                                .annotationTitles(.hidden)
                            }
                        }

                        if isAdding, showNewMarkerPin, !isManualLocationStep, let loc = newMarkerLocation {
                            Annotation("New Marker", coordinate: loc.coordinate, anchor: .bottom) {
                                PlaqueMapPin(type: .official, isSelected: true)
                            }
                            .annotationTitles(.hidden)
                        }
                    }
                    .mapStyle(.standard(elevation: .realistic))
                    .simultaneousGesture(
                        // Let MapKit handle double-tap zoom without closing the card.
                        SpatialTapGesture(count: 2).exclusively(before: SpatialTapGesture())
                            .onEnded { tap in
                                guard case .second = tap, !isAdding, let id = selectedMarker?.id else { return }
                                // Annotation and map callbacks can arrive in either order.
                                DispatchQueue.main.async {
                                    guard selectedMarker?.id == id, !isAdding else { return }
                                    if let lastPinTap, lastPinTap.duration(to: .now) < .milliseconds(500) { return }
                                    dismissMarker()
                                }
                            }
                    )
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .accessibilityIdentifier(TestIds.shared.EXPLORE_MAP)
                    .onMapCameraChange(frequency: .continuous) { _ in
                        guard isAdding && isManualLocationStep && cameraPosition.positionedByUser else { return }
                        if !isManualPinMoving {
                            locationManager.cancelOneShotLocation()
                            manualPan = UUID()
                            isManualPinMoving = true
                            dismissActiveKeyboard()
                        }
                        if let coord = proxy.convert(visiblePinAnchorPoint, from: .named("exploreMapSpace")) {
                            newMarkerLocation = UserLocationDto(
                                latitude: coord.latitude,
                                longitude: coord.longitude
                            )
                        }
                    }
                    .onMapCameraChange(frequency: .onEnd) { context in
                        let newRegion = RegionDto.from(context.region)
                        currentRegion = newRegion
                        if !isSearching && selectedMarker == nil { scheduleRegionDebounce(newRegion) }

                        if isAdding && isManualLocationStep && (isManualPinMoving || !suppressManualPinUpdates) {
                            if isManualPinMoving {
                                isManualPinMoving = false
                                UIImpactFeedbackGenerator(style: .light).impactOccurred()
                            }
                            if let coord = proxy.convert(visiblePinAnchorPoint, from: .named("exploreMapSpace")) {
                                newMarkerLocation = UserLocationDto(
                                    latitude: coord.latitude,
                                    longitude: coord.longitude
                                )
                            }
                        }
                    }

                    if isAdding && isManualLocationStep {
                        CenteredTargetMapPin(type: .official, isMoving: isManualPinMoving)
                            .position(visiblePinAnchorPoint)
                    }
                }
                .coordinateSpace(name: "exploreMapSpace")
                .ignoresSafeArea()
            }

            // Isolated draggable bottom overlay (Floating Search & Filter + Field Guide Sheet)
            ExploreBottomOverlay(
                sheetDetent: $sheetDetent,
                filters: $filters,
                showFilterPopover: $showFilterPopover,
                isDetailOrSubmit: isDetailOrSubmit,
                isAdding: isAdding,
                submitSheetCompact: isAdding && submitSheetCompact,
                requestLocation: { locationRequest = UUID() },
                hasActiveCustomFilter: hasActiveCustomFilter,
                isSearching: isSearching,
                searchQuery: $searchQuery,
                onDismissMarker: dismissMarker,
                onOpenSearch: beginSearch,
                onCancelSearch: endSearch,
                onSearchHeightChange: { height in
                    searchSheetHeight = height
                    fitSearchResults()
                }
            ) { dockClearance, dragGesture, keyboardHeight in
                if isAdding {
                    SubmitMarkerView(
                        location: $newMarkerLocation,
                        locationRequest: locationRequest,
                        initialDraft: activeDraft,
                        resubmittingMarker: resubmittingMarker,
                        manualPan: manualPan,
                        bottomClearance: dockClearance,
                        keyboardHeight: keyboardHeight,
                        headerDragGesture: dragGesture,
                        onCancel: {
                            dismissActiveKeyboard()
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                isAdding = false
                                resubmittingMarker = nil
                                activeDraft = nil
                                submitSheetCompact = true
                                isManualLocationStep = false
                                showNewMarkerPin = false
                                sheetDetent = .medium
                            }
                            newMarkerLocation = nil
                            navigateToLocation(nil, saveLastRegion: false)
                        },
                        onDraftSaved: { savedDraft in
                            dismissActiveKeyboard()
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                isAdding = false
                                resubmittingMarker = nil
                                activeDraft = nil
                                submitSheetCompact = true
                                isManualLocationStep = false
                                showNewMarkerPin = false
                                sheetDetent = .medium
                            }
                            newMarkerLocation = nil
                            navigateToLocation(nil, saveLastRegion: false)
                            appState.showToast("Draft saved: \(savedDraft.displayTitle)", durationSeconds: 3.0)
                        },
                        onResumeExistingDraft: { draft in
                            resumeDraftSubmission(draft)
                        },
                        onOpenDraftsList: {
                            dismissActiveKeyboard()
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                isAdding = false
                                resubmittingMarker = nil
                                activeDraft = nil
                                submitSheetCompact = true
                                isManualLocationStep = false
                                showNewMarkerPin = false
                                sheetDetent = .medium
                            }
                            newMarkerLocation = nil
                            appState.openDraftsInMyMarkers()
                        },
                        onSuccess: { submittedName in
                            let wasResubmission = resubmittingMarker != nil
                            dismissActiveKeyboard()
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                isAdding = false
                                resubmittingMarker = nil
                                activeDraft = nil
                                submitSheetCompact = true
                                isManualLocationStep = false
                                showNewMarkerPin = false
                                sheetDetent = .medium
                            }
                            newMarkerLocation = nil
                            navigateToLocation(nil, saveLastRegion: false)
                            appState.showToast(wasResubmission ? "Resubmitted for review!" : "We received your submission of \(submittedName)", durationSeconds: 3.0)
                            fetchMarkers()
                        },
                        onStepPresentationChange: { isCompact, isManual, showPin, focusZoomDelta in
                            let compactChanged = submitSheetCompact != isCompact
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                submitSheetCompact = isCompact
                                isManualLocationStep = isManual
                                showNewMarkerPin = showPin
                                if compactChanged {
                                    sheetDetent = .medium
                                }
                            }
                            if showPin, let loc = newMarkerLocation {
                                if compactChanged || focusZoomDelta != nil {
                                    navigateToLocation(
                                        loc,
                                        zoomDelta: focusZoomDelta ?? Locations.shared.MARKER_ZOOM_DELTA,
                                        compactOverride: isCompact,
                                        detentOverride: compactChanged ? .medium : sheetDetent,
                                        saveLastRegion: false
                                    )
                                }
                            } else if !showPin, let userLoc = locationManager.currentLocation {
                                navigateToLocation(
                                    userLoc,
                                    zoomDelta: focusZoomDelta ?? Locations.shared.USER_ZOOM_DELTA,
                                    compactOverride: isCompact,
                                    detentOverride: compactChanged ? .medium : sheetDetent,
                                    saveLastRegion: false
                                )
                            }
                        },
                        onFocusLocation: { loc, zoomDelta in
                            navigateToLocation(
                                loc,
                                zoomDelta: zoomDelta,
                                compactOverride: submitSheetCompact,
                                saveLastRegion: false
                            )
                        }
                    )
                    .id(submitSessionId)
                } else if let marker = selectedMarker {
                    ViewMarkerCard(
                        marker: marker,
                        bottomClearance: dockClearance,
                        headerDragGesture: dragGesture,
                        onMarkerUpdated: { updated in
                            let merged = MarkerDto(
                                id: updated.id,
                                name: updated.name,
                                description: updated.description_,
                                latitude: updated.latitude,
                                longitude: updated.longitude,
                                imageFileName: updated.imageFileName,
                                isApproved: updated.isApproved,
                                createdTimestamp: updated.createdTimestamp,
                                distance: marker.distance,
                                type: updated.type,
                                hasSubmitter: updated.hasSubmitter,
                                submittedByDisplayName: updated.submittedByDisplayName,
                                photos: updated.photos
                            )
                            selectedMarker = merged
                            if let index = searchResults.firstIndex(where: { $0.id == updated.id }) {
                                searchResults[index] = merged
                            }
                            if let idx = cachedMarkers?.firstIndex(where: { $0.id == updated.id }) {
                                cachedMarkers?[idx] = merged
                            }
                        },
                        onClose: dismissMarker
                    )
                    .id(marker.id)
                } else {
                    MarkersCard(
                        markers: displayedMarkers,
                        isLoading: isSearching ? searchLoading : isLoading,
                        hasError: isSearching ? searchFailed : hasError,
                        isSearching: isSearching,
                        isBlankSearch: isSearching && searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                        showDistance: !isSearching || locationManager.currentLocation != nil,
                        bottomClearance: dockClearance,
                        headerDragGesture: dragGesture,
                        onRetry: { isSearching ? performSearch() : fetchMarkers() },
                        onSelectMarker: { marker in
                            selectMarkerAndNavigate(marker)
                        }
                    )
                }
            }

            // Top-right Floating Recenter Location Orb (placed above overlay so touches are never occluded)
            VStack {
                HStack {
                    Spacer()
                    Button {
                        recenterOnUserLocation()
                    } label: {
                        Image(systemName: "location.fill")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(LahmColors.primary)
                            .frame(width: 40, height: 40)
                            .lahmGlassCircle(interactive: true)
                            .contentShape(Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Recenter Map")
                }
                .padding(.top, 8)
                .padding(.trailing, 14)

                Spacer()
            }
            .opacity(isAdding ? 0 : 1)
            .allowsHitTesting(!isAdding)
            .accessibilityHidden(isAdding)
        }
        .background(
            GeometryReader { geo in
                Color.clear
                    .onAppear {
                        let screenH = geo.size.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom
                        mapScreenSize = CGSize(width: geo.size.width, height: screenH)
                        mapSafeTop = geo.safeAreaInsets.top
                        mapSafeBottom = geo.safeAreaInsets.bottom
                    }
                    .onChange(of: geo.size) { _, newSize in
                        let screenH = newSize.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom
                        mapScreenSize = CGSize(width: newSize.width, height: screenH)
                        mapSafeTop = geo.safeAreaInsets.top
                        mapSafeBottom = geo.safeAreaInsets.bottom
                    }
            }
        )
        .onAppear {
            syncContextualOrb()

            if !didInitializeLocation {
                didInitializeLocation = true
                locationManager.requestOneShotLocation { loc in
                    guard !isAdding, !isSearching, selectedMarker == nil else { return }
                    let target = RegionDto(
                        latitude: loc.latitude,
                        longitude: loc.longitude,
                        latitudeDelta: Locations.shared.USER_ZOOM_DELTA,
                        longitudeDelta: Locations.shared.USER_ZOOM_DELTA
                    )
                    currentRegion = target
                    debouncedRegion = target
                    navigateToLocation(
                        loc,
                        zoomDelta: Locations.shared.USER_ZOOM_DELTA,
                        saveLastRegion: false
                    )
                    fetchMarkers()
                }
                locationManager.startWatchingLocation()
                fetchMarkers()
            }
        }
        .onChange(of: appState.addMarkerTrigger) { _, newValue in
            guard newValue > 0 else { return }
            startAddMarker()
        }
        .onChange(of: appState.pendingResubmission?.id, initial: true) { _, _ in
            guard let marker = appState.pendingResubmission else { return }
            appState.pendingResubmission = nil
            if isAdding {
                confirmReplaceMarker = marker
            } else {
                startResubmission(marker)
            }
        }
        .onChange(of: appState.pendingResumeDraft?.id) { _, _ in
            consumePendingResumeDraftIfNeeded()
        }
        .onChange(of: appState.deletedDraftNonce) { _, _ in
            if isAdding, let activeId = activeDraft?.id, activeId == appState.lastDeletedDraftId {
                dismissActiveKeyboard()
                withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                    isAdding = false
                    resubmittingMarker = nil
                    activeDraft = nil
                    submitSheetCompact = true
                    isManualLocationStep = false
                    showNewMarkerPin = false
                    sheetDetent = .medium
                }
                newMarkerLocation = nil
            }
        }
        .onChange(of: appState.pendingOpenMarkerId) { _, _ in
            consumePendingOpenMarkerIfNeeded()
        }
        .alert(
            "Replace Current Submission?",
            isPresented: Binding(
                get: { confirmReplaceDraft != nil || confirmReplaceMarker != nil },
                set: { if !$0 { confirmReplaceDraft = nil; confirmReplaceMarker = nil } }
            )
        ) {
            Button("Replace", role: .destructive) {
                if let marker = confirmReplaceMarker {
                    confirmReplaceMarker = nil
                    startResubmission(marker)
                } else if let draft = confirmReplaceDraft {
                    confirmReplaceDraft = nil
                    resumeDraftSubmission(draft)
                }
            }
            Button("Keep Current", role: .cancel) {
                confirmReplaceMarker = nil
                confirmReplaceDraft = nil
            }
        } message: {
            Text("You have an active submission open. Resuming \"\(confirmReplaceMarker?.name ?? confirmReplaceDraft?.displayTitle ?? "this draft")\" will discard your unsaved changes.")
        }
        .onAppear {
            consumePendingResumeDraftIfNeeded()
            consumePendingOpenMarkerIfNeeded()
        }
        .onChange(of: locationManager.currentLocation) { _, newLoc in
            scheduleLocationDebounce(newLoc)
        }
        .onChange(of: filters) { _, _ in
            if isSearching {
                fitSearchResults()
            } else {
                fetchMarkers()
            }
        }
        .onChange(of: searchQuery) { _, _ in
            if isSearching { performSearch() }
        }
        .onChange(of: isSearching) { _, _ in
            syncContextualOrb()
        }
        .onChange(of: isAdding) { _, _ in
            syncContextualOrb()
        }
        .onChange(of: selectedMarker?.id) { _, _ in
            syncContextualOrb()
        }
        .onChange(of: sheetDetent) { _, newDetent in
            if isAdding, showNewMarkerPin, let loc = newMarkerLocation {
                navigateToLocation(
                    loc,
                    zoomDelta: Locations.shared.MARKER_ZOOM_DELTA,
                    compactOverride: submitSheetCompact,
                    detentOverride: newDetent,
                    saveLastRegion: false
                )
            } else if let marker = selectedMarker {
                navigateToLocation(
                    UserLocationDto(latitude: marker.latitude, longitude: marker.longitude),
                    zoomDelta: Locations.shared.MARKER_ZOOM_DELTA,
                    detentOverride: newDetent,
                    saveLastRegion: false
                )
            }
        }
    }

    private func beginSearch() {
        preSearchRegion = currentRegion
        regionDebounceTask?.cancel()
        fetchTask?.cancel()
        withAnimation(.easeOut(duration: 0.25)) {
            showFilterPopover = false
            sheetDetent = .medium
            isSearching = true
        }
    }

    private func endSearch() {
        dismissActiveKeyboard()
        searchTask?.cancel()
        let restored = preSearchRegion ?? currentRegion
        preSearchRegion = nil
        withAnimation(.easeOut(duration: 0.25)) {
            isSearching = false
            showFilterPopover = false
            sheetDetent = .medium
            searchQuery = ""
            searchResults = []
            searchLoading = false
            searchFailed = false
        }
        currentRegion = restored
        debouncedRegion = restored
        applyCameraRegion(restored.mkRegion)
        fetchMarkers()
    }

    private func performSearch() {
        searchTask?.cancel()
        let query = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        searchResults = []
        searchFailed = false
        searchLoading = !query.isEmpty
        fitSearchResults()
        guard !query.isEmpty else { return }

        let origin = preSearchRegion ?? currentRegion
        searchTask = Task { @MainActor in
            do {
                try await Task.sleep(for: .milliseconds(250))
                let results = try await appState.container.api.searchMarkers(
                    search: query,
                    userLocation: locationManager.currentLocation ?? UserLocationDto(
                        latitude: origin.latitude, longitude: origin.longitude
                    )
                )
                try Task.checkCancellation()
                searchResults = results
                fitSearchResults()
            } catch {
                guard !Task.isCancelled else { return }
                searchFailed = true
            }
            searchLoading = false
        }
    }

    private func fitSearchResults() {
        guard isSearching, !isDetailOrSubmit, searchSheetHeight > 0 else { return }
        let markers = filteredSearchResults
        var center = Locations.shared.center.coordinate
        var latitudeSpan = 4.2
        var longitudeSpan = 4.8
        if let first = markers.first {
            var south = first.latitude, north = south
            var west = first.longitude, east = west
            for marker in markers.dropFirst() {
                south = min(south, marker.latitude)
                north = max(north, marker.latitude)
                west = min(west, marker.longitude)
                east = max(east, marker.longitude)
            }
            center = CLLocationCoordinate2D(latitude: (north + south) / 2, longitude: (east + west) / 2)
            let single = Locations.shared.USER_ZOOM_DELTA
            latitudeSpan = markers.count == 1 ? single : min(5.5, max(0.02, (north - south) * 1.4))
            longitudeSpan = markers.count == 1 ? single : min(5.5, max(0.02, (east - west) * 1.4))
        }

        // Fit the padded bounds in the exposed band, then extend that rect to the full map.
        // Map points keep the vertical offset accurate even at statewide zoom.
        let top = mapSafeTop + 48
        let bottom = mapScreenSize.height - searchSheetHeight - 64
        let width = max(1, mapScreenSize.width)
        let height = max(1, mapScreenSize.height)
        let point = MKMapPoint(center)
        let pointsPerDegree = MKMapRect.world.width / 360
        let scale = max(
            longitudeSpan * pointsPerDegree / max(1, width - 44),
            latitudeSpan * pointsPerDegree / cos(center.latitude * .pi / 180) / max(60, bottom - top)
        )
        let rect = MKMapRect(
            x: point.x - width * scale / 2,
            y: point.y - (top + bottom) * scale / 2,
            width: width * scale,
            height: height * scale
        )
        withAnimation(.easeInOut(duration: 0.35)) {
            cameraPosition = .rect(rect)
        }
    }

    private func syncContextualOrb() {
        if isAdding {
            appState.contextualOrb = .none
        } else if let marker = selectedMarker {
            appState.contextualOrb = .navigate(latitude: marker.latitude, longitude: marker.longitude)
        } else {
            appState.contextualOrb = isSearching ? .none : .addMarker
        }
    }

    private func startAddMarker() {
        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
            showFilterPopover = false
            selectedMarker = nil
            lastRegion = currentRegion
            resubmittingMarker = nil
            activeDraft = nil
            submitSessionId = UUID()
            submitSheetCompact = true
            isManualLocationStep = false
            showNewMarkerPin = false
            isAdding = true
            sheetDetent = .medium
        }
        if let userLoc = locationManager.currentLocation {
            navigateToLocation(
                userLoc,
                zoomDelta: Locations.shared.USER_ZOOM_DELTA,
                compactOverride: true,
                saveLastRegion: false
            )
        }
    }

    private func consumePendingResumeDraftIfNeeded() {
        guard let draft = appState.pendingResumeDraft else { return }
        appState.pendingResumeDraft = nil
        if isAdding && activeDraft?.id != draft.id {
            confirmReplaceDraft = draft
            return
        }
        resumeDraftSubmission(draft)
    }

    private func consumePendingOpenMarkerIfNeeded() {
        guard let markerId = appState.pendingOpenMarkerId else { return }
        appState.pendingOpenMarkerId = nil
        Task {
            if let marker = try? await appState.container.api.getMarkerById(id: markerId) {
                selectMarkerAndNavigate(marker)
            }
        }
    }

    private func startResubmission(_ marker: MarkerDto) {
        openReview(draft: nil, marker: marker, draftLoc: UserLocationDto(latitude: marker.latitude, longitude: marker.longitude))
    }

    private func resumeDraftSubmission(_ draft: DraftMarker) {
        let draftLoc: UserLocationDto? = {
            if let lat = draft.latitude?.doubleValue, let lng = draft.longitude?.doubleValue {
                return UserLocationDto(latitude: lat, longitude: lng)
            }
            return nil
        }()
        openReview(draft: draft, marker: nil, draftLoc: draftLoc)
    }

    private func openReview(draft: DraftMarker?, marker: MarkerDto?, draftLoc: UserLocationDto?) {
        if isSearching { endSearch() }
        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
            showFilterPopover = false
            selectedMarker = nil
            lastRegion = currentRegion
            resubmittingMarker = marker
            activeDraft = draft
            submitSessionId = UUID()
            newMarkerLocation = draftLoc
            submitSheetCompact = false
            isManualLocationStep = false
            showNewMarkerPin = draftLoc != nil
            isAdding = true
            sheetDetent = .medium
        }
        if let draftLoc {
            navigateToLocation(
                draftLoc,
                zoomDelta: Locations.shared.MARKER_ZOOM_DELTA,
                compactOverride: false,
                detentOverride: .medium,
                saveLastRegion: false
            )
        }
    }

    private func recenterOnUserLocation() {
        let applyRecenter: (UserLocationDto) -> Void = { loc in
            if isAdding && isManualLocationStep {
                newMarkerLocation = loc
            }
            navigateToLocation(
                loc,
                zoomDelta: Locations.shared.USER_ZOOM_DELTA,
                saveLastRegion: false
            )
        }
        if let loc = locationManager.currentLocation {
            applyRecenter(loc)
        } else {
            locationManager.requestOneShotLocation { loc in
                applyRecenter(loc)
            }
        }
    }

    private func applyCameraRegion(_ region: MKCoordinateRegion, animated: Bool = true) {
        // Alternate a tiny 1e-6° span nudge so SwiftUI Map(position:) never coalesces
        // a repeated recenter to the same coordinate as a no-op after user panning.
        let nudge = cameraNudgeSign * 1e-6
        cameraNudgeSign *= -1
        let nudged = MKCoordinateRegion(
            center: region.center,
            span: MKCoordinateSpan(
                latitudeDelta: max(0.0002, region.span.latitudeDelta + nudge),
                longitudeDelta: max(0.0002, region.span.longitudeDelta + nudge)
            )
        )
        if animated {
            withAnimation(.easeInOut(duration: 0.35)) {
                cameraPosition = .region(nudged)
            }
        } else {
            cameraPosition = .region(nudged)
        }
    }

    private func suppressManualPinSyncBriefly() {
        suppressManualPinTask?.cancel()
        suppressManualPinUpdates = true
        suppressManualPinTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 500_000_000)
            guard !Task.isCancelled else { return }
            suppressManualPinUpdates = false
            isManualPinMoving = false
        }
    }

    private func scheduleRegionDebounce(_ newRegion: RegionDto) {
        regionDebounceTask?.cancel()
        regionDebounceTask = Task {
            try? await Task.sleep(nanoseconds: 500_000_000)
            guard !Task.isCancelled else { return }
            debouncedRegion = newRegion
            fetchMarkers()
        }
    }

    private func scheduleLocationDebounce(_ newLocation: UserLocationDto?) {
        locationDebounceTask?.cancel()
        locationDebounceTask = Task {
            try? await Task.sleep(nanoseconds: 1_000_000_000)
            guard !Task.isCancelled else { return }
            debouncedUserLocation = newLocation
            fetchMarkers()
        }
    }

    private func fetchMarkers() {
        guard !isSearching, selectedMarker == nil else { return }
        fetchTask?.cancel()
        let regionSnapshot = debouncedRegion
        let userLocSnapshot = debouncedUserLocation
        let filterTypes = selectedFilterTypes

        fetchTask = Task {
            isLoading = true
            hasError = false
            do {
                let results = try await appState.container.api.getMarkersByRegion(
                    region: regionSnapshot,
                    userLocation: userLocSnapshot,
                    typeFilters: filterTypes
                )
                guard !Task.isCancelled else { return }
                cachedMarkers = results
                isLoading = false
            } catch {
                guard !Task.isCancelled else { return }
                hasError = true
                isLoading = false
            }
        }
    }

    private func dismissMarker() {
        selectMarkerAndNavigate(nil)
    }

    private func selectMarkerAndNavigate(_ marker: MarkerDto?) {
        if isSearching { dismissActiveKeyboard() }
        if marker != nil {
            regionDebounceTask?.cancel()
            fetchTask?.cancel()
            isLoading = false
        }
        let wasBrowsing = selectedMarker == nil && !isAdding
        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
            showFilterPopover = false
            if marker != nil && isAdding {
                dismissActiveKeyboard()
                isAdding = false
                resubmittingMarker = nil
                activeDraft = nil
                newMarkerLocation = nil
                submitSheetCompact = true
                isManualLocationStep = false
                showNewMarkerPin = false
            }
            selectedMarker = marker
            sheetDetent = .medium
        }
        if let marker {
            if wasBrowsing {
                lastRegion = currentRegion
            }
            navigateToLocation(UserLocationDto(latitude: marker.latitude, longitude: marker.longitude), saveLastRegion: false)
        } else if !isSearching {
            navigateToLocation(nil, saveLastRegion: false)
        }
    }

    private func estimatedSheetHeight(
        isAddingMode: Bool,
        isCompactSubmit: Bool,
        isDetailMode: Bool,
        detent: SheetDetent
    ) -> CGFloat {
        let screenHeight = max(1, mapScreenSize.height)
        let fullHeight = max(1, screenHeight - mapSafeTop)
        let dockClearance: CGFloat = 78 + mapSafeBottom
        let peekHeight = max(dockClearance + 78, fullHeight * 0.22)
        let mediumHeight: CGFloat = {
            if isAddingMode {
                if isCompactSubmit {
                    return max(fullHeight * 0.48, dockClearance + 318)
                }
                return min(screenHeight * 0.80, screenHeight - mapSafeTop - 92)
            }
            return fullHeight * (isDetailMode ? 0.64 : 0.46)
        }()
        let expandedHeight: CGFloat = {
            if isAddingMode || isDetailMode {
                return max(mediumHeight, min(screenHeight * 0.85, screenHeight - mapSafeTop - 78))
            }
            return screenHeight * 0.80
        }()
        switch detent {
        case .peek: return peekHeight
        case .medium: return mediumHeight
        case .expanded: return expandedHeight
        }
    }

    private func navigateToLocation(
        _ location: UserLocationDto?,
        zoomDelta: Double? = nil,
        compactOverride: Bool? = nil,
        detentOverride: SheetDetent? = nil,
        saveLastRegion: Bool = true
    ) {
        if let location {
            if saveLastRegion {
                lastRegion = currentRegion
            }
            let delta = zoomDelta ?? Locations.shared.MARKER_ZOOM_DELTA
            let isCompact = compactOverride ?? submitSheetCompact
            let detent = detentOverride ?? sheetDetent
            let sheetH = estimatedSheetHeight(
                isAddingMode: isAdding,
                isCompactSubmit: isCompact,
                isDetailMode: isAdding || selectedMarker != nil,
                detent: detent
            )

            // Exact screen-geometry framing: center the bottom-anchored ~42pt roadside sign pin
            // cleanly inside the unobstructed map band [safeTop + 6, screenHeight - sheetH].
            let screenW = max(1, mapScreenSize.width)
            let screenH = max(1, mapScreenSize.height)
            let visibleTop = mapSafeTop + 6
            let visibleBottom = max(visibleTop + 56, screenH - sheetH)
            let targetAnchorY = (visibleTop + visibleBottom) / 2.0 + 18.0
            let fractionAboveCenter = max(0.0, (screenH / 2.0 - targetAnchorY) / screenH)
            let cosLat = max(0.2, cos(location.latitude * .pi / 180.0))
            let visibleLatSpan = max(delta, delta * cosLat * (screenH / screenW))
            let latShift = fractionAboveCenter * visibleLatSpan

            let shiftedCenter = CLLocationCoordinate2D(
                latitude: location.latitude - latShift,
                longitude: location.longitude
            )
            let zoomed = MKCoordinateRegion(
                center: shiftedCenter,
                span: MKCoordinateSpan(latitudeDelta: delta, longitudeDelta: delta)
            )
            if isAdding && isManualLocationStep {
                suppressManualPinSyncBriefly()
            }
            applyCameraRegion(zoomed, animated: true)
        } else {
            applyCameraRegion(lastRegion.mkRegion, animated: true)
        }
    }
}

// MARK: - Isolated Draggable Bottom Overlay (120Hz Smooth Sheet + Floating Search & Filter)

private struct ExploreBottomOverlay<Content: View>: View {
    @EnvironmentObject private var locationManager: LocationManager
    @Binding var sheetDetent: SheetDetent
    @Binding var filters: [MarkerFilterOption]
    @Binding var showFilterPopover: Bool
    let isDetailOrSubmit: Bool
    let isAdding: Bool
    let submitSheetCompact: Bool
    let requestLocation: () -> Void
    let hasActiveCustomFilter: Bool
    let isSearching: Bool
    @Binding var searchQuery: String
    let onDismissMarker: () -> Void
    let onOpenSearch: () -> Void
    let onCancelSearch: () -> Void
    let onSearchHeightChange: (CGFloat) -> Void
    @FocusState private var searchFocused: Bool
    @ViewBuilder let content: (_ dockClearance: CGFloat, _ dragGesture: AnyGesture<DragGesture.Value>, _ keyboardHeight: CGFloat) -> Content

    @StateObject private var keyboard = KeyboardObserver()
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
    ) -> SheetDetent? {
        // Quick tap on grabber/header cycles detents cleanly without gesture disambiguation lag
        if abs(translationY) < 6 && abs(velocityY) < 60 {
            switch sheetDetent {
            case .peek: return .medium
            case .medium: return .expanded
            case .expanded: return .medium
            }
        }

        let currentHeight = baseHeight - translationY

        // Only a downward gesture starting at medium dismisses marker detail.
        if isDetailOrSubmit && !isAdding {
            if velocityY < -420 { return .expanded }
            if velocityY >= -250 && (translationY > 72 || velocityY > 420) {
                return sheetDetent == .medium ? nil : .medium
            }
            return currentHeight > (mediumHeight + expandedHeight) / 2 ? .expanded : .medium
        }

        // Crisp velocity-driven flicks (Apple Maps-style step-by-detent unless very fast fling)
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

        // Slow drag: snap to closest detent
        let candidates: [(SheetDetent, CGFloat)] = [
            (.peek, peekHeight),
            (.medium, mediumHeight),
            (.expanded, expandedHeight)
        ]
        return candidates.min { abs($0.1 - currentHeight) < abs($1.1 - currentHeight) }?.0 ?? .medium
    }

    var body: some View {
        GeometryReader { geo in
            let safeTop = geo.safeAreaInsets.top
            let safeBottom = geo.safeAreaInsets.bottom
            let fullHeight = geo.size.height + safeBottom
            let screenHeight = geo.size.height + safeTop + safeBottom
            let dockClearance: CGFloat = 78 + safeBottom

            let keyboardHeight = keyboard.height
            let searching = isSearching && !isDetailOrSubmit
            let keyboardFloor = searching && keyboardHeight > 0 ? min(fullHeight - 162, keyboardHeight + 166) : 0
            let peekHeight = max(dockClearance + 78, fullHeight * 0.22, keyboardFloor)
            let mediumHeight: CGFloat = {
                if isAdding {
                    if submitSheetCompact {
                        if keyboardHeight > 0 {
                            return min(screenHeight * 0.78, max(fullHeight * 0.48, keyboardHeight + 280))
                        }
                        return max(fullHeight * 0.48, dockClearance + 318)
                    }
                    if keyboardHeight > 0 { return fullHeight - 8 }
                    return min(screenHeight * 0.80, screenHeight - safeTop - 92)
                }
                return max(keyboardFloor, fullHeight * (isDetailOrSubmit ? 0.64 : 0.46))
            }()
            let expandedHeight: CGFloat = {
                if isAdding || isDetailOrSubmit {
                    return max(mediumHeight, min(screenHeight * 0.85, screenHeight - safeTop - 78))
                }
                return searching ? max(mediumHeight, min(screenHeight * 0.8, fullHeight - 172)) : screenHeight * 0.80
            }()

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

            let sheetDrag = AnyGesture(
                DragGesture(minimumDistance: 0, coordinateSpace: .global)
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
                        // Atomic reset of dragOffset + detent change in one spring transaction: zero snap-back glitch
                        withAnimation(.interactiveSpring(response: 0.36, dampingFraction: 0.86, blendDuration: 0.15)) {
                            if let nextDetent {
                                sheetDetent = nextDetent
                            } else {
                                onDismissMarker()
                            }
                            dragOffset = 0
                        }
                    }
            )

            VStack(spacing: 0) {
                Spacer(minLength: 0)

                VStack(alignment: .leading, spacing: 10) {
                    if !isDetailOrSubmit {
                        VStack(alignment: .leading, spacing: 8) {
                            if showFilterPopover {
                                MarkerFilterPopover(filters: $filters)
                                    .transition(.move(edge: .bottom).combined(with: .opacity))
                            }

                            HStack(spacing: searching ? 6 : 10) {
                                Button {
                                    searchFocused = false
                                    withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                                        if sheetDetent == .expanded { sheetDetent = .medium }
                                        showFilterPopover.toggle()
                                    }
                                } label: {
                                    HStack(spacing: 6) {
                                        Image(systemName: "line.3.horizontal.decrease")
                                            .font(.system(size: 14, weight: .bold))
                                        if !searching {
                                            Text("Filter")
                                                .font(.system(size: 14, weight: .semibold))
                                        }
                                        if hasActiveCustomFilter {
                                            Circle()
                                                .fill(LahmColors.accent)
                                                .frame(width: 6, height: 6)
                                        }
                                    }
                                    .foregroundColor(showFilterPopover ? LahmColors.onPrimary : LahmColors.primary)
                                    .padding(.horizontal, searching ? 10 : 14)
                                    .frame(minWidth: 44, minHeight: 44)
                                    .lahmGlassCapsule(
                                        tint: showFilterPopover ? LahmColors.primary : nil,
                                        interactive: true
                                    )
                                    .contentShape(Capsule())
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("Filter")
                                .accessibilityIdentifier(TestIds.shared.EXPLORE_FILTER_BUTTON)

                                if searching {
                                    inlineSearchBar
                                } else {
                                    FloatingSearchBar(onTap: onOpenSearch)
                                        .accessibilityIdentifier(TestIds.shared.EXPLORE_SEARCH_BAR)
                                }
                            }
                        }
                        .padding(.horizontal, 14)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                    }

                    if isAdding && submitSheetCompact {
                        Button(action: requestLocation) {
                            Label {
                                Text("Use my location")
                            } icon: {
                                if locationManager.freshSince != nil {
                                    ProgressView().controlSize(.small)
                                } else {
                                    Image(systemName: "location.fill")
                                }
                            }
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundColor(LahmColors.primary)
                                .padding(.horizontal, 14)
                                .frame(height: 44)
                                .lahmGlassCapsule(interactive: true)
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier(TestIds.shared.SUBMIT_USE_MY_LOCATION_BUTTON)
                        .padding(.horizontal, 14)
                    }

                    FieldGuideSheetContainer(
                        sheetHeight: currentSheetHeight,
                        dragGesture: sheetDrag
                    ) {
                        let keyboardInset = searching && keyboardHeight > dockClearance ? keyboardHeight : 0
                        content(keyboardInset > 0 ? 8 : dockClearance, sheetDrag, keyboardHeight)
                            .padding(.bottom, keyboardInset)
                    }
                    .animation(.spring(response: 0.34, dampingFraction: 0.86), value: submitSheetCompact)
                }
            }
            .frame(width: geo.size.width, height: fullHeight, alignment: .bottom)
            .ignoresSafeArea(edges: .bottom)
            .onChange(of: searching ? baseHeight : nil) { _, height in
                if let height { onSearchHeightChange(height) }
            }
            .onChange(of: isSearching) { _, active in
                searchFocused = active
            }
            .onChange(of: searchFocused) { _, focused in
                if focused {
                    showFilterPopover = false
                    sheetDetent = .medium
                }
            }
        }
    }

    @ViewBuilder private var inlineSearchBar: some View {
        HStack(spacing: 4) {
            TextField("Search", text: $searchQuery)
                .focused($searchFocused)
                .font(.system(size: 16))
                .foregroundColor(LahmColors.textPrimary)
                .submitLabel(.search)
                .onSubmit { searchFocused = false }
                .accessibilityIdentifier(TestIds.shared.EXPLORE_SEARCH_INPUT)

            if !searchQuery.isEmpty {
                Button {
                    searchQuery = ""
                    searchFocused = true
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundColor(LahmColors.textSecondary)
                        .frame(width: 32, height: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.leading, 14)
        .padding(.trailing, 6)
        .frame(maxWidth: .infinity)
        .frame(height: 44)
        .lahmGlassCapsule()

        Button(action: onCancelSearch) {
            Text("Cancel")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(LahmColors.primary)
                .padding(.horizontal, 12)
                .frame(height: 44)
                .lahmGlassCapsule(interactive: true)
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .fixedSize()
        .accessibilityIdentifier(TestIds.shared.EXPLORE_SEARCH_DONE)
    }
}

// MARK: - Draggable Field Guide Sheet Container

private struct FieldGuideSheetContainer<Content: View>: View {
    let sheetHeight: CGFloat
    let dragGesture: AnyGesture<DragGesture.Value>
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(spacing: 0) {
            // Grabber handle area (drags & cycles detents cleanly)
            VStack(spacing: 0) {
                Capsule()
                    .fill(LahmColors.darkGrey.opacity(0.75))
                    .frame(width: 40, height: 4.5)
                    .padding(.top, 10)
                    .padding(.bottom, 8)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
            .highPriorityGesture(dragGesture)

            content()
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        }
        .frame(maxWidth: .infinity)
        .frame(height: sheetHeight, alignment: .top)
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
}

// MARK: - Marker Filter Popover

private struct MarkerFilterPopover: View {
    @Binding var filters: [MarkerFilterOption]

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            BrassKicker(text: "FILTER MAP")

            Text("Filter Signs by Type")
                .font(LahmTypography.serifHeading(19, weight: .bold))
                .foregroundColor(LahmColors.textPrimary)

            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 1)
                .padding(.vertical, 2)

            ForEach(filters, id: \.type) { filter in
                Button {
                    filters = MarkerTypeHelpers.shared.toggleFilter(filters: filters, type: filter.type)
                } label: {
                    HStack(spacing: 10) {
                        MarkerIconPlaque(type: filter.type, size: 22)
                        Text(filter.name)
                            .font(.system(size: 15, weight: .medium))
                            .foregroundColor(LahmColors.textPrimary)
                        Spacer()
                        Image(systemName: filter.isSelected ? "checkmark.circle.fill" : "circle")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundColor(filter.isSelected ? LahmColors.checkGreen : LahmColors.darkGrey)
                    }
                    .padding(.vertical, 8)
                    .padding(.horizontal, 8)
                    .background(
                        filter.isSelected
                            ? LahmColors.primary.opacity(0.08)
                            : Color.clear,
                        in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                    )
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier(
                    filter.type == .official
                        ? TestIds.shared.EXPLORE_FILTER_OFFICIAL
                        : TestIds.shared.EXPLORE_FILTER_OTHER
                )
            }
        }
        .padding(14)
        .frame(width: 268)
        .background(LahmColors.lightBackground.opacity(0.96), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
        .shadow(color: Color.black.opacity(0.20), radius: 14, y: 4)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(TestIds.shared.EXPLORE_FILTER_POPOVER)
    }
}

// MARK: - Search Bar

private struct FloatingSearchBar: View {
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LahmColors.primary)

                Text("Search markers...")
                    .font(.system(size: 15, weight: .regular))
                    .foregroundColor(LahmColors.textSecondary)

                Spacer()
            }
            .padding(.horizontal, 15)
            .frame(maxWidth: .infinity)
            .frame(height: 44)
            .lahmGlassCapsule(interactive: true)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Markers List & Nearby Markers Sheet Content

struct MarkersListView: View {
    @State private var listResetId = 0

    let markers: [MarkerDto]?
    let isLoading: Bool
    let hasError: Bool
    var isSearching = false
    var isBlankSearch = false
    var showDistance: Bool = true
    var bottomClearance: CGFloat = 84
    var onRetry: (() -> Void)? = nil
    let onSelectMarker: (MarkerDto) -> Void

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                if isLoading && (markers == nil || markers?.isEmpty == true) {
                    HStack(spacing: 10) {
                        ProgressView()
                            .tint(LahmColors.primary)
                        Text(isSearching ? "Searching markers..." : "Looking for nearby markers...")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundColor(LahmColors.textSecondary)
                    }
                    .padding(.horizontal, 18)
                    .padding(.vertical, 20)
                }

                if hasError && !isLoading {
                    HStack(spacing: 12) {
                        Text("Unable to load markers.")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundColor(LahmColors.alert)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        if let onRetry {
                            LahmButton(title: "Retry", color: LahmColors.primary, style: .tonal, action: onRetry)
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.vertical, 16)
                } else if let markers, !markers.isEmpty, !hasError {
                    ForEach(markers, id: \.id) { marker in
                        Button {
                            onSelectMarker(marker)
                        } label: {
                            HStack(spacing: 12) {
                                MarkerIconPlaque(type: marker.type, size: 24)

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(marker.name)
                                        .font(LahmTypography.serifRowTitle(15.5, weight: .semibold))
                                        .foregroundColor(LahmColors.textPrimary)
                                        .multilineTextAlignment(.leading)
                                    Text(MarkerTypeHelpers.shared.description(type: marker.type))
                                        .font(.system(size: 12, weight: .medium))
                                        .foregroundColor(LahmColors.textSecondary)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)

                                if showDistance {
                                    Text(DistanceFormatter.shared.humanizedDistance(meters: marker.distance))
                                        .font(.system(size: 13, weight: .medium))
                                        .foregroundColor(LahmColors.textSecondary)
                                }

                                Image(systemName: "chevron.right")
                                    .font(.system(size: 11, weight: .semibold))
                                    .foregroundColor(LahmColors.darkGrey)
                            }
                            .padding(.horizontal, 18)
                            .padding(.vertical, 13)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier(TestIds.shared.markerListItem(id: marker.id))
                        .overlay(alignment: .bottom) {
                            if marker.id != markers.last?.id {
                                Rectangle()
                                    .fill(LahmColors.separator)
                                    .frame(height: 0.5)
                                    .padding(.leading, 54)
                                    .padding(.trailing, 18)
                            }
                        }
                    }
                } else if !isLoading {
                    VStack(spacing: 6) {
                        Text(isBlankSearch ? "Search Louisiana Markers" : "No Markers Found")
                            .font(LahmTypography.serifRowTitle(16, weight: .semibold))
                            .foregroundColor(LahmColors.textPrimary)
                        Text(isSearching ? "Search by name, place, or keyword." : "Try panning the map or adjusting your filters.")
                            .font(.system(size: 13))
                            .foregroundColor(LahmColors.textSecondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 28)
                }
            }
            .padding(.bottom, bottomClearance)
        }
        .id(listResetId)
        .onChange(of: markers?.first?.id) { oldFirstId, newFirstId in
            // LazyVStack can leave rows blank when they precede the former first row.
            guard let oldFirstId, let newFirstId, oldFirstId != newFirstId,
                  markers?.contains(where: { $0.id == oldFirstId }) == true else { return }
            listResetId += 1
        }
        .scrollDismissesKeyboard(.immediately)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

private struct MarkersCard: View {
    let markers: [MarkerDto]?
    let isLoading: Bool
    let hasError: Bool
    let isSearching: Bool
    let isBlankSearch: Bool
    let showDistance: Bool
    let bottomClearance: CGFloat
    let headerDragGesture: AnyGesture<DragGesture.Value>
    let onRetry: () -> Void
    let onSelectMarker: (MarkerDto) -> Void

    var body: some View {
        VStack(spacing: 0) {
            HStack(alignment: .bottom, spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    BrassKicker(text: "EXPLORE LOUISIANA")
                    Text(isSearching ? "Search Results" : "Nearby Historical Markers")
                        .font(LahmTypography.serifHeading(20, weight: .bold))
                        .foregroundColor(LahmColors.textPrimary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                }

                Spacer(minLength: 6)

                if let markers {
                    LahmCardBadge(text: "\(markers.count) result\(markers.count == 1 ? "" : "s")")
                        .accessibilityIdentifier(TestIds.shared.EXPLORE_RESULTS_BADGE)
                }
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 12)
            .contentShape(Rectangle())
            .highPriorityGesture(headerDragGesture)

            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 0.5)

            MarkersListView(
                markers: markers,
                isLoading: isLoading,
                hasError: hasError,
                isSearching: isSearching,
                isBlankSearch: isBlankSearch,
                showDistance: showDistance,
                bottomClearance: bottomClearance,
                onRetry: onRetry,
                onSelectMarker: onSelectMarker
            )
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }
}

// MARK: - View Marker Sheet Content & Report Marker Modal

private enum ViewMarkerActiveModal: Identifiable {
    case save
    case report

    var id: Self { self }
}

private struct ViewMarkerCard: View {
    @EnvironmentObject private var appState: AppState
    let marker: MarkerDto
    let bottomClearance: CGFloat
    let headerDragGesture: AnyGesture<DragGesture.Value>
    let onMarkerUpdated: (MarkerDto) -> Void
    let onClose: () -> Void

    @State private var activeModal: ViewMarkerActiveModal? = nil
    @State private var showAddPhotosSheet = false
    @State private var showPhotoLibrary = false
    @State private var showCamera = false
    @State private var pickerItems: [PhotosPickerItem] = []
    @State private var photoStore: PhotoUploadStore?

    private var remainingCapacity: Int {
        max(0, PhotoUploadStore.maxPhotos - photoUrls.count)
    }

    private var savedMarker: SavedMarker? {
        appState.findSavedMarker(id: marker.id)
    }

    private var photoUrls: [String] {
        marker.displayPhotoUrls(photosBaseUrl: appState.container.config.photosUrl)
    }

    private var canAddPhoto: Bool {
        marker.isApproved || appState.authSession.isModerator
    }

    private var kickerText: String {
        switch marker.type {
        case .official: return "OFFICIAL STATE MARKER"
        case .other: return "OTHER HISTORICAL SITE"
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            // Header
            HStack(alignment: .top, spacing: 10) {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        MarkerIconPlaque(type: marker.type, size: 15)
                        BrassKicker(text: kickerText)
                        LahmCardBadge(text: DistanceFormatter.shared.humanizedDistance(meters: marker.distance))
                            .fixedSize()
                    }

                    Text(marker.name)
                        .font(LahmTypography.serifTitle(21, weight: .bold))
                        .foregroundColor(LahmColors.textPrimary)
                        .multilineTextAlignment(.leading)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
                .highPriorityGesture(headerDragGesture)

                Button(action: onClose) {
                    Image(systemName: "xmark")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(LahmColors.textPrimary)
                        .frame(width: 32, height: 32)
                        .background(LahmColors.surfaceSecondary, in: Circle())
                        .overlay(Circle().strokeBorder(LahmColors.separator, lineWidth: 1))
                        .frame(width: 44, height: 44)
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Close")
                .accessibilityIdentifier(TestIds.shared.VIEW_MARKER_DONE_BUTTON)
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 12)

            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 0.5)

            // Body
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if photoUrls.isEmpty {
                        if canAddPhoto {
                            emptyAddPhotoCard
                        }
                    } else {
                        VStack(alignment: .leading, spacing: 8) {
                            PhotoCarousel(photoUrls: photoUrls, height: 230)

                            if canAddPhoto && remainingCapacity > 0 {
                                HStack {
                                    Spacer()
                                    addPhotoButton {
                                        HStack(spacing: 5) {
                                            Image(systemName: "plus")
                                                .font(.system(size: 11.5, weight: .bold))
                                            Text("Add Photo")
                                                .font(.system(size: 12.5, weight: .semibold))
                                        }
                                        .foregroundColor(LahmColors.primary)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 6)
                                        .background(LahmColors.surfaceSecondary, in: Capsule())
                                        .overlay(
                                            Capsule()
                                                .strokeBorder(LahmColors.separator, lineWidth: 1)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(marker.description_)
                        .font(.system(size: 15.5, weight: .regular))
                        .lineSpacing(4.5)
                        .foregroundColor(LahmColors.textPrimary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 14)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 0.5)

            // Actions above the floating dock
            HStack(spacing: 10) {
                LahmButton(
                    title: "Report",
                    color: LahmColors.alert,
                    style: .ghost,
                    testId: TestIds.shared.VIEW_MARKER_REPORT_BUTTON
                ) {
                    activeModal = .report
                }

                Spacer(minLength: 4)

                LahmButton(
                    title: savedMarker != nil ? "View Saved" : "Save",
                    color: LahmColors.primary,
                    style: .tonal,
                    systemImage: savedMarker != nil ? "bookmark.fill" : "bookmark",
                    testId: TestIds.shared.VIEW_MARKER_SAVE_BUTTON
                ) {
                    activeModal = .save
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 10)
            .padding(.bottom, bottomClearance)
            .background(LahmColors.surfaceSecondary.opacity(0.65))
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(TestIds.shared.VIEW_MARKER_CARD)
        .photosPicker(
            isPresented: $showPhotoLibrary,
            selection: $pickerItems,
            maxSelectionCount: max(1, remainingCapacity),
            matching: .images
        )
        .task(id: !showPhotoLibrary && !pickerItems.isEmpty) {
            guard !showPhotoLibrary, !pickerItems.isEmpty else { return }
            let store = PhotoUploadStore(maxCapacity: remainingCapacity)
            store.addLibraryItems(pickerItems, api: appState.container.api)
            photoStore = store
            pickerItems = []
            showAddPhotosSheet = true
        }
        .fullScreenCover(isPresented: $showCamera, onDismiss: {
            showAddPhotosSheet = photoStore != nil
        }) {
            CameraPickerView { image in
                let store = PhotoUploadStore(maxCapacity: remainingCapacity)
                store.addCameraImage(image, api: appState.container.api)
                photoStore = store
            }
            .ignoresSafeArea()
        }
        .sheet(isPresented: $showAddPhotosSheet, onDismiss: {
            if let photoStore, !photoStore.preserveSessionOnDeinit {
                photoStore.discardSession(api: appState.container.api)
            }
            photoStore = nil
        }) {
            if let photoStore {
                AddMarkerPhotosSheet(
                    markerId: marker.id,
                    markerName: marker.name,
                    photoStore: photoStore,
                    onCompleted: { response in
                        showAddPhotosSheet = false
                        if response.approvedImmediately {
                            appState.showToast("Photo added!")
                            Task {
                                if let refreshed = try? await appState.container.api.getMarkerById(id: marker.id) {
                                    onMarkerUpdated(refreshed)
                                }
                            }
                        } else {
                            appState.showToast("Photo submitted for review!")
                        }
                    },
                    onDismiss: {
                        showAddPhotosSheet = false
                    }
                )
                .environmentObject(appState)
                .presentationDetents([.medium, .large])
            }
        }
        .fullScreenCover(item: $activeModal) { modal in
            switch modal {
            case .save:
                SavedMarkerModal(
                    marker: savedMarker ?? SavedMarker(
                        id: marker.id,
                        name: marker.name,
                        type: marker.type,
                        latitude: marker.latitude,
                        longitude: marker.longitude,
                        categories: []
                    )
                ) {
                    activeModal = nil
                }
                .environmentObject(appState)
            case .report:
                NavigationStack {
                    ReportMarkerModal(markerId: marker.id) {
                        activeModal = nil
                    }
                    .environmentObject(appState)
                    .toolbar(.hidden, for: .navigationBar)
                }
            }
        }
    }

    private func addPhotoButton<Content: View>(@ViewBuilder label: () -> Content) -> some View {
        Group {
            if UIImagePickerController.isSourceTypeAvailable(.camera) {
                Menu {
                    Button("Choose from Library", systemImage: "photo.on.rectangle.angled") {
                        showPhotoLibrary = true
                    }
                    Button("Take Photo", systemImage: "camera") {
                        showCamera = true
                    }
                } label: {
                    label()
                }
            } else {
                Button { showPhotoLibrary = true } label: { label() }
            }
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(TestIds.shared.VIEW_MARKER_ADD_PHOTO_BUTTON)
    }

    private var emptyAddPhotoCard: some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(LahmColors.primary.opacity(0.10))
                Image(systemName: "photo.badge.plus")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundColor(LahmColors.primary)
            }
            .frame(width: 46, height: 46)

            VStack(alignment: .leading, spacing: 2) {
                Text("No photos yet")
                    .font(LahmTypography.serifRowTitle(15, weight: .semibold))
                    .foregroundColor(LahmColors.textPrimary)
                Text("Add a photo of this marker")
                    .font(.system(size: 12.5))
                    .foregroundColor(LahmColors.textSecondary)
            }

            Spacer(minLength: 8)

            addPhotoButton {
                Text("Add Photo")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(LahmColors.primary)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(LahmColors.primary.opacity(0.10), in: Capsule())
            }
        }
        .padding(14)
        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }
}

private struct AddMarkerPhotosSheet: View {
    @EnvironmentObject private var appState: AppState
    let markerId: Int32
    let markerName: String
    @ObservedObject var photoStore: PhotoUploadStore
    let onCompleted: (AddMarkerPhotosResponseDto) -> Void
    let onDismiss: () -> Void

    @State private var isSubmitting = false
    @State private var error = ""

    private var remainingCapacity: Int { photoStore.maxCapacity }

    private var canSubmit: Bool {
        !isSubmitting
            && !photoStore.isLoadingLocalPhotos
            && !photoStore.hasPendingUpload
            && !photoStore.uploadedGuids.isEmpty
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 4) {
                        BrassKicker(text: "CONTRIBUTE PHOTO")
                        Text(markerName)
                            .font(LahmTypography.serifHeading(19, weight: .bold))
                            .foregroundColor(LahmColors.textPrimary)
                        Text(
                            remainingCapacity == 1
                                ? "You can add 1 more photo to this marker."
                                : "You can add up to \(remainingCapacity) more photos to this marker."
                        )
                        .font(.system(size: 13.5))
                        .foregroundColor(LahmColors.textSecondary)
                    }

                    if !error.isEmpty {
                        LahmAlert(text: error) {
                            error = ""
                        }
                    }

                    ImagePreviewPickerView(photoStore: photoStore, disabled: isSubmitting)
                        .frame(maxWidth: .infinity)

                    if photoStore.hasFailedUploads {
                        HStack(spacing: 10) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .font(.system(size: 13.5, weight: .semibold))
                                .foregroundColor(LahmColors.alert)
                            Text("Some photos failed to upload. Tap to retry.")
                                .font(.system(size: 12.5))
                                .foregroundColor(LahmColors.textSecondary)
                            Spacer()
                            Button("Retry") {
                                photoStore.retryAllFailed(api: appState.container.api)
                            }
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LahmColors.onPrimary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(LahmColors.primary, in: Capsule())
                            .buttonStyle(.plain)
                        }
                        .padding(10)
                        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(LahmColors.separator, lineWidth: 1)
                        )
                    }

                    let uploadedCount = photoStore.uploadedGuids.count
                    LahmButton(
                        title: isSubmitting
                            ? "Submitting..."
                            : (uploadedCount > 1 ? "Submit \(uploadedCount) Photos" : "Submit Photo"),
                        color: LahmColors.primary,
                        style: .solid,
                        fullWidth: true,
                        disabled: !canSubmit
                    ) {
                        Task { await submitPhotos() }
                    }
                    .padding(.top, 4)
                }
                .padding(18)
            }
            .background(LahmColors.lightBackground.ignoresSafeArea())
            .navigationTitle("Add a Photo")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") {
                        onDismiss()
                    }
                    .disabled(isSubmitting)
                }
            }
        }
        .interactiveDismissDisabled(isSubmitting)
    }

    private func submitPhotos() async {
        let guids = photoStore.uploadedGuids
        guard !guids.isEmpty else { return }
        isSubmitting = true
        error = ""
        defer { isSubmitting = false }

        let token: String? = appState.authSession.isSignedIn
            ? (try? await appState.container.authSession.getValidAccessToken(forceRefresh: false))
            : nil

        do {
            let response = try await appState.container.api.addPhotosToMarker(
                markerId: markerId,
                photoGuids: guids,
                accessToken: token
            )
            photoStore.preserveSessionOnDeinit = true
            onCompleted(response)
        } catch {
            self.error = error.localizedDescription.isEmpty
                ? "Could not attach photos right now. Please try again."
                : error.localizedDescription
        }
    }
}

struct ReportMarkerModal: View {
    @EnvironmentObject private var appState: AppState
    let markerId: Int32
    let onClose: () -> Void

    @State private var report = ""
    @State private var hasError = false
    @State private var isSubmitting = false

    var body: some View {
        ZStack(alignment: .bottom) {
            ScrollView {
                VStack(spacing: 16) {
                    VStack(spacing: 8) {
                        BrassKicker(text: "REPORT AN ISSUE")

                        Text("Something wrong with this marker?")
                            .font(LahmTypography.serifTitle(24, weight: .bold))
                            .foregroundColor(LahmColors.textPrimary)
                            .multilineTextAlignment(.center)

                        Text("Please describe what is wrong with this marker so that it can be addressed.")
                            .font(.system(size: 15))
                            .foregroundColor(LahmColors.textSecondary)
                            .multilineTextAlignment(.center)
                    }
                    .padding(.top, 28)

                    if hasError {
                        LahmAlert(text: "An error occurred with recording your report. Please try again.")
                    }

                    TextEditor(text: $report)
                        .scrollContentBackground(.hidden)
                        .disabled(isSubmitting)
                        .font(.system(size: 15))
                        .foregroundColor(LahmColors.textPrimary)
                        .frame(minHeight: 140)
                        .padding(10)
                        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(LahmColors.primary.opacity(0.28), lineWidth: 1.5)
                        )
                        .accessibilityIdentifier(TestIds.shared.REPORT_INPUT)
                }
                .padding(.horizontal, 22)
                .padding(.top, 16)
                .padding(.bottom, 108)
                .frame(maxWidth: .infinity)
                .background {
                    Color.clear
                        .contentShape(Rectangle())
                        .onTapGesture {
                            dismissActiveKeyboard()
                        }
                }
            }
            .scrollDismissesKeyboard(.interactively)

            FloatingGlassActionBar {
                DetachedGlassOrbButton(
                    systemImage: "xmark",
                    color: LahmColors.primary,
                    disabled: isSubmitting,
                    accessibilityLabelText: "Cancel",
                    testId: TestIds.shared.REPORT_CANCEL_BUTTON
                ) {
                    report = ""
                    onClose()
                }

                Spacer()

                LahmButton(
                    title: isSubmitting ? "Reporting..." : "Report Marker",
                    color: LahmColors.alert,
                    style: .solid,
                    foregroundColor: LahmColors.lightText,
                    floating: true,
                    disabled: report.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isSubmitting,
                    testId: TestIds.shared.REPORT_SUBMIT_BUTTON
                ) {
                    Task { await submitReport() }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(LahmColors.lightBackground.ignoresSafeArea())
        .interactiveDismissDisabled(true)
    }

    private func submitReport() async {
        hasError = false
        isSubmitting = true
        defer { isSubmitting = false }

        do {
            try await appState.container.api.reportMarker(markerId: markerId, report: report)
            report = ""
            onClose()
        } catch {
            hasError = true
        }
    }
}
