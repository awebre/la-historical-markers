import MapKit
import PhotosUI
import SwiftUI
import UIKit
import Shared

// MARK: - Photo Upload State (thin SwiftUI bridge to shared KMP PhotoUploadManager)

struct UploadedPhotoEntry: Identifiable {
    let id: String
    let image: UIImage?
    let guid: String?
    let status: PhotoUploadStatus
    let progress: Double
}

@MainActor
final class PhotoUploadStore: ObservableObject {
    @Published var photos: [UploadedPhotoEntry] = []
    static let maxPhotos = Int(PhotoUploadManager.companion.MAX_PHOTOS)

    private var sharedManager: PhotoUploadManager?
    private var thumbnails: [String: UIImage] = [:]
    private var observationTask: Task<Void, Never>?

    deinit {
        observationTask?.cancel()
        sharedManager?.close()
    }

    var hasPendingUpload: Bool {
        photos.contains { $0.status == .uploading }
    }

    var overallUploadProgress: Double {
        let active = photos.filter { $0.status == .uploading }
        guard !active.isEmpty else { return 1.0 }
        return active.reduce(0.0) { $0 + $1.progress } / Double(active.count)
    }

    var uploadedGuids: [String] {
        photos.compactMap { $0.guid }
    }

    var remainingSlots: Int {
        max(0, Self.maxPhotos - photos.count)
    }

    private func ensureManager(api: MarkersApiClient) -> PhotoUploadManager {
        if let existing = sharedManager {
            return existing
        }
        let manager = PhotoUploadManager(api: api)
        sharedManager = manager
        observationTask = Task { [weak self] in
            for await items in manager.photos {
                guard let self else { break }
                self.photos = items.map { item in
                    UploadedPhotoEntry(
                        id: item.id,
                        image: self.thumbnails[item.id],
                        guid: item.guid,
                        status: item.status,
                        progress: Double(item.progress)
                    )
                }
            }
        }
        return manager
    }

    func addPhotoData(_ data: Data, previewImage: UIImage? = nil, api: MarkersApiClient) {
        let manager = ensureManager(api: api)
        guard remainingSlots > 0 else { return }
        let id = UUID().uuidString.lowercased()
        if let previewImage {
            thumbnails[id] = previewImage
        } else {
            Task { [weak self] in
                let decoded = await Task.detached(priority: .userInitiated) {
                    UIImage(data: data)
                }.value
                guard let self, let decoded else { return }
                self.thumbnails[id] = decoded
                self.photos = self.photos.map { entry in
                    entry.id == id
                        ? UploadedPhotoEntry(
                            id: entry.id,
                            image: decoded,
                            guid: entry.guid,
                            status: entry.status,
                            progress: entry.progress
                        )
                        : entry
                }
            }
        }
        IosPhotoBridge.shared.addPhotoData(
            manager: manager,
            id: id,
            localIdentifier: id,
            data: data
        )
    }

    func addCameraImage(_ image: UIImage, api: MarkersApiClient) {
        let manager = ensureManager(api: api)
        guard remainingSlots > 0 else { return }
        let id = UUID().uuidString.lowercased()
        thumbnails[id] = image
        Task.detached(priority: .userInitiated) {
            guard let data = image.jpegData(compressionQuality: 0.95) else { return }
            IosPhotoBridge.shared.addPhotoData(
                manager: manager,
                id: id,
                localIdentifier: id,
                data: data
            )
        }
    }

    func retryUpload(id: String, api: MarkersApiClient) {
        let manager = ensureManager(api: api)
        manager.retryPhoto(id: id)
    }

    func deletePhoto(id: String, api: MarkersApiClient) {
        thumbnails.removeValue(forKey: id)
        sharedManager?.deletePhoto(id: id)
    }
}

// MARK: - Camera UIImagePickerController Wrapper

private struct CameraPickerView: UIViewControllerRepresentable {
    let onCapture: (UIImage) -> Void
    @Environment(\.dismiss) private var dismiss

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ uiViewController: UIImagePickerController, context: Context) {}

    func makeCoordinator() -> Coordinator {
        Coordinator(onCapture: onCapture, dismiss: dismiss)
    }

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let onCapture: (UIImage) -> Void
        let dismiss: DismissAction

        init(onCapture: @escaping (UIImage) -> Void, dismiss: DismissAction) {
            self.onCapture = onCapture
            self.dismiss = dismiss
        }

        func imagePickerController(
            _ picker: UIImagePickerController,
            didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
        ) {
            if let image = info[.originalImage] as? UIImage {
                onCapture(image)
            }
            dismiss()
        }

        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
            dismiss()
        }
    }
}

// MARK: - Image Preview Picker & Thumbnail

struct ImagePreviewPickerView: View {
    @EnvironmentObject private var appState: AppState
    @ObservedObject var photoStore: PhotoUploadStore
    var disabled: Bool = false

    @State private var showSourceDialog = false
    @State private var showPhotosPicker = false
    @State private var showCamera = false
    @State private var showCameraUnavailableAlert = false
    @State private var pickerItems: [PhotosPickerItem] = []

    private let columns = [
        GridItem(.adaptive(minimum: 136), spacing: 12)
    ]

    var body: some View {
        VStack(spacing: 12) {
            if !photoStore.photos.isEmpty {
                LazyVGrid(columns: columns, spacing: 16) {
                    ForEach(photoStore.photos) { photo in
                        PhotoUploadThumbnailView(
                            photo: photo,
                            onRetry: {
                                photoStore.retryUpload(id: photo.id, api: appState.container.api)
                            },
                            onDelete: {
                                photoStore.deletePhoto(id: photo.id, api: appState.container.api)
                            }
                        )
                    }
                }
                .padding(.top, 8)
            }

            LahmButton(
                title: "Add Images",
                color: LahmColors.primary,
                style: .tonal,
                systemImage: "photo.badge.plus",
                disabled: disabled || photoStore.remainingSlots == 0,
                testId: TestIds.shared.ADD_IMAGES_BUTTON
            ) {
                showSourceDialog = true
            }
        }
        .confirmationDialog(
            "Select Photos",
            isPresented: $showSourceDialog,
            titleVisibility: .visible
        ) {
            Button("Camera Roll") {
                showPhotosPicker = true
            }
            Button("Take Photo") {
                if UIImagePickerController.isSourceTypeAvailable(.camera) {
                    showCamera = true
                } else {
                    showCameraUnavailableAlert = true
                }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("How would you like to select your photos?")
        }
        .photosPicker(
            isPresented: $showPhotosPicker,
            selection: $pickerItems,
            maxSelectionCount: max(1, photoStore.remainingSlots),
            matching: .images
        )
        .onChange(of: pickerItems) { _, newItems in
            guard !newItems.isEmpty else { return }
            let itemsToLoad = newItems
            pickerItems = []
            Task {
                for item in itemsToLoad {
                    if let data = try? await item.loadTransferable(type: Data.self) {
                        photoStore.addPhotoData(data, api: appState.container.api)
                    }
                }
            }
        }
        .fullScreenCover(isPresented: $showCamera) {
            CameraPickerView { image in
                photoStore.addCameraImage(image, api: appState.container.api)
            }
            .ignoresSafeArea()
        }
        .alert("Camera Unavailable", isPresented: $showCameraUnavailableAlert) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Camera access is not available on this device.")
        }
    }
}

private struct PhotoUploadThumbnailView: View {
    let photo: UploadedPhotoEntry
    let onRetry: () -> Void
    let onDelete: () -> Void

    @State private var showRetryAlert = false
    @State private var showDeleteAlert = false

    var body: some View {
        ZStack {
            RemoteOrLocalImagePreview(url: nil, localImage: photo.image, cornerRadius: 12)
                .frame(width: 140, height: 140)

            if photo.status == .uploading {
                // Soft dim on photo + centered high-contrast frosted progress bar pill
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(Color.black.opacity(0.32))
                    .frame(width: 140, height: 140)

                UploadingProgressBar(progress: photo.progress)
                    .frame(width: 108, height: 22)
            }

            if photo.status == .uploaded {
                VStack {
                    HStack {
                        Image(systemName: "checkmark.circle.fill")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundColor(LahmColors.checkGreen)
                            .background(Circle().fill(LahmColors.lightBackground).padding(2))
                            .padding(6)
                        Spacer()
                    }
                    Spacer()
                }
            }

            if photo.status == .error {
                VStack {
                    HStack {
                        IconBadge(kind: .warning) {
                            showRetryAlert = true
                        }
                        .offset(x: -8, y: -8)
                        Spacer()
                    }
                    Spacer()
                    Button {
                        showRetryAlert = true
                    } label: {
                        Text("Failed · Tap to Retry")
                            .font(.system(size: 10.5, weight: .bold))
                            .foregroundColor(LahmColors.lightText)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(LahmColors.alert.opacity(0.92), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .padding(.bottom, 8)
                }
            }

            VStack {
                HStack {
                    Spacer()
                    IconBadge(kind: .trash) {
                        showDeleteAlert = true
                    }
                    .offset(x: 8, y: -8)
                }
                Spacer()
            }
        }
        .frame(width: 140, height: 140)
        .alert("Photo Upload Issue", isPresented: $showRetryAlert) {
            Button("Cancel", role: .cancel) {}
            Button("Retry", action: onRetry)
        } message: {
            Text("We were unable to successfully upload your photo. Would you like to try again?")
        }
        .alert("Remove Photo", isPresented: $showDeleteAlert) {
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive, action: onDelete)
        } message: {
            Text("Are you sure you would like to delete this photo?")
        }
    }
}

private struct UploadingProgressBar: View {
    let progress: Double
    @State private var shimmerPhase: CGFloat = -0.6

    var body: some View {
        ZStack(alignment: .leading) {
            Capsule()
                .fill(Color.black.opacity(0.68))

            ZStack(alignment: .leading) {
                Capsule()
                    .fill(Color.white.opacity(0.28))
                    .frame(height: 7)

                GeometryReader { barGeo in
                    let fillWidth = max(14, barGeo.size.width * min(1.0, max(0.14, progress)))
                    Capsule()
                        .fill(LahmColors.plaqueBrassRim)
                        .overlay {
                            LinearGradient(
                                colors: [
                                    Color.white.opacity(0.0),
                                    Color.white.opacity(0.70),
                                    Color.white.opacity(0.0),
                                ],
                                startPoint: .leading,
                                endPoint: .trailing
                            )
                            .frame(width: fillWidth * 0.55)
                            .offset(x: shimmerPhase * fillWidth)
                        }
                        .clipShape(Capsule())
                        .frame(width: fillWidth, height: 7)
                        .animation(.easeOut(duration: 0.25), value: progress)
                }
                .frame(height: 7)
            }
            .padding(.horizontal, 7)
        }
        .overlay(
            Capsule()
                .strokeBorder(Color.white.opacity(0.24), lineWidth: 0.8)
        )
        .onAppear {
            withAnimation(.linear(duration: 1.05).repeatForever(autoreverses: false)) {
                shimmerPhase = 0.95
            }
        }
    }
}

// MARK: - Unified Sheet-Over-Map Marker Submission Flow

private enum SubmitStep: Equatable {
    case start
    case confirmLocation
    case manualLocation
    case photos
    case description
    case review

    var isCompact: Bool {
        switch self {
        case .start, .confirmLocation, .manualLocation:
            return true
        case .photos, .description, .review:
            return false
        }
    }

    var showsPin: Bool {
        self != .start
    }

    func kicker(isEditingFromReview: Bool) -> String {
        switch self {
        case .start: return "SUBMIT A MARKER"
        case .confirmLocation, .manualLocation: return "SET LOCATION"
        case .photos: return "ADD PHOTOS"
        case .description: return "MARKER DETAILS"
        case .review: return "NEW SUBMISSION"
        }
    }

    func heading(isEditingFromReview: Bool) -> String {
        switch self {
        case .start: return "Start Submitting a Marker"
        case .confirmLocation: return "Check and Set the Location"
        case .manualLocation:
            return isEditingFromReview ? "Update the Marker's Location" : "Set Marker Location"
        case .photos: return "Add Photos"
        case .description: return "Name and Description"
        case .review: return "Review and Submit Your Submission"
        }
    }
}

struct SubmitMarkerView: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var locationManager: LocationManager

    @Binding var location: UserLocationDto?
    var bottomClearance: CGFloat = 84
    var keyboardHeight: CGFloat = 0
    let headerDragGesture: AnyGesture<DragGesture.Value>
    let onCancel: () -> Void
    let onSuccess: (String) -> Void
    let onStepPresentationChange: (_ isCompact: Bool, _ isManual: Bool, _ showPin: Bool, _ focusZoomDelta: Double?) -> Void
    let onFocusLocation: (_ location: UserLocationDto, _ zoomDelta: Double?) -> Void

    @StateObject private var photoStore = PhotoUploadStore()

    @State private var step: SubmitStep = .start
    @State private var isEditingLocationFromReview = false
    @State private var locationBeforeReviewEdit: UserLocationDto? = nil
    @State private var useDeviceLocation = true
    @State private var latText = ""
    @State private var lngText = ""
    @State private var isSubmitting = false
    @State private var error = ""
    @State private var name = ""
    @State private var descriptionText = ""
    @State private var markerType: MarkerType = .official
    @State private var showCancelConfirm = false
    @State private var coordinateFocusTask: Task<Void, Never>? = nil

    private static let confirmZoomDelta: Double = 0.003

    private var hasNameAndDescription: Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
        !descriptionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var canSubmit: Bool {
        location != nil &&
        hasNameAndDescription &&
        !isSubmitting &&
        !photoStore.hasPendingUpload
    }

    private var isKeyboardVisible: Bool {
        keyboardHeight > 0
    }

    private var floatingBarBottomPadding: CGFloat {
        isKeyboardVisible ? max(bottomClearance, keyboardHeight + 8) : bottomClearance
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            VStack(spacing: 0) {
                // Sheet Header (draggable)
                VStack(alignment: .leading, spacing: 2) {
                    BrassKicker(text: step.kicker(isEditingFromReview: isEditingLocationFromReview))
                    Text(step.heading(isEditingFromReview: isEditingLocationFromReview))
                        .font(LahmTypography.serifHeading(19, weight: .bold))
                        .foregroundColor(LahmColors.textPrimary)
                        .lineLimit(2)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 18)
                .padding(.bottom, 10)
                .contentShape(Rectangle())
                .onTapGesture {
                    dismissActiveKeyboard()
                }
                .highPriorityGesture(headerDragGesture)

                Rectangle()
                    .fill(LahmColors.separator)
                    .frame(height: 0.5)

                // Scrollable Step Content
                ScrollView {
                    VStack(alignment: .leading, spacing: step.isCompact ? 8 : 12) {
                        stepBody
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 18)
                    .padding(.top, 10)
                    .padding(.bottom, floatingBarBottomPadding + 84)
                }
                .scrollDismissesKeyboard(.interactively)
            }

            // Detached Floating Glass Orbs riding above the dock or keyboard
            FloatingGlassActionBar(
                bottomPadding: floatingBarBottomPadding,
                scrimColor: LahmColors.lightBackground,
                externalKeyboardVisible: isKeyboardVisible
            ) {
                stepFooter
            }
        }
        .onAppear {
            onStepPresentationChange(true, false, false, nil)
            if let existing = location ?? locationManager.currentLocation {
                location = existing
                syncCoordinateFields(from: existing)
            }
            if useDeviceLocation {
                requestDeviceLocation(focusAfterFetch: false)
            }
        }
        .onChange(of: location) { _, updated in
            guard let updated else { return }
            syncCoordinateFields(from: updated)
        }
        .onChange(of: useDeviceLocation) { _, isDevice in
            if isDevice {
                requestDeviceLocation(focusAfterFetch: step != .start)
            } else if location == nil {
                let fallback = locationManager.currentLocation ?? Locations.shared.center
                location = fallback
                syncCoordinateFields(from: fallback)
            }
        }
        .alert("Confirm", isPresented: $showCancelConfirm) {
            Button("No", role: .cancel) {}
            Button("Yes", role: .destructive) {
                dismissActiveKeyboard()
                onCancel()
            }
        } message: {
            Text("Are you sure you want to cancel this submission?")
        }
    }

    @ViewBuilder
    private var stepBody: some View {
        switch step {
        case .start:
            Text("How would you like to enter the location of the marker?")
                .font(LahmTypography.serifHeading(17, weight: .semibold))
                .foregroundColor(LahmColors.textPrimary)

            LocationEntrySwitch(useDeviceLocation: $useDeviceLocation)

            Text(
                useDeviceLocation
                    ? "Let's start by getting as close to the marker as possible. Once you're next to the marker, click Next."
                    : "Your location will be used as a starting point. Click Next to continue setting the location."
            )
            .font(.system(size: 14.5))
            .foregroundColor(LahmColors.textSecondary)

        case .confirmLocation:
            if location != nil {
                Text("Does this location look correct?")
                    .font(LahmTypography.serifHeading(17, weight: .semibold))
                    .foregroundColor(LahmColors.textPrimary)

                Text("If so, hit Next to set the location. If not, hit Update Marker Location, then Next.")
                    .font(.system(size: 14.5))
                    .foregroundColor(LahmColors.textSecondary)
            } else {
                Text("Click the button below to load your location.")
                    .font(.system(size: 15.5))
                    .foregroundColor(LahmColors.textPrimary)
            }

            HStack {
                Spacer()
                LahmButton(
                    title: "Update Marker Location",
                    color: LahmColors.primary,
                    style: .tonal,
                    systemImage: "location.fill"
                ) {
                    requestDeviceLocation(focusAfterFetch: true)
                }
                Spacer()
            }
            .padding(.top, 2)

        case .manualLocation:
            Text("Tap the map above to move the pin, or enter coordinates below.")
                .font(.system(size: 14))
                .foregroundColor(LahmColors.textSecondary)

            HStack(spacing: 10) {
                FormGroup(
                    label: "Latitude:",
                    text: $latText,
                    keyboardType: .numbersAndPunctuation,
                    testId: TestIds.shared.MANUAL_LAT_INPUT
                )
                .onChange(of: latText) { _, newValue in
                    let trimmed = newValue.trimmingCharacters(in: .whitespaces)
                    if let lat = Double(trimmed), (-90.0...90.0).contains(lat) {
                        let lng = location?.longitude ?? Locations.shared.center.longitude
                        if location?.latitude != lat {
                            let updated = UserLocationDto(latitude: lat, longitude: lng)
                            location = updated
                            scheduleCoordinateFocus(updated)
                        }
                    }
                }

                FormGroup(
                    label: "Longitude:",
                    text: $lngText,
                    keyboardType: .numbersAndPunctuation,
                    testId: TestIds.shared.MANUAL_LNG_INPUT
                )
                .onChange(of: lngText) { _, newValue in
                    let trimmed = newValue.trimmingCharacters(in: .whitespaces)
                    if let lng = Double(trimmed), (-180.0...180.0).contains(lng) {
                        let lat = location?.latitude ?? Locations.shared.center.latitude
                        if location?.longitude != lng {
                            let updated = UserLocationDto(latitude: lat, longitude: lng)
                            location = updated
                            scheduleCoordinateFocus(updated)
                        }
                    }
                }
            }

        case .photos:
            Text("Click \"Add Images\" to select an image or take a photo of the marker.")
                .font(.system(size: 14.5))
                .foregroundColor(LahmColors.textSecondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)

            ImagePreviewPickerView(photoStore: photoStore)
                .frame(maxWidth: .infinity)

            Text("If you don't have an image or can't safely take a photo of the marker, that's okay! Just hit Next.")
                .font(.system(size: 14.5))
                .foregroundColor(LahmColors.textSecondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)

            skipHintText

        case .description:
            Text("Enter the name and description as they appear on the marker, then hit Review.")
                .font(.system(size: 14))
                .foregroundColor(LahmColors.textSecondary)

            MarkerTypeSelector(selectedType: $markerType)

            FormGroup(
                label: "Name:",
                text: $name,
                placeholder: "Skirmish of Boutte Station",
                testId: TestIds.shared.MARKER_NAME_INPUT
            )

            FormGroup(
                label: "Description:",
                text: $descriptionText,
                placeholder: "Union train with sixty men...",
                multiline: true,
                testId: TestIds.shared.MARKER_DESCRIPTION_INPUT
            )

            skipHintText

        case .review:
            if !error.isEmpty {
                LahmAlert(text: error) {
                    error = ""
                }
            } else {
                Text(
                    (!locationManager.permissionGranted && useDeviceLocation)
                        ? "You must allow location services in order to submit a new Marker. We use your location to report an approximate location of the marker."
                        : "Check that the above location and the information you entered is correct, then hit Submit."
                )
                .font(.system(size: 14))
                .foregroundColor(LahmColors.textSecondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 2)
            }

            Text("How would you like to set the marker's location?")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(LahmColors.textPrimary)

            LocationEntrySwitch(useDeviceLocation: $useDeviceLocation)

            HStack {
                Spacer()
                if useDeviceLocation {
                    LahmButton(
                        title: "Update Marker Location",
                        color: LahmColors.primary,
                        style: .tonal,
                        systemImage: "location.fill",
                        disabled: isSubmitting
                    ) {
                        requestDeviceLocation(focusAfterFetch: true)
                    }
                } else {
                    LahmButton(
                        title: "Change Marker Location",
                        color: LahmColors.primary,
                        style: .tonal,
                        systemImage: "mappin.and.ellipse",
                        disabled: isSubmitting
                    ) {
                        locationBeforeReviewEdit = location
                        transitionToStep(
                            .manualLocation,
                            editingFromReview: true,
                            focusZoomDelta: Locations.shared.MARKER_ZOOM_DELTA
                        )
                    }
                }
                Spacer()
            }

            ImagePreviewPickerView(photoStore: photoStore, disabled: isSubmitting)
                .frame(maxWidth: .infinity)

            if location != nil {
                MarkerTypeSelector(selectedType: $markerType, disabled: isSubmitting)

                FormGroup(
                    label: "Name:",
                    text: $name,
                    placeholder: "Skirmish of Boutte Station",
                    disabled: isSubmitting,
                    testId: TestIds.shared.MARKER_NAME_INPUT
                )

                FormGroup(
                    label: "Description:",
                    text: $descriptionText,
                    placeholder: "Union train with sixty men...",
                    multiline: true,
                    disabled: isSubmitting,
                    testId: TestIds.shared.MARKER_DESCRIPTION_INPUT
                )
            } else {
                Text("Please update the marker location in order to enter the name and description.")
                    .font(.system(size: 14))
                    .foregroundColor(LahmColors.textSecondary)
                    .padding(.vertical, 8)
            }

            if isSubmitting {
                HStack(spacing: 8) {
                    ProgressView()
                        .tint(LahmColors.primary)
                    Text("Saving your submission...")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(LahmColors.primary)
                }
                .frame(maxWidth: .infinity, alignment: .center)
                .padding(.top, 6)
            }
        }
    }

    private var skipHintText: some View {
        Text("Click Skip to jump to the end and complete the submission manually.")
            .font(.system(size: 12))
            .foregroundColor(LahmColors.textSecondary)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(.top, 2)
    }

    private func scheduleCoordinateFocus(_ coords: UserLocationDto) {
        coordinateFocusTask?.cancel()
        coordinateFocusTask = Task {
            try? await Task.sleep(nanoseconds: 300_000_000)
            guard !Task.isCancelled else { return }
            onFocusLocation(coords, Locations.shared.MARKER_ZOOM_DELTA)
        }
    }

    @ViewBuilder
    private var stepFooter: some View {
        if step == .review {
            DetachedGlassOrbButton(
                systemImage: "xmark",
                color: LahmColors.alert,
                disabled: isSubmitting,
                accessibilityLabelText: "Cancel",
                testId: TestIds.shared.SUBMIT_CANCEL_BUTTON
            ) {
                showCancelConfirm = true
            }

            Spacer()

            LahmButton(
                title: isSubmitting ? "Submitting..." : "Submit",
                color: LahmColors.primary,
                style: .solid,
                floating: true,
                disabled: !canSubmit,
                testId: TestIds.shared.SUBMIT_MARKER_BUTTON
            ) {
                Task { await submitMarker() }
            }
        } else if step == .manualLocation && isEditingLocationFromReview {
            DetachedGlassOrbButton(
                systemImage: "xmark",
                color: LahmColors.alert,
                accessibilityLabelText: "Close"
            ) {
                if let previous = locationBeforeReviewEdit {
                    location = previous
                }
                transitionToStep(
                    .review,
                    editingFromReview: false,
                    focusZoomDelta: Locations.shared.MARKER_ZOOM_DELTA
                )
            }

            Spacer()

            LahmButton(
                title: "Save",
                color: LahmColors.primary,
                style: .solid,
                floating: true,
                disabled: photoStore.hasPendingUpload
            ) {
                transitionToStep(
                    .review,
                    editingFromReview: false,
                    focusZoomDelta: Locations.shared.MARKER_ZOOM_DELTA
                )
            }
        } else {
            DetachedGlassCluster {
                Button {
                    showCancelConfirm = true
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(LahmColors.alert)
                        .frame(width: 40, height: 46)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Cancel")
                .accessibilityIdentifier(TestIds.shared.TUTORIAL_CANCEL_BUTTON)

                Rectangle()
                    .fill(LahmColors.separator)
                    .frame(width: 1, height: 22)

                if step != .start {
                    Button {
                        goBackWizardStep()
                    } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(LahmColors.primary)
                            .frame(width: 38, height: 46)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Back")
                    .accessibilityIdentifier("tutorial_back_button")

                    Rectangle()
                        .fill(LahmColors.separator)
                        .frame(width: 1, height: 22)
                }

                Button {
                    skipToReview()
                } label: {
                    Text("Skip")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(LahmColors.primary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .padding(.horizontal, 13)
                        .frame(height: 46)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier(TestIds.shared.TUTORIAL_SKIP_BUTTON)
            }

            Spacer()

            if step == .description {
                LahmButton(
                    title: "Review",
                    color: LahmColors.primary,
                    style: .solid,
                    floating: true,
                    disabled: !hasNameAndDescription,
                    testId: TestIds.shared.TUTORIAL_NEXT_BUTTON
                ) {
                    transitionToStep(.review, editingFromReview: false)
                }
            } else {
                LahmButton(
                    title: "Next",
                    color: LahmColors.primary,
                    style: .solid,
                    floating: true,
                    testId: TestIds.shared.TUTORIAL_NEXT_BUTTON
                ) {
                    advanceWizardStep()
                }
            }
        }
    }

    private func goBackWizardStep() {
        switch step {
        case .confirmLocation, .manualLocation:
            transitionToStep(
                .start,
                editingFromReview: false,
                focusZoomDelta: Locations.shared.USER_ZOOM_DELTA
            )
        case .photos:
            if useDeviceLocation {
                transitionToStep(
                    .confirmLocation,
                    editingFromReview: false,
                    focusZoomDelta: Self.confirmZoomDelta
                )
            } else {
                transitionToStep(
                    .manualLocation,
                    editingFromReview: false,
                    focusZoomDelta: Locations.shared.MARKER_ZOOM_DELTA
                )
            }
        case .description:
            transitionToStep(.photos, editingFromReview: false)
        case .start, .review:
            break
        }
    }

    private func advanceWizardStep() {
        switch step {
        case .start:
            if useDeviceLocation {
                if location == nil, let cached = locationManager.currentLocation {
                    location = cached
                }
                transitionToStep(
                    .confirmLocation,
                    editingFromReview: false,
                    focusZoomDelta: Self.confirmZoomDelta
                )
                requestDeviceLocation(focusAfterFetch: true)
            } else {
                let initial = location ?? locationManager.currentLocation ?? Locations.shared.center
                location = initial
                syncCoordinateFields(from: initial)
                transitionToStep(
                    .manualLocation,
                    editingFromReview: false,
                    focusZoomDelta: Locations.shared.MARKER_ZOOM_DELTA
                )
            }
        case .confirmLocation, .manualLocation:
            transitionToStep(
                .photos,
                editingFromReview: false,
                focusZoomDelta: Locations.shared.MARKER_ZOOM_DELTA
            )
        case .photos:
            transitionToStep(.description, editingFromReview: false)
        case .description:
            transitionToStep(.review, editingFromReview: false)
        case .review:
            break
        }
    }

    private func skipToReview() {
        if location == nil {
            if let cached = locationManager.currentLocation {
                location = cached
            } else if !useDeviceLocation {
                location = Locations.shared.center
            }
        }
        transitionToStep(
            .review,
            editingFromReview: false,
            focusZoomDelta: Locations.shared.MARKER_ZOOM_DELTA
        )
        if useDeviceLocation && location == nil {
            requestDeviceLocation(focusAfterFetch: true)
        }
    }

    private func transitionToStep(
        _ next: SubmitStep,
        editingFromReview: Bool = false,
        focusZoomDelta: Double? = nil
    ) {
        dismissActiveKeyboard()
        isEditingLocationFromReview = editingFromReview
        withAnimation(.spring(response: 0.30, dampingFraction: 0.86)) {
            step = next
        }
        if next == .manualLocation {
            let effective = location ?? locationManager.currentLocation ?? Locations.shared.center
            if location == nil {
                location = effective
            }
            syncCoordinateFields(from: effective)
        }
        onStepPresentationChange(
            next.isCompact,
            next == .manualLocation,
            next.showsPin,
            focusZoomDelta
        )
    }

    private func syncCoordinateFields(from coords: UserLocationDto) {
        if Double(latText.trimmingCharacters(in: .whitespaces)) != coords.latitude {
            latText = Self.formatCoordinate(coords.latitude)
        }
        if Double(lngText.trimmingCharacters(in: .whitespaces)) != coords.longitude {
            lngText = Self.formatCoordinate(coords.longitude)
        }
    }

    private static func formatCoordinate(_ value: Double) -> String {
        let formatted = String(format: "%.6f", value)
        // Trim trailing zeros while preserving clean readability
        var result = formatted
        while result.contains(".") && result.hasSuffix("0") {
            result.removeLast()
        }
        if result.hasSuffix(".") {
            result.removeLast()
        }
        return result
    }

    private func requestDeviceLocation(focusAfterFetch: Bool) {
        locationManager.requestOneShotLocation { loc in
            guard useDeviceLocation else { return }
            location = loc
            syncCoordinateFields(from: loc)
            if focusAfterFetch {
                let delta = step == .confirmLocation
                    ? Self.confirmZoomDelta
                    : Locations.shared.MARKER_ZOOM_DELTA
                onFocusLocation(loc, delta)
            }
        }
    }

    private func submitMarker() async {
        guard let loc = location,
              hasNameAndDescription else {
            return
        }

        dismissActiveKeyboard()
        isSubmitting = true
        error = ""
        defer { isSubmitting = false }

        let request = SubmitMarkerRequestDto(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            description: descriptionText.trimmingCharacters(in: .whitespacesAndNewlines),
            latitude: loc.latitude,
            longitude: loc.longitude,
            type: markerType,
            imageGuids: photoStore.uploadedGuids,
            deepLinkBaseUrl: appState.container.config.deepLinkBaseUrl
        )

        do {
            let pending = try await appState.container.api.submitMarker(request: request)
            let newMarker = pending.toMarkerDto()
            appState.addSavedMarker(
                SavedMarker(
                    id: newMarker.id,
                    name: newMarker.name,
                    type: newMarker.type,
                    latitude: newMarker.latitude,
                    longitude: newMarker.longitude,
                    categories: [
                        SavedMarkerCategory.companion.AUTHORED,
                        SavedMarkerCategory.companion.VISITED,
                    ]
                )
            )
            onSuccess(name.trimmingCharacters(in: .whitespacesAndNewlines))
        } catch let apiError as NSError {
            if apiError.localizedDescription.contains("not accepted") {
                error = "Your submission was not accepted. Please check that the Name and Description are both entered and that the location of the marker looks correct on the map above."
            } else {
                error = "Looks like your submission couldn't be completed. Please try again."
            }
        }
    }
}
