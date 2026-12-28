import MapKit
import SwiftUI
import UIKit
import Shared

struct AdminScreen: View {
    @EnvironmentObject private var appState: AppState
    let destination: AdminDestination
    var onMarkerMutated: (() -> Void)? = nil
    let onDismiss: () -> Void

    @State private var marker: MarkerDto? = nil
    @State private var isLoading = true
    @State private var isSubmitting = false
    @State private var isDeleting = false
    @State private var showDeleteConfirm = false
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
    @StateObject private var keyboard = KeyboardObserver()

    private var currentCoordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }

    private var hasMovedPin: Bool {
        abs(latitude - originalLatitude) > 0.000001 || abs(longitude - originalLongitude) > 0.000001
    }

    private var formattedCoordinates: String {
        String(format: "%.5f, %.5f", latitude, longitude)
    }

    var body: some View {
        VStack(spacing: 0) {
            // Deep cast-bronze header bar
            ZStack {
                HStack {
                    Button(action: onDismiss) {
                        HStack(spacing: 4) {
                            Image(systemName: "chevron.left")
                                .font(.system(size: 16, weight: .semibold))
                            Text("Back")
                                .font(.system(size: 16, weight: .medium))
                        }
                        .foregroundColor(LahmColors.lightText)
                    }
                    .buttonStyle(.plain)
                    Spacer()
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

            if !error.isEmpty {
                LahmAlert(text: error) {
                    error = ""
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier(TestIds.shared.ADMIN_ERROR_ALERT)
            }

            ZStack(alignment: .bottom) {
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

                            let photoUrls = marker.displayPhotoUrls(
                                photosBaseUrl: appState.container.config.photosUrl
                            )
                            PhotoCarousel(photoUrls: photoUrls, height: 240)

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
                    }
                    .padding(.horizontal, 18)
                    .padding(.top, 18)
                    .padding(.bottom, keyboard.isVisible ? max(48, keyboard.height * 0.25 + 48) : 108)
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

                if !keyboard.isVisible {
                    FloatingGlassActionBar {
                        if destination.isModeratorSession {
                            DetachedGlassOrbButton(
                                systemImage: "trash",
                                color: LahmColors.alert,
                                disabled: isSubmitting || isDeleting || isLoading || marker == nil,
                                accessibilityLabelText: "Delete Marker"
                            ) {
                                showDeleteConfirm = true
                            }
                        }

                        LahmButton(
                            title: isSubmitting ? "Submitting..." : "Submit",
                            color: LahmColors.primary,
                            style: .solid,
                            fullWidth: true,
                            floating: true,
                            disabled: isSubmitting || isDeleting || isLoading || marker == nil || !coordinatesValid,
                            testId: TestIds.shared.ADMIN_SUBMIT_BUTTON
                        ) {
                            Task { await submit() }
                        }
                    }
                }
            }
        }
        .task(id: destination.id) {
            await loadMarker()
        }
        .task(id: "\(latitude),\(longitude)") {
            guard marker != nil else { return }
            await fetchLookAroundScene(latitude: latitude, longitude: longitude)
        }
        .alert("Delete Marker?", isPresented: $showDeleteConfirm) {
            Button("Delete", role: .destructive) {
                Task { await deleteMarker() }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("This will permanently remove \"\(name.isEmpty ? "this marker" : name)\" and cannot be undone.")
        }
    }

    private func loadMarker() async {
        isLoading = true
        error = ""
        do {
            let loaded = try await appState.container.api.getMarkerById(id: destination.markerId)
            marker = loaded
            name = loaded.name
            descriptionText = loaded.description_
            markerType = loaded.type
            isApproved = loaded.isApproved
            latitude = loaded.latitude
            longitude = loaded.longitude
            originalLatitude = loaded.latitude
            originalLongitude = loaded.longitude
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
        } catch {
            self.error = "Unable to load marker #\(destination.markerId)."
        }
        isLoading = false
    }

    private func submit() async {
        guard marker != nil, coordinatesValid else { return }
        error = ""
        isSubmitting = true
        defer { isSubmitting = false }

        let request = EditMarkerRequestDto(
            name: name,
            description: descriptionText,
            latitude: latitude,
            longitude: longitude,
            isApproved: isApproved,
            type: markerType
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

    private func deleteMarker() async {
        guard destination.isModeratorSession else { return }
        error = ""
        isDeleting = true
        defer { isDeleting = false }

        do {
            try await appState.container.moderationApi.deleteMarker(markerId: destination.markerId)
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
}
