import SwiftUI
import CoreLocation
import MapKit
import Shared

struct MergeDestination: Identifiable {
    let id = UUID()
    let first: MarkerDto
    let second: MarkerDto
}

private enum MergeLocationMode: Equatable {
    case first
    case second
    case custom
}

private struct MergePhotoPreviewItem: Identifiable {
    let id = UUID()
    let urlString: String
    let caption: String
}

struct MergeMarkersView: View {
    @EnvironmentObject var appState: AppState
    let firstMarker: MarkerDto
    let secondMarker: MarkerDto
    let onMerged: (MarkerDto) -> Void
    let onDismiss: () -> Void

    @State private var keepFirst: Bool
    @State private var locationMode: MergeLocationMode
    @State private var customLatitude: Double
    @State private var customLongitude: Double
    @State private var coordinatesValid = true
    @State private var isHybridMap = false
    @State private var isMapMoving = false
    @State private var suppressCenterPinUpdates = false
    @State private var suppressCameraTask: Task<Void, Never>? = nil
    @State private var coordinateFocusTask: Task<Void, Never>? = nil
    @State private var cameraNudgeSign: Double = 1.0
    @State private var copiedCoordinates = false
    @State private var lookAroundScene: MKLookAroundScene? = nil
    @State private var lookAroundSceneId = UUID()
    @State private var showLookAroundViewer = false
    @State private var expandedPhoto: MergePhotoPreviewItem? = nil
    @State private var name: String
    @State private var descriptionText: String
    @State private var markerType: MarkerType
    @State private var isApproved: Bool
    @State private var selectedPhotoGuids: Set<String>
    @State private var primaryPhotoGuid: String?
    @State private var allPhotos: [(entry: MarkerPhotoEntry, sourceLabel: String)]
    @State private var cameraPosition: MapCameraPosition
    @State private var isMerging = false
    @State private var showConfirmAlert = false
    @State private var error = ""

    init(
        firstMarker: MarkerDto,
        secondMarker: MarkerDto,
        photosBaseUrl: String,
        onMerged: @escaping (MarkerDto) -> Void,
        onDismiss: @escaping () -> Void
    ) {
        self.firstMarker = firstMarker
        self.secondMarker = secondMarker
        self.onMerged = onMerged
        self.onDismiss = onDismiss

        let defaultKeepFirst: Bool = {
            if firstMarker.isApproved && !secondMarker.isApproved { return true }
            if !firstMarker.isApproved && secondMarker.isApproved { return false }
            return firstMarker.id <= secondMarker.id
        }()
        let primary = defaultKeepFirst ? firstMarker : secondMarker

        var combined: [(entry: MarkerPhotoEntry, sourceLabel: String)] = []
        var seen = Set<String>()
        for entry in firstMarker.displayPhotoEntries(photosBaseUrl: photosBaseUrl) {
            if seen.insert(entry.guid).inserted {
                combined.append((entry, "#\(firstMarker.id)"))
            }
        }
        for entry in secondMarker.displayPhotoEntries(photosBaseUrl: photosBaseUrl) {
            if seen.insert(entry.guid).inserted {
                combined.append((entry, "#\(secondMarker.id)"))
            }
        }

        let primaryPhotos = primary.displayPhotoEntries(photosBaseUrl: photosBaseUrl)
        let defaultPrimaryGuid = primaryPhotos.first?.guid ?? combined.first?.entry.guid

        let midLat = (firstMarker.latitude + secondMarker.latitude) / 2.0
        let midLng = (firstMarker.longitude + secondMarker.longitude) / 2.0
        let spanLat = max(0.004, abs(firstMarker.latitude - secondMarker.latitude) * 2.4)
        let spanLng = max(0.004, abs(firstMarker.longitude - secondMarker.longitude) * 2.4)

        _keepFirst = State(initialValue: defaultKeepFirst)
        _locationMode = State(initialValue: defaultKeepFirst ? .first : .second)
        _customLatitude = State(initialValue: primary.latitude)
        _customLongitude = State(initialValue: primary.longitude)
        _name = State(initialValue: primary.name.isEmpty ? (defaultKeepFirst ? secondMarker.name : firstMarker.name) : primary.name)
        _descriptionText = State(initialValue: primary.description_.isEmpty ? (defaultKeepFirst ? secondMarker.description_ : firstMarker.description_) : primary.description_)
        _markerType = State(initialValue: primary.type)
        _isApproved = State(initialValue: firstMarker.isApproved || secondMarker.isApproved)
        _selectedPhotoGuids = State(initialValue: Set(combined.map { $0.entry.guid }))
        _primaryPhotoGuid = State(initialValue: defaultPrimaryGuid)
        _allPhotos = State(initialValue: combined)
        _cameraPosition = State(initialValue: .region(MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: midLat, longitude: midLng),
            span: MKCoordinateSpan(latitudeDelta: spanLat, longitudeDelta: spanLng)
        )))
    }

    private var survivingMarker: MarkerDto {
        keepFirst ? firstMarker : secondMarker
    }

    private var deletedMarker: MarkerDto {
        keepFirst ? secondMarker : firstMarker
    }

    private var chosenLocation: (lat: Double, lng: Double) {
        switch locationMode {
        case .first:
            return (firstMarker.latitude, firstMarker.longitude)
        case .second:
            return (secondMarker.latitude, secondMarker.longitude)
        case .custom:
            return (customLatitude, customLongitude)
        }
    }

    private var selectedPinLabel: String {
        switch locationMode {
        case .first: return "Pin A (#\(firstMarker.id))"
        case .second: return "Pin B (#\(secondMarker.id))"
        case .custom: return "Custom Pin"
        }
    }

    private var distanceBetweenPinsText: String {
        let locA = CLLocation(latitude: firstMarker.latitude, longitude: firstMarker.longitude)
        let locB = CLLocation(latitude: secondMarker.latitude, longitude: secondMarker.longitude)
        let meters = locA.distance(from: locB)
        let feet = meters * 3.28084
        if feet < 1000 {
            return "\(Int(feet.rounded())) ft apart"
        }
        let miles = meters / 1609.344
        return String(format: "%.2f mi apart", miles)
    }

    private var lookAroundTaskKey: String {
        String(format: "%.5f,%.5f", chosenLocation.lat, chosenLocation.lng)
    }

    private var canSubmit: Bool {
        !isMerging
            && !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && (locationMode != .custom || coordinatesValid)
    }

    var body: some View {
        VStack(spacing: 0) {
            // Header Bar
            ZStack {
                HStack {
                    Button(action: onDismiss) {
                        HStack(spacing: 4) {
                            Image(systemName: "chevron.left")
                                .font(.system(size: 16, weight: .semibold))
                            Text("Cancel")
                                .font(.system(size: 16, weight: .medium))
                        }
                        .foregroundColor(LahmColors.lightText)
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    Button {
                        dismissActiveKeyboard()
                        showConfirmAlert = true
                    } label: {
                        Text(isMerging ? "Merging..." : "Merge")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(canSubmit ? Color(hex: 0x17120D) : LahmColors.lightText.opacity(0.45))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 6)
                            .background(
                                canSubmit ? LahmColors.accent : LahmColors.lightText.opacity(0.16),
                                in: Capsule()
                            )
                    }
                    .buttonStyle(.plain)
                    .disabled(!canSubmit)
                    .accessibilityIdentifier(TestIds.shared.MERGE_MARKERS_SUBMIT_BUTTON)
                }

                VStack(spacing: 1) {
                    BrassKicker(text: "DUPLICATE MERGE")
                    Text("Merge Markers")
                        .font(LahmTypography.serifHeading(18, weight: .bold))
                        .foregroundColor(LahmColors.lightText)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(LahmColors.plaqueHeaderBar.ignoresSafeArea(edges: .top))
            .overlay(alignment: .bottom) {
                Rectangle()
                    .fill(LahmColors.separator)
                    .frame(height: 0.5)
            }

            if !error.isEmpty {
                LahmAlert(text: error) { error = "" }
                    .padding(.horizontal, 16)
                    .padding(.top, 12)
            }

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    survivingPickerSection
                    photosSection
                    locationSection
                    detailsSection

                    LahmButton(
                        title: isMerging ? "Merging Markers..." : "Merge Markers",
                        color: LahmColors.primary,
                        style: .solid,
                        systemImage: "arrow.triangle.merge",
                        fullWidth: true,
                        disabled: !canSubmit
                    ) {
                        dismissActiveKeyboard()
                        showConfirmAlert = true
                    }
                    .padding(.top, 4)
                }
                .padding(.horizontal, 18)
                .padding(.top, 16)
                .padding(.bottom, 32)
                .background {
                    Color.clear
                        .contentShape(Rectangle())
                        .onTapGesture {
                            dismissActiveKeyboard()
                        }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(LahmColors.lightBackground)
            .scrollDismissesKeyboard(.interactively)
        }
        .alert("Confirm Merge?", isPresented: $showConfirmAlert) {
            Button("Merge & Delete #\(deletedMarker.id)", role: .destructive) {
                Task { await performMerge() }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(
                "Keep marker #\(survivingMarker.id) with \(selectedPhotoGuids.count) \(selectedPhotoGuids.count == 1 ? "photo" : "photos") and permanently delete marker #\(deletedMarker.id)? Any reports and photo references will transfer to #\(survivingMarker.id)."
            )
        }
        .task(id: lookAroundTaskKey) {
            try? await Task.sleep(nanoseconds: 250_000_000)
            guard !Task.isCancelled else { return }
            await fetchLookAroundScene(latitude: chosenLocation.lat, longitude: chosenLocation.lng)
        }
        .fullScreenCover(item: $expandedPhoto) { preview in
            MergePhotoLightbox(urlString: preview.urlString, caption: preview.caption) {
                expandedPhoto = nil
            }
        }
        .onDisappear {
            suppressCameraTask?.cancel()
            coordinateFocusTask?.cancel()
        }
    }

    private var survivingPickerSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            BrassKicker(text: "1. CHOOSE SURVIVING MARKER")

            HStack(spacing: 10) {
                survivingOptionCard(marker: firstMarker, label: "A", isSelected: keepFirst) {
                    keepFirst = true
                }
                survivingOptionCard(marker: secondMarker, label: "B", isSelected: !keepFirst) {
                    keepFirst = false
                }
            }

            Text("Marker #\(deletedMarker.id) will be deleted after transferring selected photos and reports to #\(survivingMarker.id).")
                .font(.system(size: 12))
                .foregroundColor(LahmColors.textSecondary)
        }
        .padding(14)
        .background(LahmColors.surfaceSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private func survivingOptionCard(
        marker: MarkerDto,
        label: String,
        isSelected: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text("Keep \(label) • #\(marker.id)")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(isSelected ? LahmColors.onPrimary : LahmColors.primary)
                    Spacer()
                    Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                        .font(.system(size: 15))
                        .foregroundColor(isSelected ? LahmColors.onPrimary : LahmColors.textSecondary)
                }
                Text(marker.name.isEmpty ? "Untitled" : marker.name)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(isSelected ? LahmColors.onPrimary : LahmColors.textPrimary)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                Text(marker.isApproved ? "Approved" : "Pending")
                    .font(.system(size: 11, weight: .medium))
                    .foregroundColor(isSelected ? LahmColors.onPrimary.opacity(0.85) : LahmColors.textSecondary)
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                isSelected ? LahmColors.primary : LahmColors.lightBackground,
                in: RoundedRectangle(cornerRadius: 12, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(isSelected ? LahmColors.primary : LahmColors.separator, lineWidth: 1.2)
            )
        }
        .buttonStyle(.plain)
    }

    private var photosSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                BrassKicker(text: "2. PHOTOS TO KEEP (\(selectedPhotoGuids.count)/\(allPhotos.count))")
                Spacer()
                if !allPhotos.isEmpty {
                    Button {
                        if selectedPhotoGuids.count == allPhotos.count {
                            selectedPhotoGuids.removeAll()
                            primaryPhotoGuid = nil
                        } else {
                            selectedPhotoGuids = Set(allPhotos.map { $0.entry.guid })
                            if primaryPhotoGuid == nil {
                                primaryPhotoGuid = allPhotos.first?.entry.guid
                            }
                        }
                    } label: {
                        Text(selectedPhotoGuids.count == allPhotos.count ? "Deselect All" : "Select All")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LahmColors.primary)
                    }
                    .buttonStyle(.plain)
                }
            }

            if allPhotos.isEmpty {
                Text("Neither marker has photos attached.")
                    .font(.system(size: 13))
                    .foregroundColor(LahmColors.textSecondary)
                    .padding(.vertical, 6)
            } else {
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                    ForEach(allPhotos, id: \.entry.guid) { item in
                        let isKept = selectedPhotoGuids.contains(item.entry.guid)
                        let isPrimary = isKept && primaryPhotoGuid == item.entry.guid

                        VStack(spacing: 6) {
                            ZStack {
                                if let url = URL(string: item.entry.url) {
                                    AsyncImage(url: url) { phase in
                                        switch phase {
                                        case .success(let image):
                                            image.resizable().scaledToFill()
                                        default:
                                            LahmColors.surfaceSecondary
                                        }
                                    }
                                } else {
                                    LahmColors.surfaceSecondary
                                }
                            }
                            .frame(height: 112)
                            .frame(maxWidth: .infinity)
                            .clipped()
                            .opacity(isKept ? 1.0 : 0.35)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(
                                        isPrimary ? LahmColors.accent : (isKept ? LahmColors.primary : LahmColors.separator),
                                        lineWidth: isPrimary ? 2.5 : (isKept ? 1.5 : 1)
                                    )
                            )
                            .overlay(alignment: .topLeading) {
                                Text(item.sourceLabel)
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(Color.black.opacity(0.68), in: Capsule())
                                    .padding(6)
                            }
                            .overlay(alignment: .topTrailing) {
                                Image(systemName: isKept ? "checkmark.circle.fill" : "circle")
                                    .font(.system(size: 20))
                                    .foregroundColor(isKept ? LahmColors.goGreen : .white)
                                    .background(Circle().fill(Color.black.opacity(0.45)))
                                    .padding(6)
                            }
                            .overlay(alignment: .bottomTrailing) {
                                Button {
                                    expandedPhoto = MergePhotoPreviewItem(
                                        urlString: item.entry.url,
                                        caption: "Photo from \(item.sourceLabel)"
                                    )
                                } label: {
                                    Image(systemName: "arrow.up.left.and.arrow.down.right")
                                        .font(.system(size: 11, weight: .bold))
                                        .foregroundColor(.white)
                                        .padding(6)
                                        .background(Color.black.opacity(0.62), in: Circle())
                                        .padding(6)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("Expand photo from \(item.sourceLabel)")
                            }
                            .onTapGesture {
                                togglePhotoSelection(item.entry.guid)
                            }

                            if isKept {
                                Button {
                                    primaryPhotoGuid = item.entry.guid
                                } label: {
                                    HStack(spacing: 4) {
                                        Image(systemName: isPrimary ? "star.fill" : "star")
                                            .font(.system(size: 11))
                                        Text(isPrimary ? "Primary Photo" : "Make Primary")
                                            .font(.system(size: 11.5, weight: .semibold))
                                    }
                                    .foregroundColor(isPrimary ? LahmColors.primary : LahmColors.textSecondary)
                                }
                                .buttonStyle(.plain)
                            } else {
                                Text("Will be removed")
                                    .font(.system(size: 11))
                                    .foregroundColor(LahmColors.alert)
                            }
                        }
                    }
                }
            }
        }
        .padding(14)
        .background(LahmColors.surfaceSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private var locationSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                BrassKicker(text: "3. PIN LOCATION")
                Spacer()
                Text(distanceBetweenPinsText)
                    .font(.system(size: 11.5, weight: .semibold))
                    .foregroundColor(LahmColors.primary)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(LahmColors.accent.opacity(0.2), in: Capsule())
            }

            ZStack {
                Map(
                    position: $cameraPosition,
                    interactionModes: locationMode == .custom ? [.pan, .zoom] : []
                ) {
                    Annotation("A (#\(firstMarker.id))", coordinate: firstMarker.coordinate, anchor: .bottom) {
                        VStack(spacing: 2) {
                            Text("A")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 1.5)
                                .background(locationMode == .first ? LahmColors.primary : Color.gray, in: Capsule())
                            MarkerIconPlaque(type: firstMarker.type, size: locationMode == .first ? 28 : 22)
                                .opacity(locationMode == .first ? 1.0 : 0.65)
                        }
                    }
                    .annotationTitles(.hidden)

                    Annotation("B (#\(secondMarker.id))", coordinate: secondMarker.coordinate, anchor: .bottom) {
                        VStack(spacing: 2) {
                            Text("B")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 1.5)
                                .background(locationMode == .second ? LahmColors.primary : Color.gray, in: Capsule())
                            MarkerIconPlaque(type: secondMarker.type, size: locationMode == .second ? 28 : 22)
                                .opacity(locationMode == .second ? 1.0 : 0.65)
                        }
                    }
                    .annotationTitles(.hidden)
                }
                .mapStyle(isHybridMap ? .hybrid(elevation: .realistic) : .standard(elevation: .realistic))
                .onMapCameraChange(frequency: .continuous) { context in
                    guard locationMode == .custom, !suppressCenterPinUpdates else { return }
                    isMapMoving = true
                    customLatitude = context.region.center.latitude
                    customLongitude = context.region.center.longitude
                }
                .onMapCameraChange(frequency: .onEnd) { context in
                    guard locationMode == .custom, !suppressCenterPinUpdates else { return }
                    isMapMoving = false
                    customLatitude = context.region.center.latitude
                    customLongitude = context.region.center.longitude
                    coordinatesValid = true
                }

                if locationMode == .custom {
                    VStack(spacing: 0) {
                        MarkerIconPlaque(type: markerType, size: 32)
                            .shadow(color: Color.black.opacity(0.35), radius: 5, y: 2)
                            .offset(y: isMapMoving ? -8 : 0)
                        Circle()
                            .fill(Color.black.opacity(0.28))
                            .frame(width: isMapMoving ? 10 : 7, height: isMapMoving ? 5 : 3.5)
                            .offset(y: 2)
                    }
                    .offset(y: -18)
                    .allowsHitTesting(false)
                    .animation(.spring(response: 0.22, dampingFraction: 0.72), value: isMapMoving)
                }

                VStack {
                    HStack {
                        if locationMode == .custom {
                            Label("Pan map to position pin", systemImage: "arrow.up.and.down.and.arrow.left.and.right")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundColor(LahmColors.onPrimary)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 5)
                                .background(LahmColors.primary.opacity(0.92), in: Capsule())
                        }
                        Spacer()
                        Button {
                            isHybridMap.toggle()
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: isHybridMap ? "map.fill" : "globe.americas.fill")
                                    .font(.system(size: 11.5, weight: .semibold))
                                Text(isHybridMap ? "Map" : "Satellite")
                                    .font(.system(size: 11.5, weight: .semibold))
                            }
                            .foregroundColor(LahmColors.lightText)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 5)
                            .background(LahmColors.plaqueHeaderBar.opacity(0.88), in: Capsule())
                            .overlay(
                                Capsule().strokeBorder(LahmColors.accent.opacity(0.5), lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                    }
                    Spacer()
                }
                .padding(8)
            }
            .frame(height: locationMode == .custom ? 220 : 190)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(LahmColors.separator, lineWidth: 1)
            )

            // Map zoom / snap presets
            mapZoomControlsRow

            // 3-way placement selector
            HStack(spacing: 8) {
                quickPickChip(
                    title: "Use A (#\(firstMarker.id))",
                    isSelected: locationMode == .first
                ) {
                    locationMode = .first
                    coordinatesValid = true
                    focusMapOn(latitude: firstMarker.latitude, longitude: firstMarker.longitude, delta: Locations.shared.MARKER_ZOOM_DELTA)
                }
                quickPickChip(
                    title: "Use B (#\(secondMarker.id))",
                    isSelected: locationMode == .second
                ) {
                    locationMode = .second
                    coordinatesValid = true
                    focusMapOn(latitude: secondMarker.latitude, longitude: secondMarker.longitude, delta: Locations.shared.MARKER_ZOOM_DELTA)
                }
                quickPickChip(
                    title: "Adjust Pin",
                    isSelected: locationMode == .custom
                ) {
                    if locationMode != .custom {
                        let start = chosenLocation
                        customLatitude = start.lat
                        customLongitude = start.lng
                        coordinatesValid = true
                        locationMode = .custom
                        focusMapOn(latitude: start.lat, longitude: start.lng, delta: Locations.shared.MARKER_ZOOM_DELTA)
                    }
                }
            }

            // Coordinates + Copy
            HStack(spacing: 8) {
                Text(String(format: "%@: %.5f, %.5f", selectedPinLabel, chosenLocation.lat, chosenLocation.lng))
                    .font(.system(size: 11.5, design: .monospaced))
                    .foregroundColor(LahmColors.textSecondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
                Spacer(minLength: 4)
                Button {
                    copySelectedCoordinates()
                } label: {
                    Label(copiedCoordinates ? "Copied" : "Copy", systemImage: copiedCoordinates ? "checkmark" : "doc.on.doc")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(copiedCoordinates ? LahmColors.secondaryPin : LahmColors.primary)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 4)
                        .background(LahmColors.lightBackground, in: Capsule())
                        .overlay(Capsule().strokeBorder(LahmColors.separator, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }

            if locationMode == .custom {
                CoordinateInputFields(
                    latitude: customLatitude,
                    longitude: customLongitude,
                    disabled: isMerging,
                    onValidityChange: { coordinatesValid = $0 }
                ) { newLat, newLng in
                    customLatitude = newLat
                    customLongitude = newLng
                    scheduleCoordinateFocus(latitude: newLat, longitude: newLng)
                }
            }

            // One-tap Google Street View comparison buttons
            HStack(spacing: 8) {
                streetViewButton(title: "Street View A") {
                    openGoogleStreetView(latitude: firstMarker.latitude, longitude: firstMarker.longitude)
                }
                streetViewButton(title: "Street View B") {
                    openGoogleStreetView(latitude: secondMarker.latitude, longitude: secondMarker.longitude)
                }
                if locationMode == .custom {
                    streetViewButton(title: "Custom") {
                        openGoogleStreetView(latitude: customLatitude, longitude: customLongitude)
                    }
                }
            }

            // Live Apple Look Around preview for whichever pin is currently selected
            if let lookAroundScene {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        Image(systemName: "binoculars.fill")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundColor(LahmColors.primary)
                        Text("LOOK AROUND — \(selectedPinLabel.uppercased())")
                            .font(.system(size: 10.5, weight: .bold))
                            .tracking(0.6)
                            .foregroundColor(LahmColors.textSecondary)
                    }

                    Button {
                        showLookAroundViewer = true
                    } label: {
                        ZStack(alignment: .bottomTrailing) {
                            LookAroundPreview(initialScene: lookAroundScene)
                                .id(lookAroundSceneId)
                                .allowsHitTesting(false)

                            Label("Explore", systemImage: "arrow.up.left.and.arrow.down.right")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundColor(LahmColors.lightText)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(LahmColors.plaqueHeaderBar.opacity(0.86), in: Capsule())
                                .padding(8)
                        }
                        .frame(height: 132)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(LahmColors.separator, lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)
                    .lookAroundViewer(
                        isPresented: $showLookAroundViewer,
                        initialScene: lookAroundScene
                    )
                }
                .padding(.top, 2)
            }
        }
        .padding(14)
        .background(LahmColors.surfaceSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private func zoomPill(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 11.5, weight: .semibold))
                .foregroundColor(LahmColors.primary)
                .padding(.horizontal, 9)
                .padding(.vertical, 4)
                .background(LahmColors.lightBackground, in: Capsule())
                .overlay(Capsule().strokeBorder(LahmColors.separator, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func streetViewButton(title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                Image(systemName: "figure.walk.circle.fill")
                    .font(.system(size: 13, weight: .semibold))
                Text(title)
                    .font(.system(size: 12.5, weight: .semibold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
            }
            .foregroundColor(LahmColors.onPrimary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
            .background(LahmColors.primary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func focusMapOnBothPins() {
        let midLat = (firstMarker.latitude + secondMarker.latitude) / 2.0
        let midLng = (firstMarker.longitude + secondMarker.longitude) / 2.0
        let spanLat = max(0.004, abs(firstMarker.latitude - secondMarker.latitude) * 2.4)
        let spanLng = max(0.004, abs(firstMarker.longitude - secondMarker.longitude) * 2.4)
        suppressCameraTask?.cancel()
        suppressCenterPinUpdates = true
        let nudge = cameraNudgeSign * 1e-6
        cameraNudgeSign *= -1
        withAnimation(.easeInOut(duration: 0.28)) {
            cameraPosition = .region(MKCoordinateRegion(
                center: CLLocationCoordinate2D(latitude: midLat, longitude: midLng),
                span: MKCoordinateSpan(latitudeDelta: spanLat + nudge, longitudeDelta: spanLng + nudge)
            ))
        }
        suppressCameraTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 450_000_000)
            guard !Task.isCancelled else { return }
            suppressCenterPinUpdates = false
            isMapMoving = false
        }
    }

    private func focusMapOn(latitude: Double, longitude: Double, delta: Double) {
        suppressCameraTask?.cancel()
        suppressCenterPinUpdates = true
        let nudge = cameraNudgeSign * 1e-6
        cameraNudgeSign *= -1
        withAnimation(.easeInOut(duration: 0.28)) {
            cameraPosition = .region(MKCoordinateRegion(
                center: CLLocationCoordinate2D(latitude: latitude, longitude: longitude),
                span: MKCoordinateSpan(latitudeDelta: max(0.0002, delta + nudge), longitudeDelta: max(0.0002, delta + nudge))
            ))
        }
        suppressCameraTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 450_000_000)
            guard !Task.isCancelled else { return }
            suppressCenterPinUpdates = false
            isMapMoving = false
        }
    }

    private func scheduleCoordinateFocus(latitude: Double, longitude: Double) {
        coordinateFocusTask?.cancel()
        coordinateFocusTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 250_000_000)
            guard !Task.isCancelled else { return }
            focusMapOn(latitude: latitude, longitude: longitude, delta: Locations.shared.MARKER_ZOOM_DELTA)
        }
    }

    private func fetchLookAroundScene(latitude: Double, longitude: Double) async {
        let request = MKLookAroundSceneRequest(coordinate: CLLocationCoordinate2D(latitude: latitude, longitude: longitude))
        if let scene = try? await request.scene {
            guard !Task.isCancelled else { return }
            lookAroundScene = scene
            lookAroundSceneId = UUID()
        } else if !Task.isCancelled {
            lookAroundScene = nil
        }
    }

    private func copySelectedCoordinates() {
        UIPasteboard.general.string = String(format: "%.6f, %.6f", chosenLocation.lat, chosenLocation.lng)
        copiedCoordinates = true
        Task {
            try? await Task.sleep(for: .seconds(2))
            copiedCoordinates = false
        }
    }

    private func openGoogleStreetView(latitude: Double, longitude: Double) {
        let appUrlString = "comgooglemaps://?center=\(latitude),\(longitude)&mapmode=streetview"
        if let appUrl = URL(string: appUrlString), UIApplication.shared.canOpenURL(appUrl) {
            UIApplication.shared.open(appUrl)
            return
        }
        if let webUrl = URL(string: "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=\(latitude),\(longitude)") {
            UIApplication.shared.open(webUrl)
        }
    }

    private var detailsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            BrassKicker(text: "4. MERGED CONTENT")

            HStack(spacing: 8) {
                quickPickChip(title: "Name A", isSelected: name == firstMarker.name) {
                    name = firstMarker.name
                }
                quickPickChip(title: "Name B", isSelected: name == secondMarker.name) {
                    name = secondMarker.name
                }
            }

            FormGroup(
                label: "Name:",
                text: $name,
                disabled: isMerging
            )

            MarkerTypeSelector(selectedType: $markerType, disabled: isMerging)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    quickPickChip(title: "Desc A", isSelected: descriptionText == firstMarker.description_) {
                        descriptionText = firstMarker.description_
                    }
                    quickPickChip(title: "Desc B", isSelected: descriptionText == secondMarker.description_) {
                        descriptionText = secondMarker.description_
                    }
                    quickPickChip(title: "Combine Both", isSelected: false) {
                        let a = firstMarker.description_.trimmingCharacters(in: .whitespacesAndNewlines)
                        let b = secondMarker.description_.trimmingCharacters(in: .whitespacesAndNewlines)
                        if a.isEmpty {
                            descriptionText = b
                        } else if b.isEmpty || a == b {
                            descriptionText = a
                        } else {
                            descriptionText = "\(a)\n\n\(b)"
                        }
                    }
                }
            }
            .padding(.top, 4)

            FormGroup(
                label: "Description:",
                text: $descriptionText,
                multiline: true,
                disabled: isMerging
            )

            Toggle(isOn: $isApproved) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Approved")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)
                    Text("Publish merged marker to the public map")
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary)
                }
            }
            .tint(LahmColors.goGreen)
            .disabled(isMerging)
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(LahmColors.separator, lineWidth: 1)
            )
            .padding(.top, 4)
        }
        .padding(14)
        .background(LahmColors.surfaceSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    @ViewBuilder
    private var mapZoomControlsRow: some View {
        HStack(spacing: 6) {
            if locationMode == .custom {
                Text("Snap to:")
                    .font(.system(size: 11.5, weight: .semibold))
                    .foregroundColor(LahmColors.textSecondary)
                zoomPill("Pin A") {
                    customLatitude = firstMarker.latitude
                    customLongitude = firstMarker.longitude
                    coordinatesValid = true
                    focusMapOn(latitude: firstMarker.latitude, longitude: firstMarker.longitude, delta: Locations.shared.MARKER_ZOOM_DELTA)
                }
                zoomPill("Pin B") {
                    customLatitude = secondMarker.latitude
                    customLongitude = secondMarker.longitude
                    coordinatesValid = true
                    focusMapOn(latitude: secondMarker.latitude, longitude: secondMarker.longitude, delta: Locations.shared.MARKER_ZOOM_DELTA)
                }
            } else {
                Text("Zoom:")
                    .font(.system(size: 11.5, weight: .semibold))
                    .foregroundColor(LahmColors.textSecondary)
                zoomPill("Both") {
                    focusMapOnBothPins()
                }
                zoomPill("Pin A") {
                    focusMapOn(latitude: firstMarker.latitude, longitude: firstMarker.longitude, delta: Locations.shared.MARKER_ZOOM_DELTA)
                }
                zoomPill("Pin B") {
                    focusMapOn(latitude: secondMarker.latitude, longitude: secondMarker.longitude, delta: Locations.shared.MARKER_ZOOM_DELTA)
                }
            }
            Spacer()
        }
    }

    private func quickPickChip(title: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 12, weight: .semibold))
                .foregroundColor(isSelected ? LahmColors.onPrimary : LahmColors.primary)
                .padding(.horizontal, 11)
                .padding(.vertical, 6)
                .background(
                    isSelected ? LahmColors.primary : LahmColors.lightBackground,
                    in: Capsule()
                )
                .overlay(
                    Capsule().strokeBorder(isSelected ? LahmColors.primary : LahmColors.separator, lineWidth: 1)
                )
        }
        .buttonStyle(.plain)
    }

    private func togglePhotoSelection(_ guid: String) {
        if selectedPhotoGuids.contains(guid) {
            selectedPhotoGuids.remove(guid)
            if primaryPhotoGuid == guid {
                primaryPhotoGuid = allPhotos.first(where: { selectedPhotoGuids.contains($0.entry.guid) })?.entry.guid
            }
        } else {
            selectedPhotoGuids.insert(guid)
            if primaryPhotoGuid == nil {
                primaryPhotoGuid = guid
            }
        }
    }

    private func performMerge() async {
        error = ""
        isMerging = true
        defer { isMerging = false }

        let orderedKept = allPhotos
            .map { $0.entry.guid }
            .filter { selectedPhotoGuids.contains($0) }

        let request = MergeMarkersRequestDto(
            sourceMarkerId: deletedMarker.id,
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            description: descriptionText.trimmingCharacters(in: .whitespacesAndNewlines),
            latitude: chosenLocation.lat,
            longitude: chosenLocation.lng,
            type: markerType,
            isApproved: isApproved,
            keepPhotoGuids: orderedKept,
            primaryPhotoGuid: primaryPhotoGuid
        )

        do {
            let merged = try await appState.container.moderationApi.mergeMarkers(
                targetMarkerId: survivingMarker.id,
                request: request
            )
            appState.showToast("Merged #\(deletedMarker.id) into #\(survivingMarker.id).")
            onMerged(merged)
            onDismiss()
        } catch {
            self.error = error.localizedDescription.isEmpty
                ? "Failed to merge markers. Please try again."
                : error.localizedDescription
        }
    }
}

private struct MergePhotoLightbox: View {
    let urlString: String
    let caption: String
    let onDismiss: () -> Void
    @Environment(\.dismiss) private var dismiss

    private func close() {
        onDismiss()
        dismiss()
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let url = URL(string: urlString) {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let image):
                        image
                            .resizable()
                            .scaledToFit()
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                    case .failure:
                        VStack(spacing: 8) {
                            Image(systemName: "photo.badge.exclamationmark")
                                .font(.system(size: 32))
                                .foregroundColor(.white.opacity(0.7))
                            Text("Could not load photo.")
                                .foregroundColor(.white.opacity(0.7))
                        }
                    default:
                        ProgressView().tint(.white)
                    }
                }
            }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            HStack {
                Text(caption)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(.white.opacity(0.85))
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
