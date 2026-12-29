import SwiftUI
import MapKit
import Shared

struct MergeDestination: Identifiable {
    let id = UUID()
    let first: MarkerDto
    let second: MarkerDto
}

struct MergeMarkersView: View {
    @EnvironmentObject var appState: AppState
    let firstMarker: MarkerDto
    let secondMarker: MarkerDto
    let onMerged: (MarkerDto) -> Void
    let onDismiss: () -> Void

    @State private var keepFirst: Bool
    @State private var useFirstLocation: Bool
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
        _useFirstLocation = State(initialValue: defaultKeepFirst)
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
        useFirstLocation
            ? (firstMarker.latitude, firstMarker.longitude)
            : (secondMarker.latitude, secondMarker.longitude)
    }

    private var canSubmit: Bool {
        !isMerging && !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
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
            BrassKicker(text: "3. PIN LOCATION")

            Map(position: $cameraPosition, interactionModes: []) {
                Annotation("A (#\(firstMarker.id))", coordinate: firstMarker.coordinate, anchor: .bottom) {
                    VStack(spacing: 2) {
                        Text("A")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 1.5)
                            .background(useFirstLocation ? LahmColors.primary : Color.gray, in: Capsule())
                        MarkerIconPlaque(type: firstMarker.type, size: useFirstLocation ? 28 : 22)
                            .opacity(useFirstLocation ? 1.0 : 0.65)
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
                            .background(!useFirstLocation ? LahmColors.primary : Color.gray, in: Capsule())
                        MarkerIconPlaque(type: secondMarker.type, size: !useFirstLocation ? 28 : 22)
                            .opacity(!useFirstLocation ? 1.0 : 0.65)
                    }
                }
                .annotationTitles(.hidden)
            }
            .frame(height: 170)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(LahmColors.separator, lineWidth: 1)
            )

            HStack(spacing: 8) {
                quickPickChip(
                    title: "Use A (#\(firstMarker.id))",
                    isSelected: useFirstLocation
                ) {
                    useFirstLocation = true
                }
                quickPickChip(
                    title: "Use B (#\(secondMarker.id))",
                    isSelected: !useFirstLocation
                ) {
                    useFirstLocation = false
                }
            }

            Text(String(format: "Selected pin: %.5f, %.5f", chosenLocation.lat, chosenLocation.lng))
                .font(.system(size: 12, design: .monospaced))
                .foregroundColor(LahmColors.textSecondary)
        }
        .padding(14)
        .background(LahmColors.surfaceSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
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
