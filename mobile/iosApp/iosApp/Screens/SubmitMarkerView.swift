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
    @Published var maxCapacity: Int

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

    /// Hands over finished uploads in picked order, stopping at the first unfinished one.
    /// The caller then owns remote cleanup.
    func takeFinishedUploads() -> [(guid: String, image: UIImage?)] {
        var taken: [(guid: String, image: UIImage?)] = []
        for entry in photos {
            guard entry.status == .uploaded, let guid = entry.guid else { break }
            taken.append((guid, entry.image))
            trackedIds.remove(entry.id)
            thumbnails.removeValue(forKey: entry.id)
            localRawData.removeValue(forKey: entry.id)
            persistedFileNames.removeValue(forKey: entry.id)
            sharedManager?.deletePhoto(id: entry.id, deleteRemote: false)
        }
        if !taken.isEmpty { photos.removeFirst(taken.count) }
        return taken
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

struct ImagePreviewPickerView<Leading: View>: View {
    @EnvironmentObject private var appState: AppState
    @ObservedObject private var photoStore: PhotoUploadStore
    private let disabled: Bool
    private let hasLeading: Bool
    private let testId: String
    private let leading: Leading

    @State private var showSourceDialog = false
    @State private var showPhotosPicker = false
    @State private var showCamera = false
    @State private var showCameraUnavailableAlert = false
    @State private var pickerItems: [PhotosPickerItem] = []

    private let columns = [
        GridItem(.adaptive(minimum: 136), spacing: 12)
    ]

    /// `leading` shows photos that are already saved, ahead of the uploads in the same grid.
    init(
        photoStore: PhotoUploadStore,
        disabled: Bool = false,
        hasLeading: Bool,
        testId: String = TestIds.shared.ADD_IMAGES_BUTTON,
        @ViewBuilder leading: () -> Leading
    ) {
        self.photoStore = photoStore
        self.disabled = disabled
        self.hasLeading = hasLeading
        self.testId = testId
        self.leading = leading()
    }

    var body: some View {
        VStack(spacing: 12) {
            if hasLeading || !photoStore.photos.isEmpty {
                LazyVGrid(columns: columns, spacing: 16) {
                    leading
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
                title: "Add Photo",
                color: LahmColors.primary,
                style: .tonal,
                systemImage: "plus",
                disabled: disabled || photoStore.isLoadingLocalPhotos || photoStore.remainingSlots == 0,
                testId: testId
            ) {
                showSourceDialog = true
            }
        }
        .confirmationDialog(
            "Select Photos",
            isPresented: $showSourceDialog,
            titleVisibility: .visible
        ) {
            Button("Choose from Library") {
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

extension ImagePreviewPickerView where Leading == EmptyView {
    init(photoStore: PhotoUploadStore, disabled: Bool = false) {
        self.init(photoStore: photoStore, disabled: disabled, hasLeading: false) { EmptyView() }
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


private enum SubmitStep {
    case location, photos, details, review, notifications

    var heading: String {
        switch self {
        case .location: "Set Location"
        case .photos: "Add Photos"
        case .details: "Marker Details"
        case .review: "Review & Submit"
        case .notifications: "Get Notified?"
        }
    }

    func kicker(editing: Bool) -> String {
        switch self {
        case .location: editing ? "EDIT LOCATION" : "STEP 1 OF 4 · SET LOCATION"
        case .photos: editing ? "EDIT PHOTOS" : "STEP 2 OF 4 · ADD PHOTOS"
        case .details: editing ? "EDIT DETAILS" : "STEP 3 OF 4 · MARKER DETAILS"
        case .review: "STEP 4 OF 4 · REVIEW"
        case .notifications: "OPTIONAL UPDATES"
        }
    }
}

struct SubmitMarkerView: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var locationManager: LocationManager
    @ObservedObject private var pushManager = PushNotificationManager.shared

    @Binding var location: UserLocationDto?
    let locationRequest: UUID
    var initialDraft: DraftMarker? = nil
    var resubmittingMarker: MarkerDto?
    let manualPan: UUID
    @State private var retainedPhotos: [MarkerPhotoEntry] = []
    @State private var hasUserEdited = false
    @FocusState private var coordinateFocused: Bool
    @State private var coordinateBaseline: UserLocationDto?
    @State private var pendingCoordinate: UserLocationDto?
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
    @State private var step: SubmitStep = .location
    @State private var isEditingFromReview = false
    @State private var locationBeforeReviewEdit: UserLocationDto? = nil
    @State private var coordinatesExpanded = false
    @State private var dontAskAgain = false
    @State private var detailsSnapshot: (MarkerType, String, String, Bool)?
    @State private var awaitingPermission = false
    @State private var coordinatesValid = true
    @State private var coordinateFieldsID = UUID()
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

    private var hasNameAndDescription: Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
        !descriptionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var hasDraftableProgress: Bool {
        hasUserEdited && resubmittingMarker == nil && coordinatesValid
    }

    private var canSubmit: Bool {
        location != nil &&
        hasNameAndDescription &&
        !isSubmitting &&
        !photoStore.hasFailedUploads &&
        !photoStore.hasPendingUpload &&
        !photoStore.isLoadingLocalPhotos
    }

    private var isKeyboardVisible: Bool {
        keyboardHeight > 0
    }

    private var floatingBarBottomPadding: CGFloat {
        isKeyboardVisible ? max(bottomClearance, keyboardHeight + 8) : bottomClearance
    }

    var body: some View {
        VStack(spacing: 0) {

            HStack {
                if step == .notifications {
                    backButton
                }
                VStack(alignment: .leading, spacing: 2) {
                    BrassKicker(text: resubmittingMarker == nil ? step.kicker(editing: isEditingFromReview) : "EDIT & RESUBMIT")
                    Text(resubmittingMarker != nil && step == .review ? "Fix & Resubmit" : step.heading)
                        .font(LahmTypography.serifHeading(19, weight: .bold))
                        .foregroundColor(LahmColors.textPrimary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
                .onTapGesture { dismissActiveKeyboard() }
                .highPriorityGesture(headerDragGesture)
                if step != .review && step != .notifications && !isEditingFromReview && hasUserEdited && resubmittingMarker == nil {
                    Button("Save Draft", action: saveCurrentDraft)
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(LahmColors.primary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(LahmColors.surfaceSecondary, in: Capsule())
                        .disabled(!coordinatesValid)
                        .opacity(coordinatesValid ? 1 : 0.45)
                        .accessibilityIdentifier(TestIds.shared.SUBMIT_HEADER_SAVE_DRAFT_BUTTON)
                }
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 10)
            Rectangle().fill(LahmColors.separator).frame(height: 0.5)
            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: step == .review ? 20 : 12) {
                        if let marker = resubmittingMarker {
                            moderatorFeedback(marker)
                        }
                        if !error.isEmpty {
                            LahmAlert(text: error) { error = "" }
                            if step == .review && resubmittingMarker == nil {
                                Button("Weak signal? Save as a draft and submit later.", action: saveCurrentDraft)
                                    .foregroundColor(LahmColors.primary)
                            }
                        }
                        stepBody
                    }
                    .font(.system(size: 14.5))
                    .foregroundColor(LahmColors.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 18)
                    .padding(.top, 14)
                    .padding(.bottom, step == .location ? 32 : 12)
                }
                .onChange(of: coordinateFocused) { _, focused in
                    if !focused && coordinatesValid { coordinateBaseline = nil }
                }
                .task(id: CoordinateScrollState(focused: coordinateFocused, expanded: coordinatesExpanded,
                                                valid: coordinatesValid, keyboardHeight: keyboardHeight)) {
                    guard step == .location, coordinateFocused || !coordinatesValid else { return }
                    try? await Task.sleep(for: .milliseconds(250))
                    guard !Task.isCancelled else { return }
                    withAnimation(.easeOut(duration: 0.2)) {
                        proxy.scrollTo("coordinateEnd", anchor: .bottom)
                    }
                }
            }
            .id(step)
            .scrollDismissesKeyboard(.interactively)
            if step == .notifications {
                VStack(spacing: 4) { notificationActions }
                    .padding(.horizontal, 18)
                    .padding(.bottom, floatingBarBottomPadding)
            } else {
                FloatingGlassActionBar(bottomPadding: floatingBarBottomPadding,
                                       scrimColor: LahmColors.lightBackground,
                                       externalKeyboardVisible: isKeyboardVisible) {
                    stepFooter
                }
            }
        }
        .disabled(isSavingDraft || isSubmitting || isCreatingAccount)
        .onChange(of: manualPan) { _, _ in
            resetCoordinateFields()
            hasUserEdited = true
            cancelLocationWork()
        }
        .onChange(of: markerType) { _, _ in hasUserEdited = true }
        .onChange(of: locationRequest) { _, _ in requestDeviceLocation(explicit: true) }
        .onChange(of: locationManager.authorizationStatus) { _, status in
            if awaitingPermission && (status == .denied || status == .restricted) {
                permissionDenied()
            }
        }
        .onAppear {
            guard !didInitialize else { return }
            didInitialize = true
            if let marker = resubmittingMarker {
                name = marker.name
                descriptionText = marker.description_
                markerType = marker.type
                retainedPhotos = marker.displayPhotoEntries(photosBaseUrl: appState.container.config.photosUrl)
                photoStore.maxCapacity = PhotoUploadStore.maxPhotos - retainedPhotos.count
                transition(.review)
            } else if let draft = initialDraft {
                hasUserEdited = true
                locationRequestToken = UUID()
                draftId = draft.id
                draftCreatedAtEpochMs = draft.createdAtEpochMs
                name = draft.name
                descriptionText = draft.description_
                markerType = draft.type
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

                location = location ?? locationManager.currentLocation ?? Locations.shared.center
                transition(.location)
            }
        }
        .onChange(of: photoStore.photos.first?.id) { _, newId in
            hasUserEdited = true
            handleFirstPhotoChanged(newId: newId)
        }
        .onChange(of: photoStore.photos.first?.image != nil) { _, hasImage in
            if hasImage {
                maybeStartPhotoAutoFill()
            }
        }
        .onChange(of: name) { _, newValue in
            hasUserEdited = true
            if isReadingPhoto && !newValue.isEmpty {
                photoAutoFillSkipped = true
            }
            if filledFromPhoto, let filled = lastAutoFilledValues,
               newValue != filled.name && descriptionText != filled.description {
                filledFromPhoto = false
            }
        }
        .onChange(of: descriptionText) { _, newValue in
            hasUserEdited = true
            if isReadingPhoto && !newValue.isEmpty {
                photoAutoFillSkipped = true
            }
            if filledFromPhoto, let filled = lastAutoFilledValues,
               name != filled.name && newValue != filled.description {
                filledFromPhoto = false
            }
        }
        .onDisappear {
            cancelLocationWork()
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

    private struct CoordinateScrollState: Equatable {
        let focused: Bool
        let expanded: Bool
        let valid: Bool
        let keyboardHeight: CGFloat
    }

    private func moderatorFeedback(_ marker: MarkerDto) -> some View {
        let note = Text(marker.activeRejectionReason ?? "Review your marker before resubmitting.")
            .font(.subheadline).foregroundColor(LahmColors.textPrimary)
            .fixedSize(horizontal: false, vertical: true)
        return VStack(alignment: .leading, spacing: 4) {
            if step == .location {
                DisclosureGroup {
                    note
                } label: {
                    BrassKicker(text: "Moderator Feedback")
                }
            } else {
                BrassKicker(text: "Moderator Feedback")
                note
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12).background(LahmColors.accent.opacity(0.15))
    }

    private var hasUnsavedChanges: Bool {
        guard let marker = resubmittingMarker else { return hasUserEdited }
        let original = marker.displayPhotoEntries(photosBaseUrl: appState.container.config.photosUrl)
        return name != marker.name || descriptionText != marker.description_ || markerType != marker.type ||
            location?.latitude != marker.latitude || location?.longitude != marker.longitude ||
            !photoStore.photos.isEmpty || retainedPhotos.map(\.guid) != original.map(\.guid)
    }

    @ViewBuilder
    private var stepBody: some View {
        switch step {

        case .location:
            if !isEditingFromReview && draftId == nil && !appState.draftMarkers.isEmpty {
                savedDraftsStartBanner
            }
            Text("Move the map to place the pin on the marker, use your current location, or edit exact coordinates below.")
            card {
                Button {
                    dismissActiveKeyboard()
                    coordinatesExpanded.toggle()
                    let compact = step == .location && !coordinatesExpanded
                    onStepPresentationChange(compact, true, location != nil, nil)
                } label: {
                    HStack {
                        Text("Coordinates")
                        Spacer()
                        Image(systemName: coordinatesExpanded ? "chevron.up" : "chevron.down")
                    }
                    .frame(minHeight: 24)
                    .contentShape(Rectangle())
                }
                .foregroundColor(LahmColors.primary)
                .font(.system(size: 15, weight: .semibold))
                .accessibilityIdentifier(TestIds.shared.SUBMIT_COORDINATES_TOGGLE)
                if !coordinatesExpanded && !coordinatesValid {
                    Text("Enter valid coordinates to continue.").font(.subheadline.bold()).foregroundColor(LahmColors.alert)
                        .fixedSize(horizontal: false, vertical: true)
                }
                // Keep previews and rollbacks from replacing the text being edited.
                if let input = coordinateBaseline ?? location {
                    CoordinateInputFields(
                        latitude: input.latitude, longitude: input.longitude,
                        onValidityChange: { valid in
                            coordinatesValid = valid
                            if !valid, let baseline = coordinateBaseline, location != baseline {
                                location = baseline
                                onFocusLocation(baseline, Locations.shared.MARKER_ZOOM_DELTA)
                            }
                        },
                        onUserEdit: {
                            if coordinateBaseline == nil { coordinateBaseline = location }
                            hasUserEdited = true
                            cancelLocationWork()
                        }
                    ) { lat, lng in
                        let updated = UserLocationDto(latitude: lat, longitude: lng)
                        pendingCoordinate = updated
                        scheduleCoordinateFocus(updated)
                    }
                    .id(coordinateFieldsID)
                    .focused($coordinateFocused)
                    .frame(height: coordinatesExpanded ? nil : 0)
                    .clipped()
                    .accessibilityHidden(!coordinatesExpanded)
                    .allowsHitTesting(coordinatesExpanded)
                }
            }
            Color.clear.frame(height: 16).id("coordinateEnd")
        case .photos:
            Text("Photos help moderators verify the sign and can pre-fill the text for you.")
            card {
                retainedPhotoStrip
                ImagePreviewPickerView(photoStore: photoStore)
                retryBanner
                if filledFromPhoto || photoSuggestion != nil {
                    Label("Text detected — ready to pre-fill", systemImage: "checkmark.circle.fill")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(LahmColors.checkGreen)
                        .padding(8)
                        .background(LahmColors.checkGreen.opacity(0.12), in: Capsule())
                }
            }
            if !isEditingFromReview {
                Text("Don't have a photo or can't safely take one? That's okay — tap Skip or Next.")
                    .font(.system(size: 13))
            }
        case .details:
            Text("Enter the title and inscription as they appear on the marker.")
            card {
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

            }
        case .review:
            retryBanner
            reviewCards
        case .notifications:
            notifications
        }
    }

    private func card<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8, content: content)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 14)
            .padding(.vertical, 11.5)
            .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1))
    }

    @ViewBuilder
    private var retryBanner: some View {
        if photoStore.hasFailedUploads {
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

        }
    }

    private func badge(_ icon: String) -> some View {
        Image(systemName: icon)
            .font(.system(size: 14.5, weight: .semibold))
            .foregroundColor(LahmColors.primary)
            .frame(width: 30, height: 30)
            .background(LahmColors.primary.opacity(0.13), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    private func edit(_ target: SubmitStep, id: String) -> some View {
        Button("Edit") {
            if target == .location {
                locationBeforeReviewEdit = location
                location = location ?? locationManager.currentLocation ?? Locations.shared.center
            } else if target == .details {
                detailsSnapshot = (markerType, name, descriptionText, filledFromPhoto)
            }
            transition(target, editing: true)
        }
        .font(.system(size: 14, weight: .semibold))
        .foregroundColor(LahmColors.primary)
        .accessibilityIdentifier(id)
    }

    @ViewBuilder
    private var retainedPhotoStrip: some View {
        if !retainedPhotos.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                    ForEach(retainedPhotos, id: \.guid) { photo in
                        VStack {
                            AsyncImage(url: URL(string: photo.url)) { image in
                                image.resizable().scaledToFill()
                            } placeholder: { Image(systemName: "photo") }
                            .frame(width: 64, height: 64).clipShape(RoundedRectangle(cornerRadius: 10))
                            if step == .photos {
                                Button("Remove", role: .destructive) {
                                    retainedPhotos.removeAll { $0.guid == photo.guid }
                                    photoStore.maxCapacity = PhotoUploadStore.maxPhotos - retainedPhotos.count
                                }.font(.caption)
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var reviewCards: some View {
        card {
            HStack(spacing: 12) {
                badge("mappin")
                if let location {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Pin placed on map above").bold().foregroundColor(LahmColors.textPrimary)
                        Text(String(format: "%.4f, %.4f", location.latitude, location.longitude))
                            .font(.system(size: 13))
                    }
                } else {
                    Text("No location set yet").foregroundColor(LahmColors.yellow400)
                }
                Spacer()
                edit(.location, id: TestIds.shared.SUBMIT_REVIEW_EDIT_LOCATION)
            }
        }
        card {
            HStack {
                retainedPhotoStrip
                if photoStore.photos.isEmpty && retainedPhotos.isEmpty {
                    Text("No photos added")
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            ForEach(photoStore.photos) { photo in
                                Group {
                                    if let image = photo.image {
                                        Image(uiImage: image).resizable().scaledToFill()
                                    } else {
                                        Image(systemName: "photo")
                                    }
                                }
                                .frame(width: 60, height: 60)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                        }
                    }
                }
                Spacer()
                edit(.photos, id: TestIds.shared.SUBMIT_REVIEW_EDIT_PHOTOS)
            }
            if photoStore.hasPendingUpload || photoStore.isLoadingLocalPhotos {
                ProgressView("Uploading photos…")
            }
        }
        card {
            HStack {
                LahmCardBadge(text: markerType == .official ? "OFFICIAL STATE MARKER" : "OTHER HISTORICAL SITE")
                Spacer()
                edit(.details, id: TestIds.shared.SUBMIT_REVIEW_EDIT_DETAILS)
            }
            Text(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Untitled marker" : name)
                .font(LahmTypography.serifHeading(17, weight: .bold))
                .foregroundColor(LahmColors.textPrimary)
            Text(descriptionText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "No description added" : descriptionText)
                .lineLimit(3)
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
                Text("Pre-filled from photo")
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

    private func cancelLocationWork() {
        if awaitingPermission { locationManager.cancelOneShotLocation() }
        awaitingPermission = false
        locationRequestToken = UUID()
        coordinateFocusTask?.cancel()
        pendingCoordinate = nil
    }

    private func scheduleCoordinateFocus(_ coords: UserLocationDto) {
        coordinateFocusTask?.cancel()
        coordinateFocusTask = Task {
            try? await Task.sleep(nanoseconds: 400_000_000)
            guard !Task.isCancelled else { return }
            location = coords
            pendingCoordinate = nil
            onFocusLocation(coords, Locations.shared.MARKER_ZOOM_DELTA)
        }
    }


    private var backButton: some View {
        Button {
            transition(step == .notifications ? .review : step == .photos ? .location : .photos)
        } label: {
            Image(systemName: "chevron.left")
                .frame(width: 46, height: 46)
                .contentShape(Rectangle())
        }
        .foregroundColor(LahmColors.primary)
        .accessibilityLabel("Back")
        .accessibilityIdentifier("submit_back_button")
    }

    private var separator: some View {
        Rectangle().fill(LahmColors.separator).frame(width: 1, height: 22)
    }

    @ViewBuilder
    private var stepFooter: some View {
        if !isEditingFromReview || step != .photos {
            DetachedGlassCluster {
                Button {
                    if !isEditingFromReview, let pendingCoordinate { location = pendingCoordinate }
                    cancelLocationWork()
                    if isEditingFromReview {
                        if step == .location {
                            location = locationBeforeReviewEdit
                        } else if let snapshot = detailsSnapshot {
                            (markerType, name, descriptionText, filledFromPhoto) = snapshot
                        }
                        transition(.review)
                    } else if !hasUnsavedChanges {
                        onCancel()
                    } else {
                        showCancelConfirm = true
                    }
                } label: {
                    HStack {
                        Image(systemName: "xmark")
                        if isEditingFromReview { Text("Cancel edit") }
                    }
                    .foregroundColor(LahmColors.alert)
                    .padding(.horizontal, 14)
                    .frame(minWidth: 46, minHeight: 46)
                    .contentShape(Rectangle())
                }
                .accessibilityLabel(isEditingFromReview ? "Cancel edit" : "Close")
                .accessibilityIdentifier(TestIds.shared.SUBMIT_CANCEL_BUTTON)
                if step == .review && resubmittingMarker == nil {
                    separator
                    Button(action: saveCurrentDraft) {
                        Text("Save Draft")
                            .padding(.horizontal, 13)
                            .frame(height: 46)
                            .contentShape(Rectangle())
                    }
                    .disabled(!coordinatesValid)
                    .accessibilityIdentifier(TestIds.shared.SUBMIT_SAVE_DRAFT_BUTTON)
                } else if !isEditingFromReview && step != .location && step != .review {
                    separator
                    backButton
                    if step == .photos {
                        separator
                        Button { transition(.details) } label: {
                            Text("Skip")
                                .padding(.horizontal, 13)
                                .frame(height: 46)
                                .contentShape(Rectangle())
                        }
                        .accessibilityIdentifier(TestIds.shared.TUTORIAL_SKIP_BUTTON)
                    }
                }
            }
            .buttonStyle(.plain)
            .foregroundColor(LahmColors.primary)
            .font(.system(size: 14, weight: .semibold))
        }
        Spacer()
        if step == .review {
            LahmButton(title: isSubmitting ? "Submitting…" : resubmittingMarker == nil ? "Submit" : "Resubmit", color: LahmColors.primary,
                       style: .solid, floating: true, disabled: !canSubmit, testId: resubmittingMarker == nil ? TestIds.shared.SUBMIT_MARKER_BUTTON : TestIds.shared.SUBMIT_RESUBMIT_BUTTON) {
                if resubmittingMarker == nil && !pushPrefs.currentDismissedSubmissionAlertsPrompt &&
                    (!signedIn || (!pushManager.submissionUpdatesEnabled && pushManager.isFirebaseAvailable)) {
                    transition(.notifications)
                } else {
                    Task { await submitMarker() }
                }
            }
        } else {
            LahmButton(title: isEditingFromReview ? "Done" : step == .details ? "Review" : "Next",
                       color: LahmColors.primary, style: .solid, floating: true,
                       disabled: step == .location && (location == nil || !coordinatesValid),
                       testId: TestIds.shared.TUTORIAL_NEXT_BUTTON) {
                if let pendingCoordinate { location = pendingCoordinate }
                if isEditingFromReview || step == .details {
                    transition(.review)
                } else {
                    transition(step == .location ? .photos : .details)
                }
            }
        }
    }

    private func transition(_ target: SubmitStep, editing: Bool = false) {
        dismissActiveKeyboard()
        cancelLocationWork()
        coordinateBaseline = nil
        coordinatesExpanded = false
        coordinatesValid = true
        error = ""
        step = target
        isEditingFromReview = editing
        let compact = target == .location
        onStepPresentationChange(compact, compact, location != nil, location == nil ? nil : Locations.shared.MARKER_ZOOM_DELTA)
    }

    private func resetCoordinateFields() {
        coordinateBaseline = nil
        coordinatesValid = true
        coordinateFieldsID = UUID()
    }

    private func permissionDenied() {
        cancelLocationWork()
        error = "Location permission is off — move the map or edit coordinates below."
    }

    private func requestDeviceLocation(explicit: Bool) {
        guard step == .location else { return }
        hasUserEdited = true
        cancelLocationWork()
        if locationManager.authorizationStatus == .denied || locationManager.authorizationStatus == .restricted {
            permissionDenied()
            return
        }
        awaitingPermission = true
        coordinateFocusTask?.cancel()
        let token = UUID()
        locationRequestToken = token
        locationManager.requestOneShotLocation(forceFresh: explicit) { loc in
            guard locationRequestToken == token else { return }
            awaitingPermission = false
            error = ""
            resetCoordinateFields()
            location = loc
            onFocusLocation(loc, Locations.shared.MARKER_ZOOM_DELTA)
        }
    }

    private var signedIn: Bool { appState.authSession.isSignedIn }
    private var pushPrefs: PushPreferencesRepository { appState.container.pushPreferencesRepository }
    private let alertDescription = "Get a push alert when your marker is approved, merged, rejected, or removed."

    private func notificationRow(_ icon: String, _ title: String, _ subtitle: String) -> some View {
        HStack(spacing: 12) {
            badge(icon)
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.system(size: 15, weight: .semibold)).foregroundColor(LahmColors.textPrimary)
                Text(subtitle).font(.system(size: 13))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 11.5)
    }

    @ViewBuilder
    private var notifications: some View {
        Text(alertDescription)
        VStack(alignment: .leading, spacing: 0) {
            if !signedIn {
                notificationRow("person.crop.circle.badge.plus", "Create an anonymous account",
                                "Track your submissions in My Markers. No email or password needed.")
                if pushManager.isFirebaseAvailable {
                    Rectangle().fill(LahmColors.separator).frame(height: 0.5).padding(.leading, 54)
                }
            }
            if pushManager.isFirebaseAvailable {
                notificationRow("bell.fill", "Allow notifications",
                                "Your phone will ask permission to send review updates.")
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(LahmColors.separator, lineWidth: 1))
        if !signedIn {
            Button("Already have an account? Sign in") {
                Task { await configureAccount(login: true) }
            }
            .foregroundColor(LahmColors.primary)
        }
        Toggle("Don't ask me again", isOn: $dontAskAgain)
            .font(.system(size: 13))
            .tint(LahmColors.primary)
            .accessibilityIdentifier(TestIds.shared.SUBMIT_NOTIFICATIONS_DONT_ASK_TOGGLE)
    }

    @ViewBuilder
    private var notificationActions: some View {
        LahmButton(title: signedIn ? "Turn on alerts & submit" : "Set up alerts & submit",
                   color: LahmColors.primary, style: .solid, fullWidth: true,
                   testId: TestIds.shared.SUBMIT_NOTIFICATIONS_ENABLE_BUTTON) {
            Task { await configureAccount(login: false) }
        }
        Button(signedIn ? "Submit without alerts" : "Submit without tracking") {
            if dontAskAgain { pushPrefs.setDismissedSubmissionAlertsPrompt(dismissed: true) }
            Task { await submitMarker() }
        }
        .frame(maxWidth: .infinity, minHeight: 44)
        .foregroundColor(LahmColors.primary)
        .accessibilityIdentifier(TestIds.shared.SUBMIT_NOTIFICATIONS_SKIP_BUTTON)
        if isCreatingAccount || isSubmitting { ProgressView().frame(maxWidth: .infinity) }
    }

    private func configureAccount(login: Bool) async {
        guard !isCreatingAccount && !isSubmitting else { return }
        isCreatingAccount = true
        defer { isCreatingAccount = false }
        error = ""
        do {
            if login {
                let options = try await appState.container.authApi.requestPasskeyLoginOptions(userName: nil)
                let credential = try await IosPasskeyProvider.shared.authenticate(optionsJson: options.optionsJson)
                _ = try await appState.container.authSession.completePasskeyLogin(
                    challengeId: options.challengeId, credentialJson: credential,
                    deviceLabel: IosPasskeyProvider.defaultDeviceLabel
                )
            } else if !signedIn {
                let options = try await appState.container.authApi.requestAnonymousPasskeyRegisterOptions(displayName: nil)
                let credentialJson = try await IosPasskeyProvider.shared.register(optionsJson: options.optionsJson)
                _ = try await appState.container.authSession.completeAnonymousPasskeyRegistration(
                    challengeId: options.challengeId,
                    credentialJson: credentialJson,
                    deviceLabel: IosPasskeyProvider.defaultDeviceLabel
                )
            }
            appState.authSession = appState.container.authSession.currentSnapshot
            if login && pushManager.isFirebaseAvailable && !pushManager.submissionUpdatesEnabled { return }
            if !login && pushManager.isFirebaseAvailable {
                await pushManager.setSubmissionUpdatesEnabled(true)
            }
            await submitMarker()
        } catch {
            self.error = login ? "Couldn't sign in. Try again or skip." : "Couldn't create your account. Try again or skip."
        }
    }

    private func submitMarker() async {
        guard canSubmit, let loc = location,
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
            if let marker = resubmittingMarker {
                let owner = appState.authSession.user?.id
                guard let accessToken else { error = "Sign in again to resubmit."; return }
                let photos = retainedPhotos.map(\.guid) + photoStore.uploadedGuids
                let original = marker.displayPhotoEntries(photosBaseUrl: appState.container.config.photosUrl).map(\.guid)
                let updated = try await appState.container.authApi.resubmitMarker(
                    accessToken: accessToken, markerId: marker.id,
                    request: ResubmitMarkerRequestDto(name: request.name, description: request.description_,
                        latitude: loc.latitude, longitude: loc.longitude, type: markerType.rawValue,
                        photoGuids: original == photos ? nil : photos))
                photoStore.preserveSessionOnDeinit = true
                if let owner, owner == appState.container.authSession.currentSnapshot.user?.id {
                    appState.recordResubmission(updated)
                }
                onSuccess(updated.name)
                return
            }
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
            transition(.review)
            if apiError.localizedDescription.contains("not accepted") {
                error = "Your submission was not accepted. Please check that the Name and Description are both entered and that the location of the marker looks correct on the map above."
            } else {
                error = "Looks like your submission couldn't be completed. Please try again."
            }
        }
    }

    private func saveCurrentDraft() {
        guard !isSavingDraft, coordinatesValid, resubmittingMarker == nil else { return }
        if let pendingCoordinate { location = pendingCoordinate }
        cancelLocationWork()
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
            let savedLocation = coordinatesValid ? location : nil
            let draft = DraftMarker(
                id: id,
                name: name.trimmingCharacters(in: .whitespacesAndNewlines),
                description: descriptionText.trimmingCharacters(in: .whitespacesAndNewlines),
                type: markerType,
                latitude: savedLocation.map { KotlinDouble(value: $0.latitude) },
                longitude: savedLocation.map { KotlinDouble(value: $0.longitude) },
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
