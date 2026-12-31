import MapKit
import PhotosUI
import SwiftUI
import UIKit
import Shared

private struct AdminEditablePhoto: Identifiable, Equatable {
    let guid: String
    let url: String
    var id: String { guid }
}

private struct AdminZoomedPhoto: Identifiable {
    let id = UUID()
    let urlString: String
}

struct AdminScreen: View {
    @EnvironmentObject private var appState: AppState
    let destination: AdminDestination
    var onMarkerMutated: (() -> Void)? = nil
    let onDismiss: () -> Void

    @State private var marker: MarkerDto? = nil
    @State private var isLoading = true
    @State private var isSubmitting = false
    @State private var isDeleting = false
    @State private var priorRejections: [PriorRejectionMatchDto] = []
    @State private var inspectingRejection: AdminDestination?
    @State private var showRejectSheet = false
    @State private var showDeleteConfirm = false
    @State private var showDeleteReasonSheet = false
    @State private var error = ""

    @State private var name = ""
    @State private var descriptionText = ""
    @State private var markerType: MarkerType = .official
    @State private var isApproved = false
    @State private var latitude: Double = 0
    @State private var longitude: Double = 0
    @State private var originalLatitude: Double = 0
    @State private var originalLongitude: Double = 0
    @State private var isHybridMap = false
    @State private var isAdjustingPin = false
    @State private var isMapMoving = false
    @State private var suppressCenterPinUpdates = false
    @State private var coordinatesValid = true
    @State private var copiedCoordinates = false
    @State private var lookAroundScene: MKLookAroundScene? = nil
    @State private var lookAroundSceneId = UUID()
    @State private var showLookAroundViewer = false
    @State private var coordinateFocusTask: Task<Void, Never>? = nil
    @State private var suppressCameraTask: Task<Void, Never>? = nil
    @State private var cameraNudgeSign: Double = 1
    @State private var cameraPosition: MapCameraPosition = .region(Locations.shared.defaultRegion.mkRegion)

    // Duplicate detection & on-device OCR / AI
    @State private var nearbyApprovedMarkers: [MarkerDto] = []
    @State private var serverDuplicateCandidates: [DuplicateCandidate]? = nil
    @State private var dismissedCandidateIds: Set<Int32> = []
    @State private var isDismissingDuplicates = false
    @State private var mergingDestination: MergeDestination? = nil
    @State private var expandedDuplicateId: Int32? = nil
    @State private var duplicateVerdicts: [Int32: SemanticDuplicateVerdict] = [:]
    @State private var judgingDuplicateIds: Set<Int32> = []
    @State private var isScanningOcr = false
    @State private var ocrError = ""
    @State private var ocrResult: PlaqueOcrResult? = nil
    @State private var isCleaningOcrWithAi = false
    @State private var ocrCleanedWithAi = false
    @FocusState private var isDescriptionFocused: Bool
    @State private var descriptionScrollTask: Task<Void, Never>?

    // Inline photo manager & pending community photos
    @State private var editablePhotos: [AdminEditablePhoto] = []
    @State private var initialApprovedPhotoGuids: [String] = []
    @State private var primaryPhotoGuid: String? = nil
    @State private var newlyUploadedGuids: Set<String> = []
    @State private var localUploadedThumbnails: [String: UIImage] = [:]
    @State private var didSave = false
    @State private var isUploadingAdminPhotos = false
    @State private var showPhotoSourceDialog = false
    @State private var showPhotoLibraryPicker = false
    @State private var showPhotoCameraPicker = false
    @State private var showCameraUnavailableAlert = false
    @State private var adminPickerItems: [PhotosPickerItem] = []

    @State private var pendingPhotos: [PendingPhotoDto] = []
    @State private var busyPendingPhotoIds: Set<Int32> = []
    @State private var pendingPhotoToReject: PendingPhotoDto? = nil
    @State private var zoomedPhoto: AdminZoomedPhoto? = nil

    private var canManagePhotos: Bool {
        destination.isModeratorSession && appState.authSession.user?.isModerator == true
    }

    private var currentPhotoUrls: [String] {
        editablePhotos.map(\.url)
    }

    private var currentCoordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }

    private var duplicateCandidates: [DuplicateCandidate] {
        guard let marker else { return [] }
        if let serverCandidates = serverDuplicateCandidates {
            return serverCandidates.filter { !dismissedCandidateIds.contains($0.marker.id) }
        }
        return DuplicateDetector.shared.findCandidatesForMarker(
            targetId: marker.id,
            targetName: name,
            targetDescription: descriptionText,
            targetLatitude: latitude,
            targetLongitude: longitude,
            approvedMarkers: nearbyApprovedMarkers.filter { !dismissedCandidateIds.contains($0.id) },
            ocrText: ocrResult?.rawText,
            maxProximityMeters: 300.0,
            maxResults: 5
        )
    }

    private var hasMovedPin: Bool {
        abs(latitude - originalLatitude) > 0.000001 || abs(longitude - originalLongitude) > 0.000001
    }

    private var formattedCoordinates: String {
        String(format: "%.5f, %.5f", latitude, longitude)
    }

    var body: some View {
        VStack(spacing: 0) {
            // Deep cast-bronze header bar with always-visible Save action
            ZStack {
                HStack {
                    Button {
                        cleanupUnsavedUploads()
                        onDismiss()
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "chevron.left")
                                .font(.system(size: 16, weight: .semibold))
                            Text("Back")
                                .font(.system(size: 16, weight: .medium))
                        }
                        .foregroundColor(LahmColors.lightText.opacity(isSubmitting || isDeleting ? 0.45 : 1.0))
                    }
                    .buttonStyle(.plain)
                    .disabled(isSubmitting || isDeleting)

                    Spacer()

                    let canSave = !isSubmitting && !isDeleting && !isLoading && !isUploadingAdminPhotos && busyPendingPhotoIds.isEmpty && marker != nil && coordinatesValid
                    Button {
                        dismissActiveKeyboard()
                        Task { await submit() }
                    } label: {
                        Text(isSubmitting ? "Saving..." : "Save")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(canSave ? Color(hex: 0x17120D) : LahmColors.lightText.opacity(0.45))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 6)
                            .background(
                                canSave ? LahmColors.accent : LahmColors.lightText.opacity(0.16),
                                in: Capsule()
                            )
                    }
                    .buttonStyle(.plain)
                    .disabled(!canSave)
                    .accessibilityIdentifier(TestIds.shared.ADMIN_SUBMIT_BUTTON)
                }

                VStack(spacing: 1) {
                    BrassKicker(text: destination.isModeratorSession ? "MODERATOR REVIEW" : "ADMIN REVIEW")
                    Text("Edit Marker")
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
                LahmAlert(text: error) {
                    error = ""
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier(TestIds.shared.ADMIN_ERROR_ALERT)
            }

            ScrollViewReader { scrollProxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                        if isLoading {
                            VStack(spacing: 12) {
                                ProgressView()
                                    .scaleEffect(1.3)
                                    .tint(LahmColors.primary)
                                Text("Loading marker...")
                                    .font(.system(size: 14, weight: .medium))
                                    .foregroundColor(LahmColors.textSecondary)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.top, 80)
                        } else if let marker {
                            VStack(alignment: .leading, spacing: 10) {
                                ZStack {
                                    Map(position: $cameraPosition) {
                                        ForEach(nearbyApprovedMarkers.filter { $0.id != marker.id }, id: \.id) { existing in
                                            Annotation(existing.name, coordinate: existing.coordinate, anchor: .bottom) {
                                                MarkerIconPlaque(type: existing.type, size: 22)
                                                    .opacity(0.72)
                                            }
                                            .annotationTitles(.hidden)
                                        }

                                        if !isAdjustingPin {
                                            Annotation(name, coordinate: currentCoordinate, anchor: .bottom) {
                                                PlaqueMapPin(type: markerType, isSelected: true)
                                            }
                                            .annotationTitles(.hidden)
                                        }
                                    }
                                    .mapStyle(
                                        isHybridMap
                                            ? .hybrid(elevation: .flat)
                                            : .standard(elevation: .flat)
                                    )
                                    .onMapCameraChange(frequency: .continuous) { context in
                                        guard isAdjustingPin && !suppressCenterPinUpdates else { return }
                                        if !isMapMoving {
                                            isMapMoving = true
                                            dismissActiveKeyboard()
                                        }
                                        let center = context.region.center
                                        if abs(center.latitude - latitude) > 1e-6 || abs(center.longitude - longitude) > 1e-6 {
                                            latitude = center.latitude
                                            longitude = center.longitude
                                        }
                                    }
                                    .onMapCameraChange(frequency: .onEnd) { context in
                                        guard isAdjustingPin && !suppressCenterPinUpdates else { return }
                                        if isMapMoving {
                                            isMapMoving = false
                                            UIImpactFeedbackGenerator(style: .light).impactOccurred()
                                        }
                                        let center = context.region.center
                                        if abs(center.latitude - latitude) > 1e-6 || abs(center.longitude - longitude) > 1e-6 {
                                            latitude = center.latitude
                                            longitude = center.longitude
                                        }
                                    }
                                    .frame(height: 240)
                                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                                            .strokeBorder(
                                                isAdjustingPin ? LahmColors.primary : LahmColors.accent.opacity(0.65),
                                                lineWidth: isAdjustingPin ? 2 : 1.5
                                            )
                                    )

                                    if isAdjustingPin {
                                        CenteredTargetMapPin(type: markerType, isMoving: isMapMoving)
                                    }

                                    // Top overlays: Adjust hint (leading) + Satellite/Map toggle (trailing)
                                    VStack {
                                        HStack {
                                            if isAdjustingPin {
                                                Label("Move map to position pin", systemImage: "hand.draw.fill")
                                                    .font(.system(size: 11.5, weight: .semibold))
                                                    .foregroundColor(LahmColors.onPrimary)
                                                    .padding(.horizontal, 10)
                                                    .padding(.vertical, 6)
                                                    .background(LahmColors.primary.opacity(0.92), in: Capsule())
                                                    .shadow(color: .black.opacity(0.2), radius: 4, y: 2)
                                            }

                                            Spacer()

                                            Button {
                                                withAnimation(.easeInOut(duration: 0.2)) {
                                                    isHybridMap.toggle()
                                                }
                                            } label: {
                                                Label(
                                                    isHybridMap ? "Map" : "Satellite",
                                                    systemImage: isHybridMap ? "map" : "globe.americas.fill"
                                                )
                                                .font(.system(size: 12, weight: .semibold))
                                                .foregroundColor(LahmColors.lightText)
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 6)
                                                .background(LahmColors.plaqueHeaderBar.opacity(0.88), in: Capsule())
                                                .overlay(
                                                    Capsule()
                                                        .strokeBorder(LahmColors.accent.opacity(0.5), lineWidth: 1)
                                                )
                                            }
                                            .buttonStyle(.plain)
                                            .accessibilityLabel(isHybridMap ? "Switch to standard map" : "Switch to satellite map")
                                        }
                                        Spacer()
                                        HStack {
                                            Spacer()
                                            LocationNavigationButton(
                                                latitude: latitude,
                                                longitude: longitude,
                                                size: 50
                                            )
                                        }
                                    }
                                    .padding(10)
                                }

                                // Location Verification Bar: coordinates + Copy/Reset + Street View + Adjust Pin
                                VStack(alignment: .leading, spacing: 10) {
                                    VStack(alignment: .leading, spacing: 6) {
                                        HStack(spacing: 6) {
                                            Image(systemName: "mappin.and.ellipse")
                                                .font(.system(size: 12.5, weight: .semibold))
                                                .foregroundColor(LahmColors.primary)

                                            Text(formattedCoordinates)
                                                .font(.system(size: 12.5, weight: .medium, design: .monospaced))
                                                .foregroundColor(LahmColors.textPrimary)
                                                .lineLimit(1)
                                                .minimumScaleFactor(0.85)

                                            if hasMovedPin {
                                                Text("Moved")
                                                    .font(.system(size: 10.5, weight: .bold))
                                                    .foregroundColor(LahmColors.primary)
                                                    .padding(.horizontal, 7)
                                                    .padding(.vertical, 2)
                                                    .background(LahmColors.accent.opacity(0.24), in: Capsule())
                                                    .fixedSize(horizontal: true, vertical: false)
                                            }

                                            Spacer(minLength: 4)
                                        }

                                        HStack(spacing: 8) {
                                            Button {
                                                copyCoordinates()
                                            } label: {
                                                Label(
                                                    copiedCoordinates ? "Copied" : "Copy Coords",
                                                    systemImage: copiedCoordinates ? "checkmark" : "doc.on.doc"
                                                )
                                                .font(.system(size: 12, weight: .semibold))
                                                .foregroundColor(copiedCoordinates ? LahmColors.secondaryPin : LahmColors.primary)
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 5)
                                                .background(LahmColors.surfaceSecondary, in: Capsule())
                                            }
                                            .buttonStyle(.plain)
                                            .fixedSize(horizontal: true, vertical: false)

                                            if hasMovedPin {
                                                Button {
                                                    resetPinLocation()
                                                } label: {
                                                    Label("Reset Pin", systemImage: "arrow.uturn.backward")
                                                        .font(.system(size: 12, weight: .semibold))
                                                        .foregroundColor(LahmColors.textSecondary)
                                                        .padding(.horizontal, 10)
                                                        .padding(.vertical, 5)
                                                        .background(LahmColors.surfaceSecondary, in: Capsule())
                                                }
                                                .buttonStyle(.plain)
                                                .fixedSize(horizontal: true, vertical: false)
                                            }

                                            Spacer(minLength: 0)
                                        }
                                    }

                                    HStack(spacing: 8) {
                                        Button {
                                            openGoogleStreetView(latitude: latitude, longitude: longitude)
                                        } label: {
                                            HStack(spacing: 6) {
                                                Image(systemName: "figure.walk.circle.fill")
                                                    .font(.system(size: 14, weight: .semibold))
                                                Text("Street View")
                                                    .font(.system(size: 13.5, weight: .semibold))
                                            }
                                            .foregroundColor(LahmColors.onPrimary)
                                            .frame(maxWidth: .infinity)
                                            .padding(.vertical, 9)
                                            .background(LahmColors.primary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        }
                                        .buttonStyle(.plain)

                                        Button {
                                            withAnimation(.easeInOut(duration: 0.2)) {
                                                isAdjustingPin.toggle()
                                            }
                                            if isAdjustingPin {
                                                focusMapOn(
                                                    latitude: latitude,
                                                    longitude: longitude,
                                                    delta: Locations.shared.MARKER_ZOOM_DELTA
                                                )
                                            } else {
                                                isMapMoving = false
                                                coordinatesValid = true
                                                dismissActiveKeyboard()
                                            }
                                        } label: {
                                            HStack(spacing: 6) {
                                                Image(systemName: isAdjustingPin ? "checkmark.circle.fill" : "mappin.and.ellipse.circle")
                                                    .font(.system(size: 14, weight: .semibold))
                                                Text(isAdjustingPin ? "Done Moving" : "Adjust Pin")
                                                    .font(.system(size: 13.5, weight: .semibold))
                                            }
                                            .foregroundColor(isAdjustingPin ? LahmColors.onPrimary : LahmColors.primary)
                                            .frame(maxWidth: .infinity)
                                            .padding(.vertical, 9)
                                            .background(
                                                isAdjustingPin ? LahmColors.secondaryPin : LahmColors.surfaceSecondary,
                                                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                                            )
                                            .overlay(
                                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                                    .strokeBorder(
                                                        isAdjustingPin ? Color.clear : LahmColors.separator,
                                                        lineWidth: 1
                                                    )
                                            )
                                        }
                                        .buttonStyle(.plain)
                                        .disabled(isSubmitting || isDeleting || (isAdjustingPin && !coordinatesValid))
                                    }

                                    if isAdjustingPin {
                                        VStack(alignment: .leading, spacing: 6) {
                                            Text("Move the map above to position the pin, or enter coordinates below.")
                                                .font(.system(size: 12.5))
                                                .foregroundColor(LahmColors.textSecondary)

                                            CoordinateInputFields(
                                                latitude: latitude,
                                                longitude: longitude,
                                                disabled: isSubmitting || isDeleting,
                                                onValidityChange: { coordinatesValid = $0 }
                                            ) { newLat, newLng in
                                                latitude = newLat
                                                longitude = newLng
                                                scheduleCoordinateFocus(latitude: newLat, longitude: newLng)
                                            }
                                        }
                                        .padding(.top, 2)
                                    }
                                }
                                .padding(12)
                                .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                                )

                                // Native Apple Look Around preview (shown automatically when street imagery exists)
                                if let lookAroundScene {
                                    VStack(alignment: .leading, spacing: 6) {
                                        HStack(spacing: 6) {
                                            Image(systemName: "binoculars.fill")
                                                .font(.system(size: 11.5, weight: .semibold))
                                                .foregroundColor(LahmColors.primary)
                                            Text("APPLE LOOK AROUND — TAP TO EXPLORE")
                                                .font(.system(size: 10.5, weight: .bold))
                                                .tracking(0.8)
                                                .foregroundColor(LahmColors.textSecondary)
                                        }
                                        .padding(.horizontal, 2)

                                        Button {
                                            showLookAroundViewer = true
                                        } label: {
                                            ZStack(alignment: .bottomTrailing) {
                                                LookAroundPreview(initialScene: lookAroundScene)
                                                    .id(lookAroundSceneId)
                                                    .allowsHitTesting(false)

                                                Label("Explore", systemImage: "arrow.up.left.and.arrow.down.right")
                                                    .font(.system(size: 11.5, weight: .semibold))
                                                    .foregroundColor(LahmColors.lightText)
                                                    .padding(.horizontal, 9)
                                                    .padding(.vertical, 5)
                                                    .background(LahmColors.plaqueHeaderBar.opacity(0.86), in: Capsule())
                                                    .padding(8)
                                            }
                                            .frame(height: 150)
                                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                            .overlay(
                                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                                            )
                                        }
                                        .buttonStyle(.plain)
                                        .lookAroundViewer(
                                            isPresented: $showLookAroundViewer,
                                            initialScene: lookAroundScene
                                        )
                                    }
                                }
                            }

                            if destination.isModeratorSession && (marker.isRejected || (marker.isPendingReview && marker.resubmittedAt != nil)) {
                                VStack(alignment: .leading, spacing: 6) {
                                    LahmCardBadge(text: marker.isRejected ? "Rejected" : "Resubmitted for review")
                                    if let note = marker.rejectionReason {
                                        Text(note).font(.subheadline).foregroundColor(LahmColors.textPrimary)
                                    }
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(12).background(LahmColors.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 12))
                            }
                            let candidates = duplicateCandidates
                            if editablePhotos.isEmpty || !candidates.isEmpty || !priorRejections.isEmpty {
                                consolidatedWarningsCard(
                                    missingPhoto: editablePhotos.isEmpty,
                                    candidates: candidates
                                )
                            }

                            let photoUrls = currentPhotoUrls
                            if !photoUrls.isEmpty {
                                PhotoCarousel(photoUrls: photoUrls, height: 240)
                            }

                            if canManagePhotos {
                                inlinePhotoManagerCard

                                if !pendingPhotos.isEmpty {
                                    inlinePendingPhotosCard
                                }
                            }

                            verificationToolsRow(photoUrls: photoUrls)

                            if !ocrError.isEmpty {
                                LahmAlert(text: ocrError) {
                                    ocrError = ""
                                }
                            }

                            if let ocrResult {
                                ocrResultCard(ocrResult)
                            }

                            MarkerTypeSelector(selectedType: $markerType, disabled: isSubmitting)

                            FormGroup(
                                label: "Name:",
                                text: $name,
                                disabled: isSubmitting,
                                testId: TestIds.shared.MARKER_NAME_INPUT
                            )

                            FormGroup(
                                label: "Description:",
                                text: $descriptionText,
                                multiline: true,
                                disabled: isSubmitting,
                                testId: TestIds.shared.MARKER_DESCRIPTION_INPUT
                            )
                            .focused($isDescriptionFocused)
                            .id("admin_description_field")

                            if !marker.isRejected {
                                Toggle(isOn: $isApproved) {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("Approved")
                                            .font(.system(size: 15, weight: .semibold))
                                            .foregroundColor(LahmColors.textPrimary)
                                        Text("Publish this marker to the public map")
                                            .font(.system(size: 12.5))
                                            .foregroundColor(LahmColors.textSecondary)
                                    }
                                }
                                .tint(LahmColors.goGreen)
                                .disabled(isSubmitting)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 12)
                                .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                                )
                                .padding(.top, 6)
                                .accessibilityIdentifier(TestIds.shared.ADMIN_APPROVED_SWITCH)
                            }

                            VStack(spacing: 10) {
                                LahmButton(
                                    title: isSubmitting ? "Submitting..." : marker.isRejected ? "Save & Approve" : "Submit",
                                    color: LahmColors.primary,
                                    style: .solid,
                                    fullWidth: true,
                                    disabled: isSubmitting || isDeleting || isLoading || isUploadingAdminPhotos || !coordinatesValid
                                ) {
                                    dismissActiveKeyboard()
                                    Task { await submit() }
                                }

                                if destination.isModeratorSession {
                                    if marker.isPendingReview {
                                        LahmButton(title: "Reject", color: LahmColors.alert, style: .tonal,
                                                   fullWidth: true, disabled: isSubmitting || isDeleting || isUploadingAdminPhotos,
                                                   testId: TestIds.shared.MODERATION_REJECT_BUTTON) {
                                            showRejectSheet = true
                                        }
                                    }
                                    let canDelete = !marker.isApproved || appState.authSession.isAdmin
                                    if canDelete && (marker.isRejected || marker.isPendingReview) {
                                        Button("Delete Permanently", role: .destructive) { showDeleteConfirm = true }
                                            .font(.subheadline)
                                            .frame(minHeight: 44)
                                            .foregroundColor(LahmColors.alert)
                                            .disabled(isSubmitting || isDeleting || isUploadingAdminPhotos)
                                            .accessibilityIdentifier(TestIds.shared.MODERATION_DELETE_PERMANENTLY_BUTTON)
                                    } else if canDelete {
                                        LahmButton(
                                            title: isDeleting ? "Deleting..." : "Delete Marker",
                                            color: LahmColors.alert,
                                            style: .tonal,
                                            systemImage: "trash",
                                            fullWidth: true,
                                            disabled: isSubmitting || isDeleting || isLoading
                                        ) {
                                            if marker.hasSubmitter {
                                                showDeleteReasonSheet = true
                                            } else {
                                                showDeleteConfirm = true
                                            }
                                        }
                                    }
                                }
                            }
                            .padding(.top, 10)
                        }
                    }
                .padding(.horizontal, 18)
                .padding(.top, 18)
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
            .onChange(of: isDescriptionFocused) { _, focused in
                descriptionScrollTask?.cancel()
                guard focused else { return }
                descriptionScrollTask = Task { @MainActor in
                    try? await Task.sleep(for: .milliseconds(160))
                    guard !Task.isCancelled else { return }
                    withAnimation(.easeOut(duration: 0.22)) {
                        scrollProxy.scrollTo("admin_description_field", anchor: .center)
                    }
                    try? await Task.sleep(for: .milliseconds(220))
                    guard !Task.isCancelled else { return }
                    withAnimation(.easeOut(duration: 0.2)) {
                        scrollProxy.scrollTo("admin_description_field", anchor: .center)
                    }
                }
            }
            }
        }
        .overlay(alignment: .bottom) {
            ToastBanner(message: appState.toastMessage)
                .padding(.bottom, 16)
                .animation(.easeInOut(duration: 0.2), value: appState.toastMessage)
        }
        .task(id: destination.id) {
            await loadMarker()
        }
        .task(id: "\(latitude),\(longitude)") {
            guard marker != nil else { return }
            await fetchLookAroundScene(latitude: latitude, longitude: longitude)
        }
        .task(id: "\(marker?.id ?? -1)-\(Int(latitude * 250))-\(Int(longitude * 250))-\(ocrResult?.rawText.hashValue ?? 0)") {
            guard let marker else { return }
            await loadNearbyApprovedMarkers(markerId: marker.id, latitude: latitude, longitude: longitude, searchName: name)
        }
        .fullScreenCover(item: $mergingDestination) { dest in
            MergeMarkersView(
                firstMarker: dest.first,
                secondMarker: dest.second,
                photosBaseUrl: appState.container.config.photosUrl,
                onMerged: { _ in
                    onMarkerMutated?()
                    onDismiss()
                },
                onDismiss: {
                    mergingDestination = nil
                }
            )
            .environmentObject(appState)
        }
        .fullScreenCover(item: $inspectingRejection) { target in
            AdminScreen(destination: target, onMarkerMutated: {
                onMarkerMutated?()
                Task { await loadPriorRejections() }
            }, onDismiss: { inspectingRejection = nil })
        }
        .sheet(isPresented: $showRejectSheet) {
            DeleteMarkerReasonSheet(rejecting: true, markerId: destination.markerId, markerName: name,
                submitterDisplayName: marker?.submittedByDisplayName,
                onConfirmDelete: { note in
                    showRejectSheet = false
                    Task { await rejectMarker(note: note) }
                }, onCancel: { showRejectSheet = false })
                .presentationDetents([.medium, .large])
        }
        .alert("Delete Marker?", isPresented: $showDeleteConfirm) {
            Button("Delete", role: .destructive) {
                Task { await deleteMarker(reason: nil) }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("This will permanently remove \"\(name.isEmpty ? "this marker" : name)\" (#\(destination.markerId)) and cannot be undone.")
        }
        .sheet(isPresented: $showDeleteReasonSheet) {
            DeleteMarkerReasonSheet(
                markerId: destination.markerId,
                markerName: name.isEmpty ? "this marker" : name,
                submitterDisplayName: marker?.submittedByDisplayName,
                onConfirmDelete: { reason in
                    showDeleteReasonSheet = false
                    Task { await deleteMarker(reason: reason) }
                },
                onCancel: {
                    showDeleteReasonSheet = false
                }
            )
            .presentationDetents([.medium])
        }
        .confirmationDialog(
            "Add Marker Photo",
            isPresented: $showPhotoSourceDialog,
            titleVisibility: .visible
        ) {
            Button("Camera Roll") {
                showPhotoLibraryPicker = true
            }
            Button("Take Photo") {
                if UIImagePickerController.isSourceTypeAvailable(.camera) {
                    showPhotoCameraPicker = true
                } else {
                    showCameraUnavailableAlert = true
                }
            }
            Button("Cancel", role: .cancel) {}
        }
        .photosPicker(
            isPresented: $showPhotoLibraryPicker,
            selection: $adminPickerItems,
            maxSelectionCount: max(1, PhotoUploadStore.maxPhotos - editablePhotos.count),
            matching: .images
        )
        .onChange(of: adminPickerItems) { _, newItems in
            guard !newItems.isEmpty else { return }
            let itemsToUpload = newItems
            adminPickerItems = []
            Task { await uploadPickedAdminPhotos(items: itemsToUpload) }
        }
        .fullScreenCover(isPresented: $showPhotoCameraPicker) {
            CameraPickerView { image in
                Task { await uploadCameraAdminPhoto(image) }
            }
            .ignoresSafeArea()
        }
        .alert("Camera Unavailable", isPresented: $showCameraUnavailableAlert) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Camera access is not available on this device.")
        }
        .fullScreenCover(item: $zoomedPhoto) { item in
            FullScreenPhotoViewer(image: nil, url: URL(string: item.urlString)) {
                zoomedPhoto = nil
            }
        }
        .alert(
            "Reject Photo?",
            isPresented: Binding(
                get: { pendingPhotoToReject != nil && pendingPhotoToReject?.hasSubmitter != true },
                set: { if !$0 { pendingPhotoToReject = nil } }
            )
        ) {
            Button("Reject", role: .destructive) {
                if let target = pendingPhotoToReject {
                    pendingPhotoToReject = nil
                    Task { await rejectPendingPhoto(target, reason: nil) }
                }
            }
            Button("Cancel", role: .cancel) {
                pendingPhotoToReject = nil
            }
        } message: {
            Text("Remove this submitted photo? This cannot be undone.")
        }
        .sheet(
            isPresented: Binding(
                get: { pendingPhotoToReject?.hasSubmitter == true },
                set: { if !$0 { pendingPhotoToReject = nil } }
            )
        ) {
            if let target = pendingPhotoToReject {
                RejectPhotoReasonSheet(
                    markerName: name.isEmpty ? "Marker #\(destination.markerId)" : name,
                    submitterDisplayName: target.submittedByDisplayName,
                    onConfirmReject: { reason in
                        pendingPhotoToReject = nil
                        Task { await rejectPendingPhoto(target, reason: reason) }
                    },
                    onCancel: {
                        pendingPhotoToReject = nil
                    }
                )
                .presentationDetents([.medium])
            }
        }
        .onDisappear {
            cleanupUnsavedUploads()
        }
    }

    private func loadMarker() async {
        isLoading = true
        error = ""
        do {
            let loaded: MarkerDto
            if destination.isModeratorSession {
                loaded = try await appState.container.moderationApi.getMarkerById(markerId: destination.markerId)
            } else {
                loaded = try await appState.container.api.getMarkerById(id: destination.markerId, otp: destination.otp)
            }
            marker = loaded
            name = loaded.name
            descriptionText = loaded.description_
            markerType = loaded.type
            isApproved = loaded.isApproved || loaded.isRejected
            latitude = loaded.latitude
            longitude = loaded.longitude
            originalLatitude = loaded.latitude
            originalLongitude = loaded.longitude
            let entries = loaded.displayPhotoEntries(photosBaseUrl: appState.container.config.photosUrl)
            editablePhotos = entries.map { AdminEditablePhoto(guid: $0.guid, url: $0.url) }
            initialApprovedPhotoGuids = editablePhotos.map(\.guid)
            primaryPhotoGuid = editablePhotos.first?.guid
            newlyUploadedGuids = []
            localUploadedThumbnails = [:]
            didSave = false
            isAdjustingPin = false
            isMapMoving = false
            coordinatesValid = true
            lookAroundScene = nil
            focusMapOn(
                latitude: loaded.latitude,
                longitude: loaded.longitude,
                delta: Locations.shared.USER_ZOOM_DELTA,
                animated: false
            )
            if destination.isModeratorSession && loaded.isPendingReview { await loadPriorRejections() }
            if canManagePhotos {
                let loadedPending = (try? await appState.container.moderationApi.getPendingPhotos(
                    markerId: KotlinInt(int: loaded.id)
                )) ?? []
                pendingPhotos = loadedPending
            } else {
                pendingPhotos = []
            }
        } catch {
            self.error = "Unable to load marker #\(destination.markerId)."
        }
        isLoading = false
    }

    private func submit() async {
        guard marker != nil, coordinatesValid, !isUploadingAdminPhotos, busyPendingPhotoIds.isEmpty else { return }
        error = ""
        isSubmitting = true
        defer { isSubmitting = false }

        let finalPhotoGuids = editablePhotos.map(\.guid)
        let finalPrimaryGuid = editablePhotos.first?.guid ?? primaryPhotoGuid
        let photosModified = finalPhotoGuids != initialApprovedPhotoGuids

        let request = EditMarkerRequestDto(
            name: name,
            description: descriptionText,
            latitude: latitude,
            longitude: longitude,
            isApproved: isApproved,
            type: markerType,
            photoGuids: (destination.otp == nil && photosModified) ? finalPhotoGuids : nil,
            primaryPhotoGuid: (destination.otp == nil && photosModified) ? finalPrimaryGuid : nil
        )
        do {
            if let otp = destination.otp {
                let outcome = try await appState.container.api.editMarker(
                    markerId: destination.markerId,
                    otp: otp,
                    request: request
                )
                switch onEnum(of: outcome) {
                case .success:
                    didSave = true
                    onMarkerMutated?()
                    onDismiss()
                case .unauthorized:
                    error = "The supplied OTP was invalid. You are not authorized to make changes."
                case .error(let err):
                    error = err.message
                }
            } else {
                try await appState.container.moderationApi.editMarkerAsModerator(
                    markerId: destination.markerId,
                    request: request
                )
                didSave = true
                let keptSet = Set(finalPhotoGuids)
                let removedNewUploads = newlyUploadedGuids.filter { !keptSet.contains($0) }
                newlyUploadedGuids.removeAll()
                if !removedNewUploads.isEmpty {
                    let api = appState.container.api
                    let toDelete = Array(removedNewUploads)
                    Task.detached(priority: .utility) {
                        for guid in toDelete {
                            _ = try? await api.deletePhoto(photoGuid: guid)
                        }
                    }
                }
                appState.showToast("Marker saved.")
                onMarkerMutated?()
                onDismiss()
            }
        } catch {
            self.error = error.localizedDescription.isEmpty
                ? "An error occurred. Please try again."
                : error.localizedDescription
        }
    }

    private func cleanupUnsavedUploads() {
        guard !didSave, !isSubmitting, !newlyUploadedGuids.isEmpty else { return }
        let orphans = Array(newlyUploadedGuids)
        newlyUploadedGuids.removeAll()
        let api = appState.container.api
        Task.detached(priority: .utility) {
            for guid in orphans {
                _ = try? await api.deletePhoto(photoGuid: guid)
            }
        }
    }

    private func loadPriorRejections() async {
        do {
            let token = try await appState.container.authSession.getValidAccessToken(forceRefresh: false)
            priorRejections = try await appState.container.moderationApi.getPriorRejections(
                accessToken: token, markerId: destination.markerId)
        } catch {
            self.error = "Couldn’t check for prior rejections."
        }
    }

    private func rejectMarker(note: String?) async {
        guard destination.isModeratorSession, marker?.isPendingReview == true else { return }
        isDeleting = true
        defer { isDeleting = false }
        do {
            let token = try await appState.container.authSession.getValidAccessToken(forceRefresh: false)
            _ = try await appState.container.moderationApi.rejectMarker(
                accessToken: token, markerId: destination.markerId, moderatorNote: note)
            appState.showToast("Marker rejected.")
            onMarkerMutated?()
            onDismiss()
        } catch { self.error = error.localizedDescription }
    }

    private func deleteMarker(reason: String? = nil) async {
        guard destination.isModeratorSession else { return }
        error = ""
        isDeleting = true
        defer { isDeleting = false }

        do {
            try await appState.container.moderationApi.deleteMarker(
                markerId: destination.markerId,
                reason: reason
            )
            appState.showToast("Marker deleted.")
            onMarkerMutated?()
            onDismiss()
        } catch {
            self.error = error.localizedDescription.isEmpty
                ? "Failed to delete marker. Please try again."
                : error.localizedDescription
        }
    }

    private func fetchLookAroundScene(latitude: Double, longitude: Double) async {
        let coordinate = CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
        let request = MKLookAroundSceneRequest(coordinate: coordinate)
        if let scene = try? await request.scene {
            guard !Task.isCancelled else { return }
            lookAroundScene = scene
            lookAroundSceneId = UUID()
        } else if !Task.isCancelled {
            lookAroundScene = nil
        }
    }

    private func resetPinLocation() {
        coordinateFocusTask?.cancel()
        latitude = originalLatitude
        longitude = originalLongitude
        coordinatesValid = true
        focusMapOn(
            latitude: originalLatitude,
            longitude: originalLongitude,
            delta: isAdjustingPin ? Locations.shared.MARKER_ZOOM_DELTA : Locations.shared.USER_ZOOM_DELTA
        )
    }

    private func focusMapOn(
        latitude: Double,
        longitude: Double,
        delta: Double,
        animated: Bool = true
    ) {
        suppressCameraTask?.cancel()
        suppressCenterPinUpdates = true
        let nudge = cameraNudgeSign * 1e-6
        cameraNudgeSign *= -1
        let region = MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: latitude, longitude: longitude),
            span: MKCoordinateSpan(
                latitudeDelta: max(0.0002, delta + nudge),
                longitudeDelta: max(0.0002, delta + nudge)
            )
        )
        if animated {
            withAnimation(.easeInOut(duration: 0.28)) {
                cameraPosition = .region(region)
            }
        } else {
            cameraPosition = .region(region)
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
            focusMapOn(
                latitude: latitude,
                longitude: longitude,
                delta: Locations.shared.MARKER_ZOOM_DELTA
            )
        }
    }

    private func copyCoordinates() {
        UIPasteboard.general.string = String(format: "%.6f, %.6f", latitude, longitude)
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

    // MARK: - Inline Photo Manager & Pending Community Photos

    private var inlinePhotoManagerCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                BrassKicker(text: "PHOTOS · \(editablePhotos.count) / \(PhotoUploadStore.maxPhotos)")

                Spacer()

                Button {
                    showPhotoSourceDialog = true
                } label: {
                    HStack(spacing: 4) {
                        if isUploadingAdminPhotos {
                            ProgressView()
                                .scaleEffect(0.7)
                                .tint(LahmColors.primary)
                        } else {
                            Image(systemName: "plus")
                                .font(.system(size: 11.5, weight: .bold))
                        }
                        Text(isUploadingAdminPhotos ? "Uploading..." : "Add Photo")
                            .font(.system(size: 12.5, weight: .semibold))
                    }
                    .foregroundColor(
                        editablePhotos.count >= PhotoUploadStore.maxPhotos
                            ? LahmColors.textSecondary.opacity(0.5)
                            : LahmColors.primary
                    )
                    .padding(.horizontal, 11)
                    .padding(.vertical, 6)
                    .background(LahmColors.surfaceSecondary, in: Capsule())
                    .overlay(
                        Capsule()
                            .strokeBorder(LahmColors.separator, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
                .disabled(editablePhotos.count >= PhotoUploadStore.maxPhotos || isUploadingAdminPhotos || isSubmitting || isDeleting)
                .accessibilityIdentifier(TestIds.shared.ADMIN_ADD_PHOTO_BUTTON)
            }

            if !editablePhotos.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(Array(editablePhotos.enumerated()), id: \.element.id) { index, photo in
                            let isCover = index == 0 || photo.guid == primaryPhotoGuid
                            ZStack(alignment: .topTrailing) {
                                Button {
                                    setCoverPhoto(photo)
                                } label: {
                                    ZStack(alignment: .bottom) {
                                        adminPhotoThumbnail(photo)
                                            .frame(width: 78, height: 78)
                                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                                        if isCover {
                                            Text("★ Cover")
                                                .font(.system(size: 9.5, weight: .bold))
                                                .foregroundColor(LahmColors.lightText)
                                                .padding(.horizontal, 6)
                                                .padding(.vertical, 2)
                                                .background(LahmColors.plaqueHeaderBar.opacity(0.90), in: Capsule())
                                                .padding(.bottom, 4)
                                        }
                                    }
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                                            .strokeBorder(
                                                isCover ? LahmColors.accent : LahmColors.separator,
                                                lineWidth: isCover ? 2 : 1
                                            )
                                    )
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(isCover ? "Cover photo" : "Set as cover photo")

                                Button {
                                    removeEditablePhoto(photo)
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 9.5, weight: .bold))
                                        .foregroundColor(.white)
                                        .frame(width: 22, height: 22)
                                        .background(Color.black.opacity(0.72), in: Circle())
                                        .overlay(Circle().strokeBorder(Color.white.opacity(0.45), lineWidth: 0.75))
                                }
                                .buttonStyle(.plain)
                                .disabled(isSubmitting || isDeleting)
                                .offset(x: 5, y: -5)
                                .accessibilityLabel("Remove photo")
                            }
                            .padding(.top, 5)
                            .padding(.trailing, 5)
                        }
                    }
                    .padding(.vertical, 2)
                }

                Text(
                    editablePhotos.count > 1
                        ? "Tap a photo to set as cover. Changes apply when you tap Save."
                        : "Changes apply when you tap Save."
                )
                .font(.system(size: 11.5))
                .foregroundColor(LahmColors.textSecondary)
            }
        }
        .padding(12)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    @ViewBuilder
    private func adminPhotoThumbnail(_ photo: AdminEditablePhoto) -> some View {
        if let local = localUploadedThumbnails[photo.guid] {
            Image(uiImage: local)
                .resizable()
                .scaledToFill()
        } else if let url = URL(string: photo.url) {
            AsyncImage(url: url) { phase in
                switch phase {
                case .success(let img):
                    img.resizable().scaledToFill()
                case .empty:
                    ZStack {
                        LahmColors.surfaceSecondary
                        ProgressView().scaleEffect(0.7).tint(LahmColors.primary)
                    }
                case .failure:
                    ZStack {
                        LahmColors.surfaceSecondary
                        Image(systemName: "photo")
                            .font(.system(size: 16))
                            .foregroundColor(LahmColors.textSecondary)
                    }
                @unknown default:
                    LahmColors.surfaceSecondary
                }
            }
        } else {
            LahmColors.surfaceSecondary
        }
    }

    private var inlinePendingPhotosCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 6) {
                Image(systemName: "clock.badge.questionmark")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(LahmColors.primary)
                BrassKicker(text: "PENDING COMMUNITY PHOTOS · \(pendingPhotos.count)")
                Spacer()
            }

            VStack(spacing: 8) {
                ForEach(pendingPhotos, id: \.id) { photo in
                    let isBusy = busyPendingPhotoIds.contains(photo.id)
                    let photoUrlString = photo.photoUrl(photosBaseUrl: appState.container.config.photosUrl)
                    let submitterLabel: String = {
                        let display = (photo.submittedByDisplayName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        if !display.isEmpty {
                            return "From \(display)"
                        } else if photo.hasSubmitter {
                            return "Signed-in explorer"
                        } else {
                            return "Anonymous upload"
                        }
                    }()

                    HStack(spacing: 10) {
                        Button {
                            zoomedPhoto = AdminZoomedPhoto(urlString: photoUrlString)
                        } label: {
                            ZStack(alignment: .bottomTrailing) {
                                if let url = URL(string: photoUrlString) {
                                    AsyncImage(url: url) { phase in
                                        switch phase {
                                        case .success(let img):
                                            img.resizable().scaledToFill()
                                        case .empty:
                                            ZStack {
                                                LahmColors.surfaceSecondary
                                                ProgressView().scaleEffect(0.7).tint(LahmColors.primary)
                                            }
                                        case .failure:
                                            ZStack {
                                                LahmColors.surfaceSecondary
                                                Image(systemName: "photo")
                                                    .foregroundColor(LahmColors.textSecondary)
                                            }
                                        @unknown default:
                                            LahmColors.surfaceSecondary
                                        }
                                    }
                                } else {
                                    LahmColors.surfaceSecondary
                                }

                                Image(systemName: "arrow.up.left.and.arrow.down.right")
                                    .font(.system(size: 8.5, weight: .bold))
                                    .foregroundColor(.white)
                                    .padding(4)
                                    .background(Color.black.opacity(0.6), in: Circle())
                                    .padding(4)
                            }
                            .frame(width: 60, height: 60)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Zoom pending photo")

                        VStack(alignment: .leading, spacing: 6) {
                            Text(submitterLabel)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(LahmColors.textPrimary)
                                .lineLimit(1)

                            HStack(spacing: 8) {
                                Button {
                                    Task { await approvePendingPhoto(photo) }
                                } label: {
                                    Label(isBusy ? "Working..." : "Approve", systemImage: "checkmark")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundColor(LahmColors.lightText)
                                        .padding(.horizontal, 11)
                                        .padding(.vertical, 6)
                                        .background(LahmColors.secondaryPin, in: Capsule())
                                }
                                .buttonStyle(.plain)
                                .disabled(isBusy || isSubmitting || isDeleting)
                                .accessibilityIdentifier(TestIds.shared.PENDING_PHOTO_APPROVE_BUTTON)

                                Button {
                                    pendingPhotoToReject = photo
                                } label: {
                                    Label("Reject", systemImage: "xmark")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundColor(LahmColors.alert)
                                        .padding(.horizontal, 11)
                                        .padding(.vertical, 6)
                                        .background(LahmColors.alert.opacity(0.14), in: Capsule())
                                        .overlay(
                                            Capsule()
                                                .strokeBorder(LahmColors.alert.opacity(0.32), lineWidth: 1)
                                        )
                                }
                                .buttonStyle(.plain)
                                .disabled(isBusy || isSubmitting || isDeleting)
                                .accessibilityIdentifier(TestIds.shared.PENDING_PHOTO_REJECT_BUTTON)
                            }
                        }

                        Spacer(minLength: 0)
                    }
                    .padding(10)
                    .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(LahmColors.separator, lineWidth: 1)
                    )
                }
            }
        }
        .padding(12)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.accent.opacity(0.55), lineWidth: 1.2)
        )
    }

    private func setCoverPhoto(_ photo: AdminEditablePhoto) {
        guard let idx = editablePhotos.firstIndex(where: { $0.guid == photo.guid }) else { return }
        withAnimation(.easeInOut(duration: 0.2)) {
            if idx != 0 {
                let item = editablePhotos.remove(at: idx)
                editablePhotos.insert(item, at: 0)
            }
            primaryPhotoGuid = photo.guid
        }
    }

    private func removeEditablePhoto(_ photo: AdminEditablePhoto) {
        withAnimation(.easeInOut(duration: 0.2)) {
            editablePhotos.removeAll { $0.guid == photo.guid }
            if primaryPhotoGuid == photo.guid {
                primaryPhotoGuid = editablePhotos.first?.guid
            }
        }
    }

    private func uploadPickedAdminPhotos(items: [PhotosPickerItem]) async {
        let slots = max(0, PhotoUploadStore.maxPhotos - editablePhotos.count)
        guard slots > 0 else { return }
        isUploadingAdminPhotos = true
        error = ""
        defer { isUploadingAdminPhotos = false }

        for item in items.prefix(slots) {
            guard editablePhotos.count < PhotoUploadStore.maxPhotos else { break }
            if let data = try? await item.loadTransferable(type: Data.self) {
                await uploadSingleAdminPhotoData(data, previewImage: UIImage(data: data))
            }
        }
    }

    private func uploadCameraAdminPhoto(_ image: UIImage) async {
        guard editablePhotos.count < PhotoUploadStore.maxPhotos else { return }
        isUploadingAdminPhotos = true
        error = ""
        defer { isUploadingAdminPhotos = false }

        let jpegData = await Task.detached(priority: .userInitiated) {
            image.jpegData(compressionQuality: 0.92)
        }.value
        guard let jpegData else {
            error = "Could not process captured photo."
            return
        }
        await uploadSingleAdminPhotoData(jpegData, previewImage: image)
    }

    private func uploadSingleAdminPhotoData(_ rawData: Data, previewImage: UIImage?) async {
        let fileName = "\(UUID().uuidString.lowercased()).png"
        let api = appState.container.api
        do {
            let uploadedGuid: String = try await Task.detached(priority: .userInitiated) {
                let rawBytes = ImageNormalizer_iosKt.nsDataToByteArray(data: rawData)
                let pngBytes = ImageNormalizer_iosKt.normalizeImageToPng(rawBytes: rawBytes, maxDimension: 1280)
                return try await api.uploadPhoto(pngBytes: pngBytes, fileName: fileName, onProgress: nil)
            }.value
            let cleanGuid = uploadedGuid
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
                .replacingOccurrences(of: ".png", with: "")
            guard !cleanGuid.isEmpty else { return }
            let base = appState.container.config.photosUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
            let urlString = "\(base)/\(cleanGuid).png"
            newlyUploadedGuids.insert(cleanGuid)
            if let previewImage {
                localUploadedThumbnails[cleanGuid] = previewImage
            }
            if !editablePhotos.contains(where: { $0.guid == cleanGuid }) && editablePhotos.count < PhotoUploadStore.maxPhotos {
                withAnimation(.easeInOut(duration: 0.2)) {
                    editablePhotos.append(AdminEditablePhoto(guid: cleanGuid, url: urlString))
                    if primaryPhotoGuid == nil {
                        primaryPhotoGuid = cleanGuid
                    }
                }
            }
        } catch {
            self.error = error.localizedDescription.isEmpty
                ? "Failed to upload photo. Please try again."
                : error.localizedDescription
        }
    }

    private func approvePendingPhoto(_ photo: PendingPhotoDto) async {
        busyPendingPhotoIds.insert(photo.id)
        error = ""
        defer { busyPendingPhotoIds.remove(photo.id) }
        do {
            try await appState.container.moderationApi.approvePendingPhoto(photoId: photo.id)
            let cleanGuid = photo.fileGuid
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
                .replacingOccurrences(of: ".png", with: "")
            let photoUrl = photo.photoUrl(photosBaseUrl: appState.container.config.photosUrl)
            withAnimation(.easeInOut(duration: 0.2)) {
                pendingPhotos.removeAll { $0.id == photo.id }
                if !cleanGuid.isEmpty && !editablePhotos.contains(where: { $0.guid == cleanGuid }) {
                    editablePhotos.append(AdminEditablePhoto(guid: cleanGuid, url: photoUrl))
                    if !initialApprovedPhotoGuids.contains(cleanGuid) {
                        initialApprovedPhotoGuids.append(cleanGuid)
                    }
                    if primaryPhotoGuid == nil {
                        primaryPhotoGuid = cleanGuid
                    }
                }
            }
            appState.showToast("Photo approved.")
            onMarkerMutated?()
        } catch {
            self.error = error.localizedDescription.isEmpty
                ? "Failed to approve photo."
                : error.localizedDescription
        }
    }

    private func rejectPendingPhoto(_ photo: PendingPhotoDto, reason: String?) async {
        busyPendingPhotoIds.insert(photo.id)
        error = ""
        defer { busyPendingPhotoIds.remove(photo.id) }
        do {
            try await appState.container.moderationApi.rejectPendingPhoto(photoId: photo.id, reason: reason)
            withAnimation(.easeInOut(duration: 0.2)) {
                pendingPhotos.removeAll { $0.id == photo.id }
            }
            appState.showToast("Photo rejected.")
            onMarkerMutated?()
        } catch {
            self.error = error.localizedDescription.isEmpty
                ? "Failed to reject photo."
                : error.localizedDescription
        }
    }

    // MARK: - Duplicate Detection, OCR & Web Search Helpers

    private func verificationToolsRow(photoUrls: [String]) -> some View {
        HStack(spacing: 8) {
            if let firstUrlString = photoUrls.first, let firstUrl = URL(string: firstUrlString) {
                Button {
                    Task { await scanTextFromPhoto(url: firstUrl) }
                } label: {
                    HStack(spacing: 6) {
                        if isScanningOcr {
                            ProgressView()
                                .scaleEffect(0.8)
                                .tint(LahmColors.primary)
                        } else {
                            Image(systemName: "text.viewfinder")
                                .font(.system(size: 14, weight: .semibold))
                        }
                        Text(isScanningOcr ? "Scanning..." : "Scan Text")
                            .font(.system(size: 13, weight: .semibold))
                    }
                    .foregroundColor(LahmColors.primary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(LahmColors.separator, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
                .disabled(isScanningOcr || isSubmitting || isDeleting)
                .accessibilityIdentifier(TestIds.shared.ADMIN_SCAN_TEXT_BUTTON)
            }

            Button {
                openWebSearchForMarker()
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass.circle.fill")
                        .font(.system(size: 14, weight: .semibold))
                    Text("Web Search")
                        .font(.system(size: 13, weight: .semibold))
                }
                .foregroundColor(LahmColors.primary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 9)
                .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                )
            }
            .buttonStyle(.plain)
            .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
        }
    }

    private func ocrResultCard(_ result: PlaqueOcrResult) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                HStack(spacing: 6) {
                    Image(systemName: ocrCleanedWithAi ? "sparkles" : "text.viewfinder")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(LahmColors.primary)
                    Text(ocrCleanedWithAi ? "SCANNED PLAQUE TEXT (AI CLEANED)" : "SCANNED PLAQUE TEXT")
                        .font(.system(size: 10.5, weight: .bold))
                        .tracking(0.8)
                        .foregroundColor(LahmColors.textSecondary)
                }
                Spacer()
                Button {
                    ocrResult = nil
                    ocrCleanedWithAi = false
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 16))
                        .foregroundColor(LahmColors.textSecondary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Dismiss scanned text")
            }

            Text(result.suggestedDescription.isEmpty ? result.rawText : result.suggestedDescription)
                .font(.system(size: 13))
                .foregroundColor(LahmColors.textPrimary)
                .textSelection(.enabled)
                .fixedSize(horizontal: false, vertical: true)
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    Button {
                        descriptionText = result.suggestedDescription.isEmpty ? result.rawText : result.suggestedDescription
                        appState.showToast("Applied scanned text to Description.")
                    } label: {
                        Label("Use Description", systemImage: "text.insert")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LahmColors.onPrimary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(LahmColors.primary, in: Capsule())
                    }
                    .buttonStyle(.plain)

                    if !result.suggestedTitle.isEmpty {
                        Button {
                            name = result.suggestedTitle
                            appState.showToast("Applied scanned title to Name.")
                        } label: {
                            Label("Use Title", systemImage: "textformat")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(LahmColors.primary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(LahmColors.surfaceSecondary, in: Capsule())
                                .overlay(Capsule().strokeBorder(LahmColors.separator, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }

                    if OnDeviceIntelligence.isOnDeviceLlmAvailable && !ocrCleanedWithAi {
                        Button {
                            Task { await cleanOcrWithOnDeviceAi() }
                        } label: {
                            Label(isCleaningOcrWithAi ? "Cleaning..." : "Clean with AI", systemImage: "sparkles")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(LahmColors.primary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(LahmColors.accent.opacity(0.22), in: Capsule())
                        }
                        .buttonStyle(.plain)
                        .disabled(isCleaningOcrWithAi)
                    }

                    Button {
                        UIPasteboard.general.string = result.suggestedDescription.isEmpty ? result.rawText : result.suggestedDescription
                        appState.showToast("Scanned text copied.")
                    } label: {
                        Label("Copy", systemImage: "doc.on.doc")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LahmColors.textSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(LahmColors.surfaceSecondary, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(12)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(LahmColors.primary.opacity(0.35), lineWidth: 1)
        )
    }

    private func consolidatedWarningsCard(
        missingPhoto: Bool,
        candidates: [DuplicateCandidate]
    ) -> some View {
        let hasHigh = candidates.contains { $0.confidence == .high }
        let borderColor = hasHigh ? LahmColors.alert : LahmColors.yellow400
        let warningCount = (missingPhoto ? 1 : 0) + candidates.count + priorRejections.count

        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .font(.system(size: 14.5, weight: .semibold))
                    .foregroundColor(borderColor)

                Text("WARNINGS")
                    .font(.system(size: 11, weight: .bold))
                    .tracking(0.9)
                    .foregroundColor(borderColor)

                Text("\(warningCount)")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(borderColor)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 2)
                    .background(borderColor.opacity(0.18), in: Capsule())

                Spacer()
            }

            if !priorRejections.isEmpty {
                Text("Previously rejected nearby")
                    .font(.subheadline.bold()).foregroundColor(LahmColors.textPrimary)
                    .accessibilityIdentifier(TestIds.shared.ADMIN_PRIOR_REJECTIONS_WARNING)
                ForEach(priorRejections, id: \.id) { match in
                    Button {
                        inspectingRejection = AdminDestination(markerId: match.id, otp: nil)
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Label(match.name.isEmpty ? "Marker #\(match.id)" : match.name, systemImage: "chevron.right")
                                .font(.subheadline.bold()).foregroundColor(LahmColors.primary)
                            Text(String(format: "%.0f m · %@", match.distanceMeters, match.matchReason))
                                .font(.caption)
                            if let note = match.rejectionReason { Text(note).font(.subheadline) }
                        }
                        .foregroundColor(LahmColors.textSecondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }

            if missingPhoto {
                HStack(spacing: 8) {
                    Image(systemName: "photo.badge.exclamationmark")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(LahmColors.yellow400)
                    Text("No photo attached")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)
                    Spacer()
                }
            }

            if missingPhoto && !candidates.isEmpty {
                Rectangle()
                    .fill(LahmColors.separator)
                    .frame(height: 0.5)
            }

            if !candidates.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text("\(candidates.count) nearby approved \(candidates.count == 1 ? "marker" : "markers")")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)

                    ForEach(candidates, id: \.marker.id) { candidate in
                        let isExpanded = expandedDuplicateId == candidate.marker.id
                        let verdict = duplicateVerdicts[candidate.marker.id]
                        let isJudging = judgingDuplicateIds.contains(candidate.marker.id)
                        let photoUrls = candidate.marker.displayPhotoUrls(photosBaseUrl: appState.container.config.photosUrl)

                        VStack(alignment: .leading, spacing: 8) {
                            Button {
                                withAnimation(.easeInOut(duration: 0.2)) {
                                    expandedDuplicateId = isExpanded ? nil : candidate.marker.id
                                }
                            } label: {
                                HStack(alignment: .top, spacing: 10) {
                                    if let first = photoUrls.first, let url = URL(string: first) {
                                        AsyncImage(url: url) { phase in
                                            switch phase {
                                            case .success(let img):
                                                img.resizable().scaledToFill()
                                            default:
                                                ZStack {
                                                    LahmColors.surfaceSecondary
                                                    MarkerIconPlaque(type: candidate.marker.type, size: 22)
                                                }
                                            }
                                        }
                                        .frame(width: 44, height: 44)
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    } else {
                                        ZStack {
                                            LahmColors.surfaceSecondary
                                            MarkerIconPlaque(type: candidate.marker.type, size: 22)
                                        }
                                        .frame(width: 44, height: 44)
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    }

                                    VStack(alignment: .leading, spacing: 3) {
                                        HStack(spacing: 6) {
                                            Text(candidate.marker.name)
                                                .font(.system(size: 14, weight: .semibold))
                                                .foregroundColor(LahmColors.textPrimary)
                                                .lineLimit(1)
                                            Spacer(minLength: 4)
                                            Text(candidate.confidence.name)
                                                .font(.system(size: 10, weight: .bold))
                                                .foregroundColor(confidenceColor(candidate.confidence))
                                                .padding(.horizontal, 6)
                                                .padding(.vertical, 2)
                                                .background(confidenceColor(candidate.confidence).opacity(0.15), in: Capsule())
                                        }

                                        Text(candidate.reason)
                                            .font(.system(size: 12))
                                            .foregroundColor(LahmColors.textSecondary)
                                            .lineLimit(2)

                                        if let verdict {
                                            HStack(spacing: 4) {
                                                Image(systemName: "sparkles")
                                                    .font(.system(size: 10.5, weight: .semibold))
                                                Text("\(verdict.kind.label): \(verdict.reason)")
                                                    .font(.system(size: 11.5, weight: .medium))
                                                    .lineLimit(2)
                                            }
                                            .foregroundColor(verdictColor(verdict.kind))
                                            .padding(.top, 1)
                                        }
                                    }

                                    Image(systemName: isExpanded ? "chevron.up" : "chevron.down")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundColor(LahmColors.textSecondary)
                                        .padding(.top, 4)
                                }
                            }
                            .buttonStyle(.plain)

                            if isExpanded {
                                duplicateCandidateExpandedContent(
                                    candidate: candidate,
                                    photoUrls: photoUrls,
                                    verdict: verdict,
                                    isJudging: isJudging
                                )
                            }
                        }
                        .padding(10)
                        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(LahmColors.separator, lineWidth: 1)
                        )
                    }

                    if destination.isModeratorSession && candidates.count >= 2 {
                        Button {
                            Task { await dismissDuplicateCandidates(candidates.map { $0.marker.id }) }
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "hand.thumbsup")
                                    .font(.system(size: 12, weight: .semibold))
                                Text(isDismissingDuplicates ? "Saving..." : "Not a duplicate of any (\(candidates.count))")
                                    .font(.system(size: 12.5, weight: .semibold))
                            }
                            .foregroundColor(LahmColors.textSecondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                        .disabled(isDismissingDuplicates || isSubmitting || isDeleting)
                    }
                }
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier(TestIds.shared.ADMIN_DUPLICATE_CARD)
            }
        }
        .padding(12)
        .background(borderColor.opacity(0.10), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(borderColor.opacity(0.45), lineWidth: 1.2)
        )
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(TestIds.shared.ADMIN_WARNINGS_CARD)
    }

    private func makeDraftMarker(from currentMarker: MarkerDto) -> MarkerDto {
        let draftPhotos = editablePhotos.map { entry in
            MarkerPhotoDto(
                fileGuid: entry.guid,
                markerId: currentMarker.id,
                fileName: "\(entry.guid).png"
            )
        }
        return MarkerDto(
            id: currentMarker.id,
            name: name,
            description: descriptionText,
            latitude: latitude,
            longitude: longitude,
            imageFileName: draftPhotos.first?.fileName,
            isApproved: isApproved,
            createdTimestamp: currentMarker.createdTimestamp,
            distance: currentMarker.distance,
            type: markerType,
            hasSubmitter: currentMarker.hasSubmitter,
            submittedByDisplayName: currentMarker.submittedByDisplayName,
            photos: draftPhotos
        )
    }

    @ViewBuilder
    private func duplicateCandidateExpandedContent(
        candidate: DuplicateCandidate,
        photoUrls: [String],
        verdict: SemanticDuplicateVerdict?,
        isJudging: Bool
    ) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if !photoUrls.isEmpty {
                PhotoCarousel(photoUrls: photoUrls, height: 150)
            }
            Text(candidate.marker.description_)
                .font(.system(size: 12.5))
                .foregroundColor(LahmColors.textPrimary)
                .fixedSize(horizontal: false, vertical: true)
                .padding(9)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 8, style: .continuous))

            if OnDeviceIntelligence.isOnDeviceLlmAvailable && verdict == nil {
                Button {
                    Task { await runOnDeviceDuplicateJudge(for: candidate) }
                } label: {
                    HStack(spacing: 6) {
                        if isJudging {
                            ProgressView().scaleEffect(0.75).tint(LahmColors.primary)
                        } else {
                            Image(systemName: "sparkles")
                                .font(.system(size: 12, weight: .semibold))
                        }
                        Text(isJudging ? "Checking on-device..." : "Compare with On-Device AI")
                            .font(.system(size: 12, weight: .semibold))
                    }
                    .foregroundColor(LahmColors.primary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(LahmColors.accent.opacity(0.22), in: Capsule())
                }
                .buttonStyle(.plain)
                .disabled(isJudging)
            }

            if destination.isModeratorSession, let currentMarker = marker {
                HStack(spacing: 8) {
                    Button {
                        mergingDestination = MergeDestination(
                            first: candidate.marker,
                            second: makeDraftMarker(from: currentMarker)
                        )
                    } label: {
                        Label("Merge", systemImage: "arrow.triangle.merge")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LahmColors.onPrimary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 7)
                            .background(LahmColors.primary, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .disabled(isDismissingDuplicates || isSubmitting || isDeleting)
                    .accessibilityIdentifier(TestIds.shared.DUPLICATE_MERGE_BUTTON)

                    Button {
                        Task { await dismissDuplicateCandidates([candidate.marker.id]) }
                    } label: {
                        Label("Not Duplicate", systemImage: "hand.thumbsup")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LahmColors.textSecondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 7)
                            .background(LahmColors.surfaceSecondary, in: Capsule())
                            .overlay(Capsule().strokeBorder(LahmColors.separator, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .disabled(isDismissingDuplicates || isSubmitting || isDeleting)
                    .accessibilityIdentifier(TestIds.shared.DUPLICATE_NOT_DUPLICATES_BUTTON)
                }
            }
        }
        .padding(.top, 2)
    }

    private func confidenceColor(_ confidence: DuplicateConfidence) -> Color {
        switch confidence {
        case .high: return LahmColors.alert
        case .medium: return LahmColors.yellow400
        case .low: return LahmColors.textSecondary
        }
    }

    private func verdictColor(_ kind: SemanticVerdictKind) -> Color {
        switch kind {
        case .likelyDuplicate: return LahmColors.alert
        case .sameSiteDifferentPlaque: return LahmColors.secondaryPin
        case .distinct: return LahmColors.textSecondary
        }
    }

    private func loadNearbyApprovedMarkers(
        markerId: Int32,
        latitude: Double,
        longitude: Double,
        searchName: String
    ) async {
        if destination.isModeratorSession {
            let req = MarkerDuplicateCheckRequestDto(
                latitude: latitude,
                longitude: longitude,
                name: searchName,
                description: descriptionText,
                ocrText: ocrResult?.rawText
            )
            if let response = try? await appState.container.moderationApi.checkMarkerDuplicates(
                markerId: markerId,
                request: req
            ) {
                guard !Task.isCancelled else { return }
                serverDuplicateCandidates = response.candidates.map { $0.toDuplicateCandidate() }
                nearbyApprovedMarkers = response.nearbyMarkers
                return
            }
        }

        // Fallback for OTP deep-link sessions (no moderator JWT)
        let region = RegionDto(
            latitude: latitude,
            longitude: longitude,
            latitudeDelta: 0.15,
            longitudeDelta: 0.15
        )
        let userLoc = UserLocationDto(latitude: latitude, longitude: longitude)
        var merged: [Int32: MarkerDto] = [:]

        if let nearby = try? await appState.container.api.getMarkersByRegion(
            region: region,
            userLocation: userLoc,
            typeFilters: [MarkerType.official, MarkerType.other]
        ) {
            for item in nearby where item.id != markerId {
                merged[item.id] = item
            }
        }

        let trimmedName = searchName.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedName.count >= 4,
           let byName = try? await appState.container.api.searchMarkers(
               search: trimmedName,
               userLocation: userLoc
           ) {
            for item in byName where item.id != markerId {
                merged[item.id] = item
            }
        }

        guard !Task.isCancelled else { return }
        serverDuplicateCandidates = nil
        nearbyApprovedMarkers = Array(merged.values)
    }

    private func dismissDuplicateCandidates(_ otherIds: [Int32]) async {
        guard let marker, !otherIds.isEmpty else { return }
        isDismissingDuplicates = true
        defer { isDismissingDuplicates = false }
        let ids = otherIds.map { KotlinInt(int: $0) }
        do {
            _ = try await appState.container.moderationApi.dismissDuplicates(
                markerIds: ids,
                anchorMarkerId: KotlinInt(int: marker.id)
            )
            for id in otherIds {
                dismissedCandidateIds.insert(id)
            }
            if let expanded = expandedDuplicateId, otherIds.contains(expanded) {
                expandedDuplicateId = nil
            }
            appState.showToast(
                otherIds.count == 1
                    ? "Marked as not a duplicate."
                    : "Marked \(otherIds.count) nearby markers as not duplicates."
            )
            onMarkerMutated?()
        } catch {
            self.error = error.localizedDescription.isEmpty
                ? "Failed to dismiss duplicate."
                : error.localizedDescription
        }
    }

    private func scanTextFromPhoto(url: URL) async {
        ocrError = ""
        isScanningOcr = true
        ocrCleanedWithAi = false
        defer { isScanningOcr = false }

        do {
            let result = try await OnDeviceIntelligence.extractPlaqueText(from: url)
            if result.rawText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                ocrError = "No readable text found in this photo."
                ocrResult = nil
            } else {
                ocrResult = result
            }
        } catch {
            ocrError = error.localizedDescription.isEmpty
                ? "Could not scan text from this photo."
                : error.localizedDescription
        }
    }

    private func cleanOcrWithOnDeviceAi() async {
        guard let current = ocrResult else { return }
        isCleaningOcrWithAi = true
        defer { isCleaningOcrWithAi = false }
        if let cleaned = await OnDeviceIntelligence.cleanPlaqueOcrText(current.rawText) {
            ocrResult = PlaqueOcrResult(
                rawText: current.rawText,
                suggestedTitle: cleaned.title.isEmpty ? current.suggestedTitle : cleaned.title,
                suggestedDescription: cleaned.description
            )
            ocrCleanedWithAi = true
        } else {
            appState.showToast("On-device AI isn't ready on this device right now.")
        }
    }

    private func runOnDeviceDuplicateJudge(for candidate: DuplicateCandidate) async {
        judgingDuplicateIds.insert(candidate.marker.id)
        defer { judgingDuplicateIds.remove(candidate.marker.id) }
        if let verdict = await OnDeviceIntelligence.judgeDuplicate(
            nameA: name,
            descriptionA: descriptionText,
            ocrTextA: ocrResult?.rawText,
            nameB: candidate.marker.name,
            descriptionB: candidate.marker.description_,
            distanceMeters: candidate.distanceMeters
        ) {
            duplicateVerdicts[candidate.marker.id] = verdict
        } else {
            appState.showToast("On-device AI isn't ready on this device right now.")
        }
    }

    private func openWebSearchForMarker() {
        let query = "\"\(name.trimmingCharacters(in: .whitespacesAndNewlines))\" louisiana historical marker"
        guard let encoded = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
              let url = URL(string: "https://www.google.com/search?q=\(encoded)")
        else { return }
        UIApplication.shared.open(url)
    }
}

struct DeleteMarkerReasonSheet: View {
    var rejecting = false
    let markerId: Int32
    let markerName: String
    let submitterDisplayName: String?
    let onConfirmDelete: (String?) -> Void
    let onCancel: () -> Void

    @State private var reasonText = ""

    private let quickReasons = [
        "Duplicate of an existing marker",
        "Not a historical marker",
        "Photo is unreadable or missing"
    ]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(rejecting ? "Reject \"\(markerName)\"?" : "This will permanently remove \"\(markerName)\" (#\(markerId)).")
                        .font(.system(size: 14.5))
                        .foregroundColor(LahmColors.textPrimary)

                    let submitterLabel: String = {
                        let trimmed = (submitterDisplayName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        return trimmed.isEmpty ? "the submitter" : trimmed
                    }()

                    Text(rejecting ? "Moderators can see this note on nearby submissions. Signed-in submitters can use it to make changes." : "Leave an optional note for \(submitterLabel) — it will appear under their Authored submissions.")
                        .font(.system(size: 13))
                        .foregroundColor(LahmColors.textSecondary)

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(quickReasons, id: \.self) { chip in
                                Button {
                                    reasonText = chip
                                } label: {
                                    Text(chip)
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundColor(reasonText == chip ? LahmColors.onPrimary : LahmColors.primary)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                        .background(
                                            reasonText == chip ? LahmColors.primary : LahmColors.surfaceSecondary,
                                            in: Capsule()
                                        )
                                        .overlay(
                                            Capsule().strokeBorder(LahmColors.separator, lineWidth: 1)
                                        )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text(rejecting ? "Moderator note (optional)" : "Note for submitter (optional):")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(LahmColors.textSecondary)

                        TextField("e.g. Already mapped nearby", text: $reasonText, axis: .vertical)
                            .lineLimit(2...4)
                            .font(.system(size: 14.5))
                            .foregroundColor(LahmColors.textPrimary)
                            .padding(12)
                            .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                            )
                    }

                    LahmButton(
                        title: rejecting ? "Reject" : "Delete Marker",
                        color: LahmColors.alert,
                        style: .solid,
                        foregroundColor: LahmColors.lightText,
                        systemImage: rejecting ? "xmark.circle" : "trash",
                        fullWidth: true
                    ) {
                        let trimmed = reasonText.trimmingCharacters(in: .whitespacesAndNewlines)
                        onConfirmDelete(trimmed.isEmpty ? nil : trimmed)
                    }
                    .padding(.top, 4)
                }
                .padding(18)
            }
            .background(LahmColors.mediumBackground.ignoresSafeArea())
            .navigationTitle(rejecting ? "Reject Marker?" : "Delete Marker?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
            }
        }
    }
}

struct RejectPhotoReasonSheet: View {
    let markerName: String
    let submitterDisplayName: String?
    let onConfirmReject: (String?) -> Void
    let onCancel: () -> Void

    @State private var reasonText = ""

    private let quickReasons = [
        "Blurry or unreadable",
        "Wrong marker or location",
        "Duplicate of existing photo",
        "Off-topic or inappropriate"
    ]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Reject this photo submitted for \"\(markerName)\"?")
                        .font(.system(size: 14.5))
                        .foregroundColor(LahmColors.textPrimary)

                    let submitterLabel: String = {
                        let trimmed = (submitterDisplayName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        return trimmed.isEmpty ? "the submitter" : trimmed
                    }()

                    Text("Leave an optional note for \(submitterLabel) — it will appear under their Authored updates.")
                        .font(.system(size: 13))
                        .foregroundColor(LahmColors.textSecondary)

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(quickReasons, id: \.self) { chip in
                                Button {
                                    reasonText = chip
                                } label: {
                                    Text(chip)
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundColor(reasonText == chip ? LahmColors.onPrimary : LahmColors.primary)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                        .background(
                                            reasonText == chip ? LahmColors.primary : LahmColors.surfaceSecondary,
                                            in: Capsule()
                                        )
                                        .overlay(
                                            Capsule().strokeBorder(LahmColors.separator, lineWidth: 1)
                                        )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Note for submitter (optional):")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(LahmColors.textSecondary)

                        TextField("e.g. Plaque text is too blurry to read", text: $reasonText, axis: .vertical)
                            .lineLimit(2...4)
                            .font(.system(size: 14.5))
                            .foregroundColor(LahmColors.textPrimary)
                            .padding(12)
                            .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                            )
                    }

                    LahmButton(
                        title: "Reject Photo",
                        color: LahmColors.alert,
                        style: .solid,
                        foregroundColor: LahmColors.lightText,
                        systemImage: "xmark",
                        fullWidth: true
                    ) {
                        let trimmed = reasonText.trimmingCharacters(in: .whitespacesAndNewlines)
                        onConfirmReject(trimmed.isEmpty ? nil : trimmed)
                    }
                    .padding(.top, 4)
                }
                .padding(18)
            }
            .background(LahmColors.mediumBackground.ignoresSafeArea())
            .navigationTitle("Reject Photo?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
            }
        }
    }
}
