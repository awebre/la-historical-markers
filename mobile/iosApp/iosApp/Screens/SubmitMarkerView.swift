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
    @Published var isLoadingLocalPhotos: Bool = false
    nonisolated static let maxPhotos = Int(PhotoUploadManager.companion.MAX_PHOTOS)
    let maxCapacity: Int

    private var sharedManager: PhotoUploadManager?
    private var apiClient: MarkersApiClient?
    private var thumbnails: [String: UIImage] = [:]
    private var localRawData: [String: Data] = [:]
    private var persistedFileNames: [String: String] = [:]
    private var trackedIds: Set<String> = []
    private var draftPreservedGuids: Set<String> = []
    private var deferredDeleteGuids: [String] = []
    private var inFlightLoadTasks: [UUID: Task<Void, Never>] = [:]
    private var observationTask: Task<Void, Never>?
    var preserveSessionOnDeinit: Bool = false

    init(maxCapacity: Int = PhotoUploadStore.maxPhotos) {
        self.maxCapacity = max(0, min(maxCapacity, Self.maxPhotos))
    }

    deinit {
        observationTask?.cancel()
        for task in inFlightLoadTasks.values {
            task.cancel()
        }
        if !preserveSessionOnDeinit, let api = apiClient, let manager = sharedManager {
            let preserve = draftPreservedGuids
            let orphanGuids = manager.uploadedGuids.filter { !preserve.contains($0) }
            if !orphanGuids.isEmpty {
                Task.detached(priority: .utility) {
                    for guid in orphanGuids {
                        _ = try? await api.deletePhoto(photoGuid: guid)
                    }
                }
            }
        }
        sharedManager?.close()
    }

    var hasPendingUpload: Bool {
        photos.contains { $0.status == .uploading }
    }

    var hasFailedUploads: Bool {
        photos.contains { $0.status == .error }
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
        max(0, maxCapacity - max(photos.count, trackedIds.count))
    }

    private func ensureManager(api: MarkersApiClient) -> PhotoUploadManager {
        apiClient = api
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
        trackedIds.insert(id)
        localRawData[id] = data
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

    func trackLocalPhotoLoad(_ work: @escaping @MainActor () async -> Void) {
        let token = UUID()
        isLoadingLocalPhotos = true
        let task = Task { @MainActor [weak self] in
            defer {
                self?.inFlightLoadTasks.removeValue(forKey: token)
                self?.isLoadingLocalPhotos = !(self?.inFlightLoadTasks.isEmpty ?? true)
            }
            await work()
        }
        inFlightLoadTasks[token] = task
    }

    func waitForPendingPhotoLoads() async {
        while !inFlightLoadTasks.isEmpty {
            let tasks = Array(inFlightLoadTasks.values)
            for task in tasks {
                await task.value
            }
        }
    }

    func addLibraryItems(_ items: [PhotosPickerItem], api: MarkersApiClient) {
        trackLocalPhotoLoad { [weak self] in
            for item in items {
                let data = try? await item.loadTransferable(type: Data.self)
                guard !Task.isCancelled, let self else { return }
                if let data {
                    self.addPhotoData(data, api: api)
                }
            }
        }
    }

    func addCameraImage(_ image: UIImage, api: MarkersApiClient) {
        let manager = ensureManager(api: api)
        guard remainingSlots > 0 else { return }
        let id = UUID().uuidString.lowercased()
        trackedIds.insert(id)
        thumbnails[id] = image
        trackLocalPhotoLoad { [weak self] in
            let data = await Task.detached(priority: .userInitiated) {
                image.jpegData(compressionQuality: 0.92)
            }.value
            guard !Task.isCancelled, let self else { return }
            guard let data else {
                self.trackedIds.remove(id)
                self.thumbnails.removeValue(forKey: id)
                return
            }
            self.localRawData[id] = data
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

    func retryAllFailed(api: MarkersApiClient) {
        let failedIds = photos.filter { $0.status == .error }.map { $0.id }
        for id in failedIds {
            retryUpload(id: id, api: api)
        }
    }

    func deletePhoto(id: String, api: MarkersApiClient) {
        let existingGuid = photos.first(where: { $0.id == id })?.guid
        trackedIds.remove(id)
        thumbnails.removeValue(forKey: id)
        localRawData.removeValue(forKey: id)
        persistedFileNames.removeValue(forKey: id)
        if let guid = existingGuid, draftPreservedGuids.contains(guid) {
            // Defer remote deletion until the draft is saved or submitted so Discard
            // never destroys a photo still referenced by the saved draft.
            if !deferredDeleteGuids.contains(guid) {
                deferredDeleteGuids.append(guid)
            }
            sharedManager?.deletePhoto(id: id, deleteRemote: false)
        } else {
            sharedManager?.deletePhoto(id: id, deleteRemote: true)
        }
    }

    func flushDeferredRemoteDeletes(api: MarkersApiClient) {
        let remainingGuids = Set(uploadedGuids)
        let toDelete = deferredDeleteGuids.filter { !$0.isEmpty && !remainingGuids.contains($0) }
        deferredDeleteGuids.removeAll()
        draftPreservedGuids = remainingGuids
        guard !toDelete.isEmpty else { return }
        Task.detached(priority: .utility) {
            for guid in toDelete {
                _ = try? await api.deletePhoto(photoGuid: guid)
            }
        }
    }

    func discardSession(api: MarkersApiClient) {
        preserveSessionOnDeinit = true
        for task in inFlightLoadTasks.values {
            task.cancel()
        }
        deferredDeleteGuids.removeAll()
        let preserve = draftPreservedGuids
        let orphanGuids = uploadedGuids.filter { !preserve.contains($0) }
        sharedManager?.clear()
        trackedIds.removeAll()
        thumbnails.removeAll()
        localRawData.removeAll()
        persistedFileNames.removeAll()
        guard !orphanGuids.isEmpty else { return }
        Task.detached(priority: .utility) {
            for guid in orphanGuids {
                _ = try? await api.deletePhoto(photoGuid: guid)
            }
        }
    }

    func snapshotDraftPhotos() -> (photos: [DraftPhoto], failedCount: Int) {
        var result: [DraftPhoto] = []
        var failedCount = 0
        for entry in photos {
            let fileName: String
            if let existingFile = persistedFileNames[entry.id] {
                fileName = existingFile
            } else if let raw = localRawData[entry.id] ?? entry.image?.jpegData(compressionQuality: 0.9),
                      let saved = DraftPhotoStore.shared.savePhotoData(raw, preferredId: entry.id) {
                persistedFileNames[entry.id] = saved
                fileName = saved
            } else {
                failedCount += 1
                continue
            }
            result.append(
                DraftPhoto(
                    id: entry.id,
                    localFileName: fileName,
                    uploadedGuid: entry.guid
                )
            )
        }
        return (result, failedCount)
    }

    func restoreFromDraft(_ draft: DraftMarker, api: MarkersApiClient) {
        let manager = ensureManager(api: api)
        manager.clear()
        trackedIds.removeAll()
        thumbnails.removeAll()
        localRawData.removeAll()
        persistedFileNames.removeAll()
        deferredDeleteGuids.removeAll()
        draftPreservedGuids = Set(
            draft.photos
                .compactMap { $0.uploadedGuid?.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
        )

        for draftPhoto in draft.photos {
            trackedIds.insert(draftPhoto.id)
            let data = DraftPhotoStore.shared.loadData(fileName: draftPhoto.localFileName)
            let image = data.flatMap { UIImage(data: $0) }
            if let data {
                localRawData[draftPhoto.id] = data
            }
            if let image {
                thumbnails[draftPhoto.id] = image
            }
            persistedFileNames[draftPhoto.id] = draftPhoto.localFileName

            if let guid = draftPhoto.uploadedGuid, !guid.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                manager.addPreUploadedPhoto(
                    id: draftPhoto.id,
                    localIdentifier: draftPhoto.localFileName,
                    guid: guid
                )
            } else if let data {
                IosPhotoBridge.shared.addPhotoData(
                    manager: manager,
                    id: draftPhoto.id,
                    localIdentifier: draftPhoto.localFileName,
                    data: data
                )
            }
        }
    }
}

// MARK: - Camera UIImagePickerController Wrapper

struct CameraPickerView: UIViewControllerRepresentable {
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

            if photoStore.isLoadingLocalPhotos {
                ProgressView("Loading photos…")
            }

            LahmButton(
                title: "Add Images",
                color: LahmColors.primary,
                style: .tonal,
                systemImage: "photo.badge.plus",
                disabled: disabled || photoStore.isLoadingLocalPhotos || photoStore.remainingSlots == 0,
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
            photoStore.addLibraryItems(newItems, api: appState.container.api)
            pickerItems = []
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
    @ObservedObject private var pushManager = PushNotificationManager.shared

    @Binding var location: UserLocationDto?
    var initialDraft: DraftMarker? = nil
    var bottomClearance: CGFloat = 84
    var keyboardHeight: CGFloat = 0
    let headerDragGesture: AnyGesture<DragGesture.Value>
    let onCancel: () -> Void
    let onDraftSaved: (DraftMarker) -> Void
    let onResumeExistingDraft: (DraftMarker) -> Void
    let onOpenDraftsList: () -> Void
    let onSuccess: (String) -> Void
    let onStepPresentationChange: (_ isCompact: Bool, _ isManual: Bool, _ showPin: Bool, _ focusZoomDelta: Double?) -> Void
    let onFocusLocation: (_ location: UserLocationDto, _ zoomDelta: Double?) -> Void

    @StateObject private var photoStore = PhotoUploadStore()

    @State private var draftId: String? = nil
    @State private var draftCreatedAtEpochMs: Int64 = 0
    @State private var didInitialize = false
    @State private var step: SubmitStep = .start
    @State private var isEditingLocationFromReview = false
    @State private var locationBeforeReviewEdit: UserLocationDto? = nil
    @State private var useDeviceLocation = true
    @State private var coordinatesValid = true
    @State private var isSubmitting = false
    @State private var isSavingDraft = false
    @State private var isCreatingAccount = false
    @State private var locationRequestToken = UUID()
    @State private var error = ""
    @State private var name = ""
    @State private var descriptionText = ""
    @State private var markerType: MarkerType = .official
    @State private var showCancelConfirm = false
    @State private var coordinateFocusTask: Task<Void, Never>? = nil

    // On-device photo auto-fill (runs on full-res local photo)
    @State private var scannedPhotoId: String? = nil
    @State private var isReadingPhoto = false
    @State private var photoAutoFillSkipped = false
    @State private var filledFromPhoto = false
    @State private var photoSuggestion: (title: String, description: String)? = nil
    @State private var preFillSnapshot: (name: String, description: String) = ("", "")
    @State private var lastAutoFilledValues: (name: String, description: String)? = nil
    @State private var photoScanTask: Task<Void, Never>? = nil

    private static let confirmZoomDelta: Double = 0.003

    private var hasNameAndDescription: Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
        !descriptionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var hasDraftableProgress: Bool {
        draftId != nil ||
        step != .start ||
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
        !descriptionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
        !photoStore.photos.isEmpty
    }

    private var canSubmit: Bool {
        location != nil &&
        hasNameAndDescription &&
        !isSubmitting &&
        !photoStore.hasPendingUpload &&
        !photoStore.hasFailedUploads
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
                    .padding(.bottom, floatingBarBottomPadding + (step == .manualLocation ? 124 : 84))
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
            guard !didInitialize else { return }
            didInitialize = true
            if let draft = initialDraft {
                locationRequestToken = UUID()
                draftId = draft.id
                draftCreatedAtEpochMs = draft.createdAtEpochMs
                name = draft.name
                descriptionText = draft.description_
                markerType = draft.type
                useDeviceLocation = false
                if let lat = draft.latitude?.doubleValue, let lng = draft.longitude?.doubleValue {
                    location = UserLocationDto(latitude: lat, longitude: lng)
                } else {
                    location = nil
                }
                if !draft.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                    !draft.description_.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    scannedPhotoId = draft.photos.first?.id
                }
                photoStore.restoreFromDraft(draft, api: appState.container.api)
                step = .review
                onStepPresentationChange(
                    false,
                    false,
                    draft.hasLocation,
                    draft.hasLocation ? Locations.shared.MARKER_ZOOM_DELTA : nil
                )
            } else {
                onStepPresentationChange(true, false, false, nil)
                if let existing = location ?? locationManager.currentLocation {
                    location = existing
                }
                if useDeviceLocation {
                    requestDeviceLocation(focusAfterFetch: false)
                }
            }
        }
        .onChange(of: useDeviceLocation) { _, isDevice in
            guard draftId == nil && step != .review else { return }
            if isDevice {
                requestDeviceLocation(focusAfterFetch: step != .start)
            } else if location == nil {
                let fallback = locationManager.currentLocation ?? Locations.shared.center
                location = fallback
            }
        }
        .onChange(of: photoStore.photos.first?.id) { _, newId in
            handleFirstPhotoChanged(newId: newId)
        }
        .onChange(of: photoStore.photos.first?.image != nil) { _, hasImage in
            if hasImage {
                maybeStartPhotoAutoFill()
            }
        }
        .onChange(of: name) { _, newValue in
            if isReadingPhoto && !newValue.isEmpty {
                photoAutoFillSkipped = true
            }
            if filledFromPhoto, let filled = lastAutoFilledValues,
               newValue != filled.name && descriptionText != filled.description {
                filledFromPhoto = false
            }
        }
        .onChange(of: descriptionText) { _, newValue in
            if isReadingPhoto && !newValue.isEmpty {
                photoAutoFillSkipped = true
            }
            if filledFromPhoto, let filled = lastAutoFilledValues,
               name != filled.name && newValue != filled.description {
                filledFromPhoto = false
            }
        }
        .onDisappear {
            locationRequestToken = UUID()
            photoScanTask?.cancel()
        }
        .alert(
            hasDraftableProgress ? "Save this marker as a draft?" : "Cancel submission?",
            isPresented: $showCancelConfirm
        ) {
            if hasDraftableProgress {
                Button("Save Draft") {
                    saveCurrentDraft()
                }
            }
            Button(hasDraftableProgress ? "Discard" : "Yes, Cancel", role: .destructive) {
                dismissActiveKeyboard()
                locationRequestToken = UUID()
                photoStore.discardSession(api: appState.container.api)
                onCancel()
            }
            Button("Keep Editing", role: .cancel) {}
        } message: {
            Text(
                hasDraftableProgress
                    ? "You can finish and submit this marker later from My Markers when you have better service."
                    : "Are you sure you want to cancel this submission?"
            )
        }
    }

    @ViewBuilder
    private var stepBody: some View {
        switch step {
        case .start:
            if draftId == nil && !appState.draftMarkers.isEmpty {
                savedDraftsStartBanner
            }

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
            Text("Move the map above to position the pin, or enter coordinates below.")
                .font(.system(size: 14))
                .foregroundColor(LahmColors.textSecondary)

            let activeLocation = location ?? locationManager.currentLocation ?? Locations.shared.center
            CoordinateInputFields(
                latitude: activeLocation.latitude,
                longitude: activeLocation.longitude,
                onValidityChange: { coordinatesValid = $0 }
            ) { lat, lng in
                let updated = UserLocationDto(latitude: lat, longitude: lng)
                location = updated
                scheduleCoordinateFocus(updated)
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

            photoAutoFillBanner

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
                HStack(spacing: 10) {
                    Text("Weak signal? Save as a draft and submit later.")
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary)
                    Spacer()
                    Button("Save Draft") {
                        saveCurrentDraft()
                    }
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundColor(LahmColors.primary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(LahmColors.surfaceSecondary, in: Capsule())
                    .overlay(Capsule().strokeBorder(LahmColors.separator, lineWidth: 1))
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 4)
            } else if photoStore.hasFailedUploads {
                HStack(spacing: 10) {
                    Image(systemName: "wifi.slash")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(LahmColors.primary)
                    Text("Some photos couldn't upload yet. Retry when back in service, or save as a draft.")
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
                        .strokeBorder(LahmColors.accent.opacity(0.55), lineWidth: 1)
                )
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
                        requestDeviceLocation(focusAfterFetch: true, explicit: true)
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
                photoAutoFillBanner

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

                if !appState.authSession.isSignedIn {
                    anonymousAccountOptInCard
                } else if !pushManager.submissionUpdatesEnabled && pushManager.isFirebaseAvailable {
                    submissionUpdatesPushCard
                }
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

    @ViewBuilder
    private var photoAutoFillBanner: some View {
        if isReadingPhoto && !photoAutoFillSkipped {
            HStack(spacing: 8) {
                ProgressView()
                    .scaleEffect(0.8)
                    .tint(LahmColors.primary)
                Text("Reading photo...")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundColor(LahmColors.textPrimary)
                Spacer()
                Button("Skip") {
                    photoAutoFillSkipped = true
                }
                .font(.system(size: 12, weight: .semibold))
                .foregroundColor(LahmColors.textSecondary)
                .padding(.horizontal, 10)
                .padding(.vertical, 4)
                .background(LahmColors.lightBackground, in: Capsule())
                .overlay(Capsule().strokeBorder(LahmColors.separator, lineWidth: 1))
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(LahmColors.separator, lineWidth: 1)
            )
        } else if filledFromPhoto {
            HStack(spacing: 6) {
                Image(systemName: "sparkles")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundColor(LahmColors.primary)
                Text("Filled from photo")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(LahmColors.primary)
                Spacer()
                Button("Undo") {
                    if let filled = lastAutoFilledValues {
                        if name == filled.name {
                            name = preFillSnapshot.name
                        }
                        if descriptionText == filled.description {
                            descriptionText = preFillSnapshot.description
                        }
                    } else {
                        name = preFillSnapshot.name
                        descriptionText = preFillSnapshot.description
                    }
                    lastAutoFilledValues = nil
                    filledFromPhoto = false
                }
                .font(.system(size: 12, weight: .semibold))
                .foregroundColor(LahmColors.textSecondary)
                .padding(.horizontal, 10)
                .padding(.vertical, 4)
                .background(LahmColors.lightBackground, in: Capsule())
                .overlay(Capsule().strokeBorder(LahmColors.separator, lineWidth: 1))
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(LahmColors.accent.opacity(0.16), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(LahmColors.accent.opacity(0.45), lineWidth: 1)
            )
        } else if let suggestion = photoSuggestion {
            HStack {
                Button {
                    preFillSnapshot = (name, descriptionText)
                    let appliedName = suggestion.title.isEmpty ? name : suggestion.title
                    let appliedDesc = suggestion.description.isEmpty ? descriptionText : suggestion.description
                    name = appliedName
                    descriptionText = appliedDesc
                    lastAutoFilledValues = (appliedName, appliedDesc)
                    filledFromPhoto = true
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "sparkles")
                            .font(.system(size: 12, weight: .semibold))
                        Text("Fill from photo")
                            .font(.system(size: 12.5, weight: .semibold))
                    }
                    .foregroundColor(LahmColors.primary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(LahmColors.surfaceSecondary, in: Capsule())
                    .overlay(Capsule().strokeBorder(LahmColors.separator, lineWidth: 1))
                }
                .buttonStyle(.plain)
                Spacer()
            }
        }
    }

    private func handleFirstPhotoChanged(newId: String?) {
        if newId != scannedPhotoId {
            photoScanTask?.cancel()
            isReadingPhoto = false
            photoSuggestion = nil
            photoAutoFillSkipped = false
            if filledFromPhoto, let filled = lastAutoFilledValues {
                if name == filled.name {
                    name = preFillSnapshot.name
                }
                if descriptionText == filled.description {
                    descriptionText = preFillSnapshot.description
                }
            }
            filledFromPhoto = false
            lastAutoFilledValues = nil
            scannedPhotoId = nil
        }
        if newId != nil {
            maybeStartPhotoAutoFill()
        }
    }

    private func maybeStartPhotoAutoFill() {
        guard let first = photoStore.photos.first,
              let image = first.image,
              scannedPhotoId != first.id else {
            return
        }
        let targetPhotoId = first.id
        scannedPhotoId = targetPhotoId
        photoAutoFillSkipped = false
        isReadingPhoto = true
        photoScanTask?.cancel()
        photoScanTask = Task {
            defer {
                if scannedPhotoId == targetPhotoId {
                    isReadingPhoto = false
                }
            }
            guard let ocr = try? await OnDeviceIntelligence.extractPlaqueText(from: image),
                  !Task.isCancelled,
                  scannedPhotoId == targetPhotoId else {
                return
            }
            let rawTrimmed = ocr.rawText.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !rawTrimmed.isEmpty else {
                photoSuggestion = nil
                return
            }

            let cleaned: (title: String, description: String)? = await withTaskGroup(of: (String, String)?.self) { group in
                group.addTask {
                    await OnDeviceIntelligence.cleanPlaqueOcrText(rawTrimmed)
                }
                group.addTask {
                    try? await Task.sleep(for: .seconds(5))
                    return nil
                }
                let firstResult = await group.next() ?? nil
                group.cancelAll()
                return firstResult
            }

            guard !Task.isCancelled, scannedPhotoId == targetPhotoId else { return }
            let suggestedTitle = (cleaned?.title.isEmpty == false ? cleaned?.title : nil) ?? ocr.suggestedTitle
            let suggestedDesc = (cleaned?.description.isEmpty == false ? cleaned?.description : nil)
                ?? (ocr.suggestedDescription.isEmpty ? rawTrimmed : ocr.suggestedDescription)

            photoSuggestion = (suggestedTitle, suggestedDesc)

            let nameEmpty = name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            let descEmpty = descriptionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            if !photoAutoFillSkipped && nameEmpty && descEmpty {
                preFillSnapshot = (name, descriptionText)
                name = suggestedTitle
                descriptionText = suggestedDesc
                lastAutoFilledValues = (suggestedTitle, suggestedDesc)
                filledFromPhoto = true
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
                .disabled(isSubmitting)
                .accessibilityLabel("Cancel")
                .accessibilityIdentifier(TestIds.shared.SUBMIT_CANCEL_BUTTON)

                Rectangle()
                    .fill(LahmColors.separator)
                    .frame(width: 1, height: 22)

                Button {
                    saveCurrentDraft()
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "square.and.arrow.down")
                            .font(.system(size: 13.5, weight: .semibold))
                        Text("Save Draft")
                            .font(.system(size: 14, weight: .semibold))
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                    }
                    .foregroundColor(LahmColors.primary)
                    .padding(.horizontal, 13)
                    .frame(height: 46)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(isSubmitting || isSavingDraft)
                .accessibilityIdentifier(TestIds.shared.SUBMIT_SAVE_DRAFT_BUTTON)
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
                let previous = locationBeforeReviewEdit
                location = previous
                transitionToStep(
                    .review,
                    editingFromReview: false,
                    focusZoomDelta: previous != nil ? Locations.shared.MARKER_ZOOM_DELTA : nil,
                    showPinOverride: previous != nil
                )
            }

            Spacer()

            LahmButton(
                title: "Save",
                color: LahmColors.primary,
                style: .solid,
                floating: true,
                disabled: photoStore.hasPendingUpload || !coordinatesValid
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
                        .foregroundColor(
                            (step == .manualLocation && !coordinatesValid)
                                ? LahmColors.textSecondary.opacity(0.45)
                                : LahmColors.primary
                        )
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .padding(.horizontal, 13)
                        .frame(height: 46)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(step == .manualLocation && !coordinatesValid)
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
                    disabled: step == .manualLocation && !coordinatesValid,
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
        guard !(step == .manualLocation && !coordinatesValid) else { return }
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
            requestDeviceLocation(focusAfterFetch: true, explicit: true)
        }
    }

    private func transitionToStep(
        _ next: SubmitStep,
        editingFromReview: Bool = false,
        focusZoomDelta: Double? = nil,
        showPinOverride: Bool? = nil
    ) {
        dismissActiveKeyboard()
        coordinatesValid = true
        isEditingLocationFromReview = editingFromReview
        withAnimation(.spring(response: 0.30, dampingFraction: 0.86)) {
            step = next
        }
        if next == .manualLocation {
            locationRequestToken = UUID()
            let effective = location ?? locationManager.currentLocation ?? Locations.shared.center
            if location == nil {
                location = effective
            }
        }
        let showsPin = showPinOverride ?? (next == .review ? (location != nil) : next.showsPin)
        onStepPresentationChange(
            next.isCompact,
            next == .manualLocation,
            showsPin,
            focusZoomDelta
        )
    }

    private func requestDeviceLocation(focusAfterFetch: Bool, explicit: Bool = false) {
        let token = UUID()
        locationRequestToken = token
        locationManager.requestOneShotLocation(forceFresh: explicit) { loc in
            guard locationRequestToken == token else { return }
            if !explicit {
                guard useDeviceLocation,
                      draftId == nil,
                      step != .review else {
                    return
                }
            }
            location = loc
            if focusAfterFetch {
                let delta = step == .confirmLocation
                    ? Self.confirmZoomDelta
                    : Locations.shared.MARKER_ZOOM_DELTA
                onFocusLocation(loc, delta)
            }
        }
    }

    private var anonymousAccountOptInCard: some View {
        HStack(spacing: 12) {
            Image(systemName: "person.badge.key.fill")
                .font(.system(size: 16, weight: .semibold))
                .foregroundColor(LahmColors.primary)
                .frame(width: 34, height: 34)
                .background(LahmColors.accent.opacity(0.18), in: RoundedRectangle(cornerRadius: 9, style: .continuous))

            VStack(alignment: .leading, spacing: 2) {
                Text("Track this submission?")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundColor(LahmColors.textPrimary)
                Text("Optional anonymous passkey — no email needed.")
                    .font(.system(size: 12))
                    .foregroundColor(LahmColors.textSecondary)
            }

            Spacer(minLength: 4)

            Button {
                Task { await createAnonymousAccountInline() }
            } label: {
                Text(isCreatingAccount ? "Saving..." : "Set Up")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundColor(LahmColors.onPrimary)
                    .padding(.horizontal, 11)
                    .padding(.vertical, 6)
                    .background(LahmColors.primary, in: Capsule())
            }
            .buttonStyle(.plain)
            .disabled(isCreatingAccount || isSubmitting)
        }
        .padding(11)
        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private var submissionUpdatesPushCard: some View {
        HStack(spacing: 12) {
            Image(systemName: "bell.badge.fill")
                .font(.system(size: 16, weight: .semibold))
                .foregroundColor(LahmColors.secondaryPin)
                .frame(width: 34, height: 34)
                .background(LahmColors.secondaryPin.opacity(0.16), in: RoundedRectangle(cornerRadius: 9, style: .continuous))

            VStack(alignment: .leading, spacing: 2) {
                Text("Get notified when reviewed?")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundColor(LahmColors.textPrimary)
                Text("Know when it's approved, merged, or removed.")
                    .font(.system(size: 12))
                    .foregroundColor(LahmColors.textSecondary)
            }

            Spacer(minLength: 4)

            Button {
                Task { await pushManager.setSubmissionUpdatesEnabled(true) }
            } label: {
                Text(pushManager.isUpdating ? "Saving..." : "Notify Me")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundColor(LahmColors.onPrimary)
                    .padding(.horizontal, 11)
                    .padding(.vertical, 6)
                    .background(LahmColors.secondaryPin, in: Capsule())
            }
            .buttonStyle(.plain)
            .disabled(pushManager.isUpdating || isSubmitting)
        }
        .padding(11)
        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private func createAnonymousAccountInline() async {
        guard !isCreatingAccount else { return }
        isCreatingAccount = true
        defer { isCreatingAccount = false }

        do {
            let options = try await appState.container.authApi.requestAnonymousPasskeyRegisterOptions(displayName: nil)
            let credentialJson = try await IosPasskeyProvider.shared.register(optionsJson: options.optionsJson)
            _ = try await appState.container.authSession.completeAnonymousPasskeyRegistration(
                challengeId: options.challengeId,
                credentialJson: credentialJson,
                deviceLabel: IosPasskeyProvider.defaultDeviceLabel
            )
            appState.showToast("Anonymous account ready — submission will be linked.")
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // Cancelled cleanly.
        } catch {
            let raw = error.localizedDescription
            self.error = raw.isEmpty
                ? "Passkeys require iCloud Keychain and a device passcode. You can still submit without an account."
                : raw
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

        let accessToken: String? = appState.authSession.isSignedIn
            ? (try? await appState.container.authSession.getValidAccessToken(forceRefresh: false))
            : nil

        do {
            let pending = try await appState.container.api.submitMarker(
                request: request,
                accessToken: accessToken
            )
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
            photoStore.preserveSessionOnDeinit = true
            photoStore.flushDeferredRemoteDeletes(api: appState.container.api)
            if let existingDraftId = draftId {
                appState.deleteDraft(id: existingDraftId, deleteRemoteUploads: false)
            }
            if appState.authSession.isSignedIn {
                Task { await appState.syncAuthoredMarkers() }
            }
            onSuccess(name.trimmingCharacters(in: .whitespacesAndNewlines))
        } catch let apiError as NSError {
            if apiError.localizedDescription.contains("not accepted") {
                error = "Your submission was not accepted. Please check that the Name and Description are both entered and that the location of the marker looks correct on the map above."
            } else {
                error = "Looks like your submission couldn't be completed. Please try again."
            }
        }
    }

    private func saveCurrentDraft() {
        guard !isSavingDraft else { return }
        dismissActiveKeyboard()
        isSavingDraft = true
        error = ""
        Task { @MainActor in
            defer { isSavingDraft = false }
            await photoStore.waitForPendingPhotoLoads()
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000.0)
            let id = draftId ?? UUID().uuidString.lowercased()
            let createdAt = draftCreatedAtEpochMs > 0 ? draftCreatedAtEpochMs : nowMs
            let snapshot = photoStore.snapshotDraftPhotos()
            if snapshot.failedCount > 0 {
                error = "Could not save \(snapshot.failedCount) \(snapshot.failedCount == 1 ? "photo" : "photos") locally. Please try again."
                return
            }
            let draft = DraftMarker(
                id: id,
                name: name.trimmingCharacters(in: .whitespacesAndNewlines),
                description: descriptionText.trimmingCharacters(in: .whitespacesAndNewlines),
                type: markerType,
                latitude: location.map { KotlinDouble(value: $0.latitude) },
                longitude: location.map { KotlinDouble(value: $0.longitude) },
                photos: snapshot.photos,
                createdAtEpochMs: createdAt,
                updatedAtEpochMs: nowMs
            )
            draftId = id
            draftCreatedAtEpochMs = createdAt
            photoStore.preserveSessionOnDeinit = true
            photoStore.flushDeferredRemoteDeletes(api: appState.container.api)
            appState.saveDraft(draft)
            onDraftSaved(draft)
        }
    }

    @ViewBuilder
    private var savedDraftsStartBanner: some View {
        let count = appState.draftMarkers.count
        if let latest = appState.draftMarkers.first {
            HStack(spacing: 10) {
                Image(systemName: "square.and.pencil")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(SavedCategoryIcon.inkColor(forCategoryType: SavedCategoryIcon.draftsCategoryType))
                    .frame(width: 32, height: 32)
                    .background(
                        SavedCategoryIcon.inkColor(forCategoryType: SavedCategoryIcon.draftsCategoryType).opacity(0.14),
                        in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                    )

                VStack(alignment: .leading, spacing: 1) {
                    Text(count == 1 ? "You have 1 saved draft" : "You have \(count) saved drafts")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)
                    Text(latest.displayTitle)
                        .font(.system(size: 12))
                        .foregroundColor(LahmColors.textSecondary)
                        .lineLimit(1)
                }

                Spacer(minLength: 4)

                Button {
                    locationRequestToken = UUID()
                    if count == 1 {
                        onResumeExistingDraft(latest)
                    } else {
                        onOpenDraftsList()
                    }
                } label: {
                    Text(count == 1 ? "Resume" : "View Drafts")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(LahmColors.onPrimary)
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(LahmColors.primary, in: Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier(TestIds.shared.SUBMIT_RESUME_DRAFT_BANNER)
            }
            .padding(10)
            .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(
                        SavedCategoryIcon.inkColor(forCategoryType: SavedCategoryIcon.draftsCategoryType).opacity(0.45),
                        lineWidth: 1
                    )
            )
        }
    }
}
