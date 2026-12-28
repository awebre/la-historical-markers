import MapKit
import SwiftUI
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
    @State private var cameraPosition: MapCameraPosition = .region(Locations.shared.defaultRegion.mkRegion)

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
                            ZStack(alignment: .bottomTrailing) {
                                Map(position: $cameraPosition) {
                                    Annotation(name, coordinate: marker.coordinate, anchor: .bottom) {
                                        PlaqueMapPin(type: markerType, isSelected: true)
                                    }
                                    .annotationTitles(.hidden)
                                }
                                .frame(height: 240)
                                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                                        .strokeBorder(LahmColors.accent.opacity(0.65), lineWidth: 1.5)
                                )

                                LocationNavigationButton(
                                    latitude: marker.latitude,
                                    longitude: marker.longitude,
                                    size: 52
                                )
                                .padding(12)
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
                    .padding(.bottom, 108)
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
                        disabled: isSubmitting || isDeleting || isLoading || marker == nil,
                        testId: TestIds.shared.ADMIN_SUBMIT_BUTTON
                    ) {
                        Task { await submit() }
                    }
                }
            }
        }
        .task(id: destination.id) {
            await loadMarker()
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
            cameraPosition = .region(
                MKCoordinateRegion(
                    center: loaded.coordinate,
                    span: MKCoordinateSpan(
                        latitudeDelta: Locations.shared.USER_ZOOM_DELTA,
                        longitudeDelta: Locations.shared.USER_ZOOM_DELTA
                    )
                )
            )
        } catch {
            self.error = "Unable to load marker #\(destination.markerId)."
        }
        isLoading = false
    }

    private func submit() async {
        guard let marker else { return }
        error = ""
        isSubmitting = true
        defer { isSubmitting = false }

        let request = EditMarkerRequestDto(
            name: name,
            description: descriptionText,
            latitude: marker.latitude,
            longitude: marker.longitude,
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
}
