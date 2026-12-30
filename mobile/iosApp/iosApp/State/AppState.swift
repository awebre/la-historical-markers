import Foundation
import MapKit
import SwiftUI
import UserNotifications
import Shared

enum AppTab: Hashable {
    case explore
    case myMarkers
    case moderate
    case more
}

enum ContextualOrbMode: Equatable {
    case none
    case addMarker
    case navigate(latitude: Double, longitude: Double)
}

struct AdminDestination: Identifiable, Hashable {
    let markerId: Int32
    let otp: String?

    var isModeratorSession: Bool { otp == nil }
    var id: String { "\(markerId)-\(otp ?? "mod")" }
}

struct AuthSheetRequest: Identifiable, Equatable {
    let id = UUID()
    let initialInviteCode: String?
    let startInInviteMode: Bool
}

@MainActor
final class AppState: ObservableObject {
    let container: AppContainer

    @Published var selectedTab: AppTab = .explore
    @Published var adminDestination: AdminDestination? = nil
    @Published var authSheetRequest: AuthSheetRequest? = nil
    @Published var authSession: AuthSessionSnapshot
    @Published var termsAccepted: Bool
    @Published var savedMarkers: [SavedMarker]
    @Published var draftMarkers: [DraftMarker]
    @Published var pendingResumeDraft: DraftMarker? = nil
    @Published var lastDeletedDraftId: String? = nil
    @Published var deletedDraftNonce: Int = 0
    @Published var openMyMarkersDraftsTrigger: Int = 0
    @Published var openMyMarkersAuthoredTrigger: Int = 0
    @Published var pendingOpenMarkerId: Int32? = nil
    @Published var authoredApprovalStatus: [Int32: Bool] = [:]
    @Published var submissionOutcomes: [SubmissionOutcomeDto] = []
    @Published var toastMessage: String? = nil

    // Shared Explore contextual dock orb state
    @Published var contextualOrb: ContextualOrbMode = .addMarker
    @Published var addMarkerTrigger: Int = 0
    @Published var moderationResetToPendingTrigger: Int = 0
    @Published var requestedModerationTab: String? = nil

    func openModerationTab(_ tabKey: String) {
        requestedModerationTab = tabKey
        selectedTab = .moderate
    }

    func triggerAddMarker() {
        addMarkerTrigger += 1
    }

    var showModerationTab: Bool {
        authSession.isSignedIn && (authSession.user?.isModerator == true || authSession.user?.isAdmin == true)
    }

    var isLocalDevEnvironment: Bool {
        let lower = container.config.apiUrl.lowercased()
        return lower.contains("localhost") || lower.contains("127.0.0.1")
    }

    var inviteUniversalLinkHost: String {
        if let host = URL(string: container.config.apiUrl)?.host?.lowercased(),
           !host.isEmpty,
           host != "localhost",
           host != "127.0.0.1" {
            return host
        }
        return "api.lahistoricalmarkers.com"
    }

    private var toastTask: Task<Void, Never>?
    private var authObserverTask: Task<Void, Never>?
    private var authRestoreTask: Task<Void, Never>?

    init() {
        let info = Bundle.main.infoDictionary ?? [:]
        var resolvedApiUrl = (info["API_URL"] as? String) ?? "http://localhost:5295"
        var resolvedPhotosUrl = (info["PHOTOS_URL"] as? String) ?? "http://localhost:10000/devstoreaccount1/marker-photos"
        #if DEBUG
        let env = ProcessInfo.processInfo.environment
        if let overrideApi = env["LAHM_API_URL"]?.trimmingCharacters(in: .whitespacesAndNewlines), !overrideApi.isEmpty {
            resolvedApiUrl = overrideApi
        } else if let defaultApi = UserDefaults.standard.string(forKey: "LAHM_API_URL")?.trimmingCharacters(in: .whitespacesAndNewlines), !defaultApi.isEmpty {
            resolvedApiUrl = defaultApi
        }
        if let overridePhotos = env["LAHM_PHOTOS_URL"]?.trimmingCharacters(in: .whitespacesAndNewlines), !overridePhotos.isEmpty {
            resolvedPhotosUrl = overridePhotos
        } else if let defaultPhotos = UserDefaults.standard.string(forKey: "LAHM_PHOTOS_URL")?.trimmingCharacters(in: .whitespacesAndNewlines), !defaultPhotos.isEmpty {
            resolvedPhotosUrl = defaultPhotos
        }
        #endif
        let config = AppConfig(
            apiUrl: resolvedApiUrl,
            photosUrl: resolvedPhotosUrl,
            websiteUrl: (info["WEBSITE_URL"] as? String) ?? "https://lahistoricalmarkers.com",
            privacyPolicyUrl: (info["PRIVACY_POLICY_URL"] as? String) ?? "https://lahistoricalmarkers.com/privacy-policy/",
            githubUrl: (info["GITHUB_URL"] as? String) ?? "https://github.com/awebre/la-historical-markers",
            termsUrl: "https://lahistoricalmarkers.com/privacy-policy/",
            deepLinkBaseUrl: "lahm:///admin/marker/"
        )
        let store = UserDefaultsKeyValueStore(defaults: .standard)
        let secureStorage = KeychainTokenStorage()
        let container = AppContainer(config: config, store: store, secureStorage: secureStorage)
        self.container = container
        self.authSession = container.authSession.currentSnapshot
        self.termsAccepted = Self.readBool(container.termsRepository.isAccepted.value)
        self.savedMarkers = Self.readSavedMarkers(container.savedMarkersRepository.savedMarkers.value)
        self.draftMarkers = Self.readDraftMarkers(container.draftMarkersRepository.drafts.value)

        self.authObserverTask = Task { [weak self] in
            var wasSignedIn = false
            for await snapshot in container.authSession.state {
                guard !Task.isCancelled else { break }
                self?.authSession = snapshot
                if snapshot.isSignedIn && !wasSignedIn {
                    await self?.syncAuthoredMarkers()
                } else if !snapshot.isSignedIn && wasSignedIn {
                    self?.container.savedMarkersRepository.clearAuthoredApprovalStatus()
                    self?.authoredApprovalStatus = [:]
                    self?.submissionOutcomes = []
                }
                wasSignedIn = snapshot.isSignedIn
                await PushNotificationManager.shared.syncIfEligible()
            }
        }
        self.authRestoreTask = Task {
            try? await container.authSession.restoreSession()
        }
    }

    deinit {
        toastTask?.cancel()
        authObserverTask?.cancel()
        authRestoreTask?.cancel()
    }

    func presentAuthSheet(inviteCode: String? = nil, startInInviteMode: Bool = false) {
        let trimmed = inviteCode?.trimmingCharacters(in: .whitespacesAndNewlines)
        let nonEmpty = (trimmed?.isEmpty == false) ? trimmed : nil
        authSheetRequest = AuthSheetRequest(
            initialInviteCode: nonEmpty,
            startInInviteMode: startInInviteMode || nonEmpty != nil
        )
    }

    func acceptTerms() {
        container.termsRepository.acceptTerms()
        termsAccepted = Self.readBool(container.termsRepository.isAccepted.value)
    }

    func addSavedMarker(_ marker: SavedMarker) {
        container.savedMarkersRepository.addMarker(marker: marker)
        refreshSavedMarkers()
    }

    func updateSavedMarker(_ marker: SavedMarker) {
        container.savedMarkersRepository.updateMarker(marker: marker)
        refreshSavedMarkers()
    }

    func removeSavedMarker(id: Int32) {
        container.savedMarkersRepository.removeMarker(markerId: id)
        refreshSavedMarkers()
    }

    func findSavedMarker(id: Int32) -> SavedMarker? {
        savedMarkers.first { $0.id == id }
    }

    func allCustomCategories() -> [String] {
        container.savedMarkersRepository.getAllCustomCategories()
    }

    func saveDraft(_ draft: DraftMarker) {
        let existing = container.draftMarkersRepository.findById(draftId: draft.id)
        container.draftMarkersRepository.saveDraft(draft: draft)
        refreshDraftMarkers()
        // Clean up any local photo files that were removed from an updated draft.
        if let existing {
            let keptFiles = Set(draft.photos.map { $0.localFileName })
            let staleFiles = existing.photos
                .map { $0.localFileName }
                .filter { !keptFiles.contains($0) }
            DraftPhotoStore.shared.deletePhotos(fileNames: staleFiles)
        }
    }

    func deleteDraft(id: String, deleteRemoteUploads: Bool = true) {
        guard let removed = container.draftMarkersRepository.removeDraft(draftId: id) else {
            return
        }
        refreshDraftMarkers()
        if deleteRemoteUploads {
            lastDeletedDraftId = id
            deletedDraftNonce += 1
        }
        DraftPhotoStore.shared.deletePhotos(fileNames: removed.photos.map { $0.localFileName })
        if deleteRemoteUploads {
            let guids = removed.photos.compactMap { $0.uploadedGuid }.filter { !$0.isEmpty }
            if !guids.isEmpty {
                let api = container.api
                Task.detached(priority: .utility) {
                    for guid in guids {
                        _ = try? await api.deletePhoto(photoGuid: guid)
                    }
                }
            }
        }
    }

    func resumeDraft(_ draft: DraftMarker) {
        pendingResumeDraft = draft
        selectedTab = .explore
    }

    func openDraftsInMyMarkers() {
        openMyMarkersDraftsTrigger += 1
        selectedTab = .myMarkers
    }

    func openAuthoredInMyMarkers() {
        openMyMarkersAuthoredTrigger += 1
        selectedTab = .myMarkers
    }

    func openMarkerInExplore(markerId: Int32) {
        pendingOpenMarkerId = markerId
        selectedTab = .explore
    }

    func dismissSubmissionOutcome(id: Int64) async {
        container.savedMarkersRepository.removeLocalOutcome(outcomeId: id)
        submissionOutcomes.removeAll { $0.id == id }
        try? await container.authSession.dismissSubmissionOutcome(outcomeId: id)
    }

    func finishAccountDeletion() async {
        authSession = container.authSession.currentSnapshot
        requestedModerationTab = nil
        adminDestination = nil
        openMyMarkersAuthoredTrigger = 0
        let repository = container.savedMarkersRepository
        repository.clearAuthoredApprovalStatus()
        authoredApprovalStatus = [:]
        submissionOutcomes = []
        for marker in savedMarkers {
            let remaining = marker.categories.filter { $0.type != SavedMarkerCategory.companion.TYPE_AUTHORED }
            guard remaining.count != marker.categories.count else { continue }
            if remaining.isEmpty {
                repository.removeMarker(markerId: marker.id)
            } else {
                repository.updateMarker(marker: SavedMarker(
                    id: marker.id, name: marker.name, type: marker.type,
                    latitude: marker.latitude, longitude: marker.longitude, categories: remaining
                ))
            }
        }
        refreshSavedMarkers()
        let notifications = UNUserNotificationCenter.current()
        notifications.removeAllDeliveredNotifications()
        try? await notifications.setBadgeCount(0)
        await PushNotificationManager.shared.clearLocalRegistration(for: self)
    }

    func syncAuthoredMarkers() async {
        guard authSession.isSignedIn else {
            container.savedMarkersRepository.clearAuthoredApprovalStatus()
            authoredApprovalStatus = [:]
            submissionOutcomes = []
            return
        }
        let userId = authSession.user?.id
        if let response = try? await container.authSession.getAuthoredSubmissions() {
            guard container.authSession.currentSnapshot.user?.id == userId else { return }
            container.savedMarkersRepository.syncAuthoredSubmissions(response: response)
            refreshSavedMarkers()
            var map: [Int32: Bool] = [:]
            for marker in response.markers {
                map[marker.id] = marker.isApproved
            }
            authoredApprovalStatus = map
            submissionOutcomes = response.outcomes
            return
        }
        guard let serverMarkers = try? await container.authSession.getAuthoredMarkers() else {
            return
        }
        guard container.authSession.currentSnapshot.user?.id == userId else { return }
        container.savedMarkersRepository.syncAuthoredMarkers(serverAuthored: serverMarkers)
        refreshSavedMarkers()
        var map: [Int32: Bool] = [:]
        for marker in serverMarkers {
            map[marker.id] = marker.isApproved
        }
        authoredApprovalStatus = map
    }

    func showToast(_ message: String, durationSeconds: Double = 3.0) {
        toastTask?.cancel()
        withAnimation(.easeInOut(duration: 0.2)) {
            toastMessage = message
        }
        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(durationSeconds * 1_000_000_000))
            guard !Task.isCancelled else { return }
            await MainActor.run {
                withAnimation(.easeInOut(duration: 0.2)) {
                    self?.toastMessage = nil
                }
            }
        }
    }

    func handleDeepLink(_ url: URL) {
        if let components = URLComponents(url: url, resolvingAgainstBaseURL: false) {
            let scheme = components.scheme?.lowercased() ?? ""
            let host = components.host?.lowercased() ?? ""
            let trimmedPath = components.path.trimmingCharacters(in: CharacterSet(charactersIn: "/")).lowercased()

            // Verified HTTPS Universal Links carry the invite code strictly in the URL fragment (#LAHM-XXXX-XXXX)
            // so the code is never sent to the server or intercepted by unverified custom URL schemes (M3).
            if scheme == "https",
               (host == "api.lahistoricalmarkers.com" || host == inviteUniversalLinkHost),
               (trimmedPath == "invite" || trimmedPath.hasPrefix("invite/")) {
                let rawFragment = (components.fragment ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                let code: String?
                if rawFragment.lowercased().hasPrefix("code=") {
                    code = String(rawFragment.dropFirst(5))
                } else {
                    code = rawFragment.isEmpty ? nil : rawFragment
                }
                adminDestination = nil
                selectedTab = .more
                presentAuthSheet(inviteCode: code, startInInviteMode: true)
                return
            }

            if scheme == "lahm" {
                if host == "invite" || trimmedPath == "invite" {
                    // Do not accept invite codes over the unverified custom URL scheme (M3).
                    adminDestination = nil
                    selectedTab = .more
                    presentAuthSheet(inviteCode: nil, startInInviteMode: true)
                    return
                }

                if host == "admin",
                   let markerIdRaw = components.queryItems?.first(where: { $0.name.lowercased() == "markerid" })?.value,
                   let markerId = Int32(markerIdRaw) {
                    let otp = components.queryItems?.first(where: { $0.name.lowercased() == "otp" })?.value ?? ""
                    adminDestination = AdminDestination(markerId: markerId, otp: otp)
                    return
                }
            }
        }

        guard let destination = DeepLinkParser.shared.parse(rawUrl: url.absoluteString) else {
            return
        }
        switch onEnum(of: destination) {
        case .explore:
            adminDestination = nil
            selectedTab = .explore
        case .myMarkers:
            adminDestination = nil
            selectedTab = .myMarkers
        case .more:
            adminDestination = nil
            selectedTab = .more
        case .adminEdit(let admin):
            adminDestination = AdminDestination(markerId: admin.markerId, otp: admin.otp)
        }
    }

    private func refreshSavedMarkers() {
        savedMarkers = Self.readSavedMarkers(container.savedMarkersRepository.savedMarkers.value)
    }

    private func refreshDraftMarkers() {
        draftMarkers = Self.readDraftMarkers(container.draftMarkersRepository.drafts.value)
    }

    private static func readBool(_ raw: Any?) -> Bool {
        if let boolVal = raw as? Bool { return boolVal }
        if let kotlinBool = raw as? KotlinBoolean { return kotlinBool.boolValue }
        return false
    }

    private static func readSavedMarkers(_ raw: Any?) -> [SavedMarker] {
        (raw as? [SavedMarker]) ?? []
    }

    private static func readDraftMarkers(_ raw: Any?) -> [DraftMarker] {
        (raw as? [DraftMarker]) ?? []
    }
}

extension MarkerDto {
    var coordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }
}

extension SavedMarker {
    var coordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }
}

extension UserLocationDto {
    var coordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }
}

extension RegionDto {
    var mkRegion: MKCoordinateRegion {
        MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: latitude, longitude: longitude),
            span: MKCoordinateSpan(latitudeDelta: latitudeDelta, longitudeDelta: longitudeDelta)
        )
    }

    static func from(_ region: MKCoordinateRegion) -> RegionDto {
        RegionDto(
            latitude: region.center.latitude,
            longitude: region.center.longitude,
            latitudeDelta: region.span.latitudeDelta,
            longitudeDelta: region.span.longitudeDelta
        )
    }
}

enum SavedCategoryIcon {
    static let draftsCategoryType = "Drafts"

    static func systemImage(forCategoryType type: String) -> String {
        switch type {
        case draftsCategoryType:
            return "square.and.pencil"
        case SavedMarkerCategory.companion.TYPE_VISITED:
            return "mappin.and.ellipse"
        case SavedMarkerCategory.companion.TYPE_AUTHORED:
            return "scroll"
        case SavedMarkerCategory.companion.TYPE_FOR_LATER:
            return "bookmark.fill"
        default:
            return "tag"
        }
    }

    static func inkColor(forCategoryType type: String) -> Color {
        switch type {
        case draftsCategoryType:
            return Color.adaptive(light: 0x9A5B13, dark: 0xE5A94C)
        case SavedMarkerCategory.companion.TYPE_VISITED:
            return LahmColors.secondaryPin
        case SavedMarkerCategory.companion.TYPE_AUTHORED:
            return Color.adaptive(light: 0xB08138, dark: 0xD8A962)
        case SavedMarkerCategory.companion.TYPE_FOR_LATER:
            return LahmColors.primary
        default:
            return LahmColors.alert
        }
    }
}

/// Crisp vector map-pin with a knocked-out checkmark inside (matches Set 4 "Pin Check" & Android WhereToVote).
struct PinCheckGlyph: View {
    let size: CGFloat
    let color: Color

    var body: some View {
        Canvas { ctx, canvasSize in
            let w = canvasSize.width
            let h = canvasSize.height
            let s = min(w, h) / 24.0
            let ox = (w - 24.0 * s) / 2.0
            let oy = (h - 24.0 * s) / 2.0

            func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
                CGPoint(x: ox + x * s, y: oy + y * s)
            }

            // Classic teardrop map pin silhouette (explicit cubic Beziers — deterministic in all coord spaces)
            var pin = Path()
            pin.move(to: pt(12, 22))
            pin.addCurve(to: pt(4.8, 9.2), control1: pt(12, 22), control2: pt(4.8, 14.4))
            pin.addCurve(to: pt(12, 2.0), control1: pt(4.8, 5.22), control2: pt(8.02, 2.0))
            pin.addCurve(to: pt(19.2, 9.2), control1: pt(15.98, 2.0), control2: pt(19.2, 5.22))
            pin.addCurve(to: pt(12, 22), control1: pt(19.2, 14.4), control2: pt(12, 22))
            pin.closeSubpath()

            ctx.fill(pin, with: .color(color))

            // Knocked-out checkmark inside the pin head
            var check = Path()
            check.move(to: pt(8.6, 9.4))
            check.addLine(to: pt(10.9, 11.7))
            check.addLine(to: pt(15.6, 7.0))

            ctx.blendMode = .destinationOut
            ctx.stroke(
                check,
                with: .color(.black),
                style: StrokeStyle(lineWidth: 2.2 * s, lineCap: .round, lineJoin: .round)
            )
        }
        .frame(width: size, height: size)
    }
}

struct PassportCategoryGlyph: View {
    let type: String
    let size: CGFloat
    let color: Color

    var body: some View {
        if type == SavedMarkerCategory.companion.TYPE_VISITED {
            PinCheckGlyph(size: size * 1.12, color: color)
        } else {
            Image(systemName: SavedCategoryIcon.systemImage(forCategoryType: type))
                .font(.system(size: size, weight: .semibold))
                .foregroundColor(color)
        }
    }
}
