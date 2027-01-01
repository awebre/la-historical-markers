import MapKit
import SwiftUI
import UIKit
import Shared

enum ModerationTab: String, CaseIterable, Identifiable {
    case pending
    case rejected
    case reports
    case feedback
    case invites
    case passkeys
    case duplicates

    var id: String { rawValue }

    var title: String {
        switch self {
        case .pending: return "Pending"
        case .rejected: return "Rejected"
        case .reports: return "Reports"
        case .feedback: return "Feedback"
        case .invites: return "Invites"
        case .passkeys: return "Passkeys"
        case .duplicates: return "Duplicates"
        }
    }

    var systemImage: String {
        switch self {
        case .pending: return "clock.badge.questionmark"
        case .rejected: return "xmark.circle"
        case .reports: return "flag.fill"
        case .feedback: return "bubble.left.and.text.bubble.right"
        case .invites: return "envelope.badge"
        case .passkeys: return "key.fill"
        case .duplicates: return "square.on.square"
        }
    }

    var testId: String {
        switch self {
        case .pending: return TestIds.shared.MODERATION_TAB_PENDING
        case .rejected: return TestIds.shared.MODERATION_TAB_REJECTED
        case .reports: return TestIds.shared.MODERATION_TAB_REPORTS
        case .feedback: return TestIds.shared.MODERATION_TAB_FEEDBACK
        case .invites: return TestIds.shared.MODERATION_TAB_INVITES
        case .passkeys: return TestIds.shared.MODERATION_TAB_PASSKEYS
        case .duplicates: return TestIds.shared.MODERATION_TAB_DUPLICATES
        }
    }
}

private enum PendingQueueFilter: String, CaseIterable, Identifiable {
    case all
    case markers
    case photos

    var id: String { rawValue }
}

private enum PendingQueueItem: Identifiable {
    case marker(MarkerDto)
    case photo(PendingPhotoDto)

    var id: String {
        switch self {
        case .marker(let m): return "marker-\(m.id)"
        case .photo(let p): return "photo-\(p.id)"
        }
    }

    var rawTimestamp: String {
        switch self {
        case .marker(let m): return m.createdTimestamp
        case .photo(let p): return p.createdAtUtc
        }
    }
}

private struct ModerationZoomedPhoto: Identifiable {
    let id = UUID()
    let urlString: String
}

struct ModerationDashboardView: View {
    @EnvironmentObject private var appState: AppState
    let initialTab: ModerationTab
    let embeddedInTab: Bool
    let onDismiss: () -> Void

    @State private var selectedTab: ModerationTab
    @State private var editingDestination: AdminDestination? = nil

    @State private var rejectedMarkers: [MarkerDto] = []
    @State private var rejectedError = ""
    @State private var loadingRejected = false
    @State private var permanentDeleteTarget: MarkerDto?

    // Pending
    @State private var pendingMarkers: [MarkerDto] = []
    @State private var pendingPhotos: [PendingPhotoDto] = []
    @State private var pendingFilter: PendingQueueFilter = .all
    @State private var isLoadingPending = false
    @State private var pendingError = ""
    @State private var busyPendingPhotoIds: Set<Int32> = []
    @State private var pendingPhotoToReject: PendingPhotoDto? = nil
    @State private var zoomedPhoto: ModerationZoomedPhoto? = nil

    // Reports
    @State private var reports: [MarkerReportDto] = []
    @State private var showResolvedReports = false
    @State private var isLoadingReports = false
    @State private var reportsError = ""
    @State private var resolvingReportIds: Set<Int32> = []

    // Feedback
    @State private var feedbackItems: [FeedbackItemDto] = []
    @State private var showReviewedFeedback = false
    @State private var isLoadingFeedback = false
    @State private var feedbackError = ""
    @State private var reviewingFeedbackIds: Set<Int32> = []

    // Invites
    @State private var invites: [InviteSummaryDto] = []
    @State private var isLoadingInvites = false
    @State private var invitesError = ""
    @State private var inviteEmail = ""
    @State private var inviteRole = "Moderator"
    @State private var isSendingInvite = false
    @State private var busyInviteIds: Set<String> = []

    // Passkeys
    @State private var passkeys: [PasskeySummaryDto] = []
    @State private var isLoadingPasskeys = false
    @State private var passkeysError = ""
    @State private var isAddingPasskey = false
    @State private var isCreatingLinkCode = false
    @State private var deviceLinkCode: DeviceLinkCodeResponse? = nil
    @State private var passkeyToRevoke: PasskeySummaryDto? = nil

    // Duplicates Audit (server-side)
    @State private var duplicatePairs: [ServerDuplicatePairDto] = []
    @State private var duplicatesScannedCount: Int32 = 0
    @State private var showDismissedDuplicates = false
    @State private var isLoadingDuplicates = false
    @State private var duplicatesError = ""
    @State private var duplicatePairVerdicts: [String: SemanticDuplicateVerdict] = [:]
    @State private var judgingPairKeys: Set<String> = []
    @State private var busyPairKeys: Set<String> = []
    @State private var duplicateMarkerToDelete: MarkerDto? = nil
    @State private var markerToReject: MarkerDto? = nil
    @State private var pendingMarkerToDelete: MarkerDto? = nil
    @State private var duplicateMarkerToDeleteWithReason: MarkerDto? = nil
    @State private var mergingDestination: MergeDestination? = nil

    init(
        initialTab: ModerationTab = .pending,
        embeddedInTab: Bool = false,
        onDismiss: @escaping () -> Void = {}
    ) {
        self.initialTab = initialTab
        self.embeddedInTab = embeddedInTab
        self.onDismiss = onDismiss
        _selectedTab = State(initialValue: initialTab)
    }

    private var user: AuthUserDto? { appState.authSession.user }
    private var isAdmin: Bool { user?.isAdmin == true }
    private var isModerator: Bool { user?.isModerator == true }

    private var availableTabs: [ModerationTab] {
        var tabs: [ModerationTab] = []
        if isModerator {
            tabs.append(contentsOf: [.pending, .rejected, .reports, .feedback])
        }
        if isAdmin {
            tabs.append(.invites)
        }
        tabs.append(.passkeys)
        if isModerator {
            tabs.append(.duplicates)
        }
        return tabs
    }

    var body: some View {
        VStack(spacing: 0) {
            headerBar

            tabStrip

            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 0.5)

            Group {
                switch selectedTab {
                case .rejected: rejectedTabContent
                case .pending:
                    pendingTabContent
                case .reports:
                    reportsTabContent
                case .feedback:
                    feedbackTabContent
                case .invites:
                    invitesTabContent
                case .passkeys:
                    passkeysTabContent
                case .duplicates:
                    duplicatesTabContent
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if embeddedInTab {
                    Color.clear.frame(height: 84)
                }
            }
            .background(LahmColors.mediumBackground.ignoresSafeArea())
        }
        .onAppear {
            if !availableTabs.contains(selectedTab) {
                selectedTab = availableTabs.first ?? .passkeys
            }
        }
        .onChange(of: appState.selectedTab) { _, newTab in
            if embeddedInTab && newTab == .moderate {
                Task { await loadCurrentTab() }
            }
        }
        .onChange(of: appState.moderationResetToPendingTrigger) { _, _ in
            if embeddedInTab && availableTabs.contains(.pending) {
                selectedTab = .pending
                Task { await loadPending() }
            }
        }
        .onChange(of: appState.requestedModerationTab) { _, requested in
            guard embeddedInTab, let requested else { return }
            let mapped: ModerationTab? = switch requested {
            case "rejected": .rejected
            case "pending": .pending
            case "reports": .reports
            case "feedback": .feedback
            case "duplicates": .duplicates
            case "invites": .invites
            case "passkeys": .passkeys
            default: nil
            }
            if let mapped, availableTabs.contains(mapped) {
                selectedTab = mapped
                Task { await loadCurrentTab() }
            }
            appState.requestedModerationTab = nil
        }
        .task(id: selectedTab) {
            await loadCurrentTab()
        }
        .fullScreenCover(item: $editingDestination) { dest in
            AdminScreen(
                destination: dest,
                onMarkerMutated: {
                    Task {
                        await loadPending()
                        if selectedTab == .rejected { await loadRejected() }
                        if selectedTab == .reports {
                            await loadReports()
                        }
                        if selectedTab == .duplicates {
                            await loadDuplicates()
                        }
                    }
                },
                onDismiss: {
                    editingDestination = nil
                }
            )
            .environmentObject(appState)
        }
        .fullScreenCover(item: $mergingDestination) { dest in
            MergeMarkersView(
                firstMarker: dest.first,
                secondMarker: dest.second,
                photosBaseUrl: appState.container.config.photosUrl,
                onMerged: { _ in
                    Task {
                        await loadPending()
                        await loadDuplicates()
                    }
                },
                onDismiss: {
                    mergingDestination = nil
                }
            )
            .environmentObject(appState)
        }
        .alert(
            "Revoke Passkey?",
            isPresented: Binding(
                get: { passkeyToRevoke != nil },
                set: { if !$0 { passkeyToRevoke = nil } }
            )
        ) {
            Button("Revoke", role: .destructive) {
                if let target = passkeyToRevoke {
                    passkeyToRevoke = nil
                    Task { await revokePasskey(target) }
                }
            }
            Button("Cancel", role: .cancel) {
                passkeyToRevoke = nil
            }
        } message: {
            Text("This device will no longer be able to sign in using \"\(passkeyToRevoke?.name ?? "Passkey")\".")
        }
        .alert(
            "Delete Duplicate Marker?",
            isPresented: Binding(
                get: { duplicateMarkerToDelete != nil && duplicateMarkerToDelete?.hasSubmitter != true },
                set: { if !$0 { duplicateMarkerToDelete = nil } }
            )
        ) {
            Button("Delete", role: .destructive) {
                if let target = duplicateMarkerToDelete {
                    duplicateMarkerToDelete = nil
                    Task { await deleteDuplicateMarker(target, reason: nil) }
                }
            }
            Button("Cancel", role: .cancel) {
                duplicateMarkerToDelete = nil
            }
        } message: {
            Text("Permanently remove \"\(duplicateMarkerToDelete?.name ?? "this marker")\" (#\(duplicateMarkerToDelete?.id ?? 0))? This cannot be undone.")
        }
        .sheet(
            isPresented: Binding(
                get: { duplicateMarkerToDelete?.hasSubmitter == true || duplicateMarkerToDeleteWithReason != nil },
                set: {
                    if !$0 {
                        duplicateMarkerToDelete = nil
                        duplicateMarkerToDeleteWithReason = nil
                    }
                }
            )
        ) {
            if let target = duplicateMarkerToDeleteWithReason ?? duplicateMarkerToDelete {
                DeleteMarkerReasonSheet(
                    markerId: target.id,
                    markerName: target.name.isEmpty ? "Marker #\(target.id)" : target.name,
                    submitterDisplayName: target.submittedByDisplayName,
                    onConfirmDelete: { reason in
                        duplicateMarkerToDelete = nil
                        duplicateMarkerToDeleteWithReason = nil
                        Task { await deleteDuplicateMarker(target, reason: reason) }
                    },
                    onCancel: {
                        duplicateMarkerToDelete = nil
                        duplicateMarkerToDeleteWithReason = nil
                    }
                )
                .presentationDetents([.medium])
            }
        }
        .sheet(
            isPresented: Binding(
                get: { markerToReject != nil },
                set: { if !$0 { markerToReject = nil } }
            )
        ) {
            if let target = markerToReject {
                DeleteMarkerReasonSheet(
                    rejecting: true,
                    markerId: target.id,
                    markerName: target.name.isEmpty ? "Marker #\(target.id)" : target.name,
                    submitterDisplayName: target.submittedByDisplayName,
                    onConfirmDelete: { reason in
                        markerToReject = nil
                        Task { await rejectMarker(target, reason: reason) }
                    },
                    onCancel: {
                        markerToReject = nil
                    }
                )
                .presentationDetents([.medium])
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
            Text("Remove this submitted photo for \"\(pendingPhotoToReject?.markerName.isEmpty == false ? pendingPhotoToReject!.markerName : "Marker #\(pendingPhotoToReject?.markerId ?? 0)")\"? This cannot be undone.")
        }
        .sheet(
            isPresented: Binding(
                get: { pendingPhotoToReject?.hasSubmitter == true },
                set: { if !$0 { pendingPhotoToReject = nil } }
            )
        ) {
            if let target = pendingPhotoToReject {
                RejectPhotoReasonSheet(
                    markerName: target.markerName.isEmpty ? "Marker #\(target.markerId)" : target.markerName,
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
        .fullScreenCover(item: $zoomedPhoto) { item in
            FullScreenPhotoViewer(image: nil, url: URL(string: item.urlString)) {
                zoomedPhoto = nil
            }
        }
    }

    // MARK: - Header & Tab Strip

    private var headerBar: some View {
        ZStack {
            HStack {
                if !embeddedInTab {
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
                }

                Spacer()

                Button {
                    Task { await loadCurrentTab() }
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(LahmColors.lightText)
                        .frame(width: 32, height: 32)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Refresh")
            }

            VStack(spacing: 1) {
                BrassKicker(text: isAdmin ? "ADMINISTRATION" : (isModerator ? "MODERATION" : "ACCOUNT"))
                Text(isModerator ? "Moderation" : "Passkeys")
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
    }

    private var tabStrip: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(availableTabs) { tab in
                        let isSelected = selectedTab == tab
                        Button {
                            withAnimation(.spring(response: 0.24, dampingFraction: 0.85)) {
                                selectedTab = tab
                                proxy.scrollTo(tab, anchor: .center)
                            }
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: tab.systemImage)
                                    .font(.system(size: 12.5, weight: .semibold))
                                Text(tab.title)
                                    .font(.system(size: 13.5, weight: isSelected ? .bold : .medium))
                                if tab == .pending && totalPendingCount > 0 {
                                    Text("\(totalPendingCount)")
                                        .font(.system(size: 11, weight: .bold))
                                        .foregroundColor(isSelected ? LahmColors.primary : LahmColors.onPrimary)
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 1.5)
                                        .background(
                                            (isSelected ? LahmColors.onPrimary : LahmColors.primary),
                                            in: Capsule()
                                        )
                                }
                            }
                            .foregroundColor(isSelected ? LahmColors.onPrimary : LahmColors.textPrimary)
                            .padding(.horizontal, 13)
                            .padding(.vertical, 8)
                            .background(
                                isSelected ? LahmColors.primary : LahmColors.surfaceSecondary,
                                in: Capsule()
                            )
                            .overlay(
                                Capsule()
                                    .strokeBorder(
                                        isSelected ? Color.clear : LahmColors.separator,
                                        lineWidth: 1
                                    )
                            )
                        }
                        .buttonStyle(.plain)
                        .id(tab)
                        .accessibilityIdentifier(tab.testId)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
            }
            .onChange(of: selectedTab) { _, newTab in
                withAnimation(.easeInOut(duration: 0.22)) {
                    proxy.scrollTo(newTab, anchor: .center)
                }
            }
            .onAppear {
                proxy.scrollTo(selectedTab, anchor: .center)
            }
        }
        .background(LahmColors.lightBackground)
    }

    // MARK: - Pending Tab

    private var totalPendingCount: Int {
        pendingMarkers.count + pendingPhotos.count
    }

    private var filteredPendingItems: [PendingQueueItem] {
        let combined: [PendingQueueItem] = {
            switch pendingFilter {
            case .all:
                return pendingMarkers.map { .marker($0) } + pendingPhotos.map { .photo($0) }
            case .markers:
                return pendingMarkers.map { .marker($0) }
            case .photos:
                return pendingPhotos.map { .photo($0) }
            }
        }()
        return combined.sorted { lhs, rhs in
            let lhsDate = Self.parseDate(lhs.rawTimestamp)
            let rhsDate = Self.parseDate(rhs.rawTimestamp)
            if lhsDate != rhsDate {
                return lhsDate > rhsDate
            }
            return lhs.rawTimestamp > rhs.rawTimestamp
        }
    }

    private var pendingFilterBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                pendingFilterPill(
                    title: "All (\(totalPendingCount))",
                    filter: .all,
                    testId: TestIds.shared.PENDING_FILTER_ALL
                )
                pendingFilterPill(
                    title: "Markers (\(pendingMarkers.count))",
                    filter: .markers,
                    testId: TestIds.shared.PENDING_FILTER_MARKERS
                )
                pendingFilterPill(
                    title: "Photos (\(pendingPhotos.count))",
                    filter: .photos,
                    testId: TestIds.shared.PENDING_FILTER_PHOTOS
                )
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
        }
        .background(LahmColors.mediumBackground)
    }

    private func pendingFilterPill(
        title: String,
        filter: PendingQueueFilter,
        testId: String
    ) -> some View {
        let isSelected = pendingFilter == filter
        return Button {
            withAnimation(.spring(response: 0.24, dampingFraction: 0.85)) {
                pendingFilter = filter
            }
        } label: {
            Text(title)
                .font(.system(size: 12.5, weight: isSelected ? .bold : .semibold))
                .foregroundColor(isSelected ? LahmColors.onPrimary : LahmColors.textPrimary)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(
                    isSelected ? LahmColors.primary : LahmColors.lightBackground,
                    in: Capsule()
                )
                .overlay(
                    Capsule()
                        .strokeBorder(isSelected ? Color.clear : LahmColors.separator, lineWidth: 1)
                )
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(testId)
    }

    private var pendingTabContent: some View {
        let items = filteredPendingItems
        return VStack(spacing: 0) {
            pendingFilterBar

            List {
                if !pendingError.isEmpty {
                    LahmAlert(text: pendingError) { pendingError = "" }
                        .listRowSeparator(.hidden)
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                }

                if isLoadingPending && totalPendingCount == 0 {
                    loadingPlaceholder("Loading pending items...")
                        .listRowSeparator(.hidden)
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                } else if items.isEmpty {
                    emptyPlaceholder(
                        icon: "checkmark.seal.fill",
                        title: pendingEmptyTitle,
                        subtitle: pendingEmptySubtitle
                    )
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                } else {
                    ForEach(items) { item in
                        switch item {
                        case .marker(let marker):
                            pendingQueueRow(marker)
                        case .photo(let photo):
                            pendingPhotoRow(photo)
                                .listRowSeparator(.hidden)
                                .listRowBackground(Color.clear)
                                .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                        }
                    }
                }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .contentMargins(.bottom, 10, for: .scrollContent)
            .refreshable {
                await loadPending()
            }
        }
        .alert(
            "Delete Marker?",
            isPresented: Binding(
                get: { pendingMarkerToDelete != nil && pendingMarkerToDelete?.hasSubmitter != true },
                set: { if !$0 { pendingMarkerToDelete = nil } }
            ),
            presenting: pendingMarkerToDelete
        ) { target in
            Button("Delete", role: .destructive) {
                Task { await deletePendingMarker(target) }
            }
            Button("Cancel", role: .cancel) {}
        } message: { target in
            Text("Permanently remove \"\(displayName(target))\" (#\(target.id))? This cannot be undone.")
        }
        .sheet(
            isPresented: Binding(
                get: { pendingMarkerToDelete?.hasSubmitter == true },
                set: { if !$0 { pendingMarkerToDelete = nil } }
            )
        ) {
            if let target = pendingMarkerToDelete {
                DeleteMarkerReasonSheet(
                    markerId: target.id,
                    markerName: displayName(target),
                    submitterDisplayName: target.submittedByDisplayName,
                    onConfirmDelete: { reason in
                        pendingMarkerToDelete = nil
                        Task { await deletePendingMarker(target, reason: reason) }
                    },
                    onCancel: { pendingMarkerToDelete = nil }
                )
                .presentationDetents([.medium])
            }
        }
    }

    private func displayName(_ marker: MarkerDto) -> String {
        let name = marker.name.trimmingCharacters(in: .whitespacesAndNewlines)
        return name.isEmpty ? "Marker #\(marker.id)" : name
    }

    private var pendingEmptyTitle: String {
        switch pendingFilter {
        case .all: return "All Caught Up"
        case .markers: return "No Pending Markers"
        case .photos: return "No Pending Photos"
        }
    }

    private var pendingEmptySubtitle: String {
        switch pendingFilter {
        case .all: return "No pending markers or community photos right now."
        case .markers: return "No pending marker submissions right now."
        case .photos: return "No pending community photo submissions right now."
        }
    }

    private func pendingPhotoRow(_ photo: PendingPhotoDto) -> some View {
        let baseUrl = appState.container.config.photosUrl
        let newPhotoUrl = photo.photoUrl(photosBaseUrl: baseUrl)
        let coverUrl = photo.coverPhotoUrl(photosBaseUrl: baseUrl)
        let isSetsCover = coverUrl == nil
        let isBusy = busyPendingPhotoIds.contains(photo.id)
        let markerTitle = photo.markerName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? "Marker #\(photo.markerId)"
            : photo.markerName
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

        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                Button {
                    editingDestination = AdminDestination(markerId: photo.markerId, otp: nil)
                } label: {
                    HStack(spacing: 5) {
                        Text(markerTitle)
                            .font(LahmTypography.serifRowTitle(16, weight: .bold))
                            .foregroundColor(LahmColors.textPrimary)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                        Image(systemName: "chevron.right")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundColor(LahmColors.textSecondary)
                    }
                }
                .buttonStyle(.plain)

                Spacer(minLength: 6)

                statusPill(
                    isSetsCover ? "Sets Cover" : "+1 Photo",
                    color: isSetsCover ? LahmColors.primary : LahmColors.secondaryPin
                )
            }

            HStack(spacing: 6) {
                Label(submitterLabel, systemImage: photo.hasSubmitter ? "person.fill" : "person.crop.circle.badge.questionmark")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(LahmColors.textSecondary)
                    .lineLimit(1)

                if !photo.createdAtUtc.isEmpty {
                    Text("•")
                        .foregroundColor(LahmColors.textSecondary.opacity(0.6))
                    Text(Self.formatDate(photo.createdAtUtc))
                        .font(.system(size: 11.5))
                        .foregroundColor(LahmColors.textSecondary.opacity(0.85))
                        .lineLimit(1)
                }
            }

            HStack(spacing: 10) {
                // Current cover column
                VStack(alignment: .leading, spacing: 4) {
                    Text("Current")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(LahmColors.textSecondary)

                    if let coverUrl, let url = URL(string: coverUrl) {
                        Button {
                            zoomedPhoto = ModerationZoomedPhoto(urlString: coverUrl)
                        } label: {
                            pendingPhotoTile(url: url, showExpandBadge: false)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("View current cover photo")
                    } else {
                        VStack(spacing: 5) {
                            Image(systemName: "photo")
                                .font(.system(size: 18, weight: .medium))
                                .foregroundColor(LahmColors.textSecondary.opacity(0.65))
                            Text("No current photo")
                                .font(.system(size: 11, weight: .medium))
                                .foregroundColor(LahmColors.textSecondary)
                                .multilineTextAlignment(.center)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 118)
                        .background(LahmColors.surfaceSecondary.opacity(0.65), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(
                                    LahmColors.separator,
                                    style: StrokeStyle(lineWidth: 1.2, dash: [5, 4])
                                )
                        )
                    }
                }
                .frame(maxWidth: .infinity)

                // New submission column
                VStack(alignment: .leading, spacing: 4) {
                    Text("New submission")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(LahmColors.primary)

                    if let url = URL(string: newPhotoUrl) {
                        Button {
                            zoomedPhoto = ModerationZoomedPhoto(urlString: newPhotoUrl)
                        } label: {
                            pendingPhotoTile(url: url, showExpandBadge: true)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Zoom new photo submission")
                    }
                }
                .frame(maxWidth: .infinity)
            }

            HStack(spacing: 10) {
                LahmButton(
                    title: "Reject",
                    color: LahmColors.alert,
                    style: .tonal,
                    systemImage: "xmark",
                    fullWidth: true,
                    disabled: isBusy,
                    testId: TestIds.shared.PENDING_PHOTO_REJECT_BUTTON
                ) {
                    pendingPhotoToReject = photo
                }

                LahmButton(
                    title: isBusy ? "Working..." : "Approve",
                    color: LahmColors.secondaryPin,
                    style: .solid,
                    foregroundColor: LahmColors.lightText,
                    systemImage: "checkmark",
                    fullWidth: true,
                    disabled: isBusy,
                    testId: TestIds.shared.PENDING_PHOTO_APPROVE_BUTTON
                ) {
                    Task { await approvePendingPhoto(photo) }
                }
            }
            .padding(.top, 2)
        }
        .padding(14)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private func pendingPhotoTile(url: URL, showExpandBadge: Bool) -> some View {
        ZStack(alignment: .topTrailing) {
            AsyncImage(url: url) { phase in
                switch phase {
                case .success(let image):
                    image
                        .resizable()
                        .scaledToFill()
                case .empty:
                    ZStack {
                        LahmColors.surfaceSecondary
                        ProgressView()
                            .scaleEffect(0.8)
                            .tint(LahmColors.primary)
                    }
                case .failure:
                    ZStack {
                        LahmColors.surfaceSecondary
                        Image(systemName: "photo")
                            .font(.system(size: 20, weight: .medium))
                            .foregroundColor(LahmColors.textSecondary.opacity(0.65))
                    }
                @unknown default:
                    LahmColors.surfaceSecondary
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: 118)
            .clipped()

            if showExpandBadge {
                Image(systemName: "arrow.up.left.and.arrow.down.right")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundColor(.white)
                    .padding(5)
                    .background(Color.black.opacity(0.62), in: Circle())
                    .padding(6)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(
                    showExpandBadge ? LahmColors.accent.opacity(0.65) : LahmColors.separator,
                    lineWidth: showExpandBadge ? 1.4 : 1
                )
        )
    }

    private func pendingQueueRow(_ marker: MarkerDto) -> some View {
        Button {
            editingDestination = AdminDestination(markerId: marker.id, otp: nil)
        } label: {
            pendingMarkerRow(marker)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(TestIds.shared.MODERATION_PENDING_MARKER_ROW)
        // No destructive role: it removes the row before the user confirms.
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button {
                markerToReject = marker
            } label: {
                Label("Reject", systemImage: "xmark.circle")
            }
            .tint(LahmColors.primaryDark)
            .accessibilityIdentifier(TestIds.shared.MODERATION_REJECT_BUTTON)

            Button {
                pendingMarkerToDelete = marker
            } label: {
                Label("Delete", systemImage: "trash")
            }
            .tint(LahmColors.alert)
            .accessibilityIdentifier(TestIds.shared.MODERATION_DELETE_PERMANENTLY_BUTTON)
        }
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
        .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
    }

    private func rejectedQueueRow(_ marker: MarkerDto) -> some View {
        VStack(alignment: .trailing, spacing: 4) {
            Button {
                editingDestination = AdminDestination(markerId: marker.id, otp: nil)
            } label: {
                pendingMarkerRow(marker)
            }
            .buttonStyle(.plain)
            Button("Delete Permanently") {
                permanentDeleteTarget = marker
            }
            .buttonStyle(.plain)
            .font(.subheadline.weight(.semibold))
            .foregroundColor(LahmColors.alert)
            .frame(minHeight: 44)
            .accessibilityIdentifier(TestIds.shared.MODERATION_DELETE_PERMANENTLY_BUTTON)
        }
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
        .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
    }

    private var rejectedTabContent: some View {
        List {
            if !rejectedError.isEmpty {
                LahmAlert(text: rejectedError) { rejectedError = "" }
            } else if loadingRejected && rejectedMarkers.isEmpty {
                loadingPlaceholder("Loading rejected markers…")
            } else if rejectedMarkers.isEmpty {
                Text("No rejected markers").foregroundColor(LahmColors.textSecondary)
            }
            ForEach(rejectedMarkers, id: \.id) { marker in rejectedQueueRow(marker) }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .refreshable { await loadRejected() }
        .alert("Delete Permanently?", isPresented: Binding(
            get: { permanentDeleteTarget != nil },
            set: { if !$0 { permanentDeleteTarget = nil } }
        ), presenting: permanentDeleteTarget) { target in
            Button("Delete Permanently", role: .destructive) {
                Task {
                    do {
                        try await appState.container.moderationApi.deleteMarker(markerId: target.id, reason: nil)
                        rejectedMarkers.removeAll { $0.id == target.id }
                    } catch { rejectedError = error.localizedDescription }
                }
            }
            Button("Cancel", role: .cancel) {}
        } message: { target in
            Text("Delete \"\(target.name)\"? This cannot be undone.")
        }
    }

    private func loadRejected() async {
        loadingRejected = true
        rejectedError = ""
        defer { loadingRejected = false }
        do {
            let token = try await appState.container.authSession.getValidAccessToken(forceRefresh: false)
            rejectedMarkers = try await appState.container.moderationApi.getRejectedMarkers(accessToken: token)
        } catch { rejectedError = error.localizedDescription }
    }

    private func pendingMarkerRow(_ marker: MarkerDto) -> some View {
        let photoUrls = marker.displayPhotoUrls(photosBaseUrl: appState.container.config.photosUrl)
        let photoCount = photoUrls.count
        return HStack(alignment: .top, spacing: 12) {
            pendingMarkerThumbnail(marker, photoUrls: photoUrls)

            VStack(alignment: .leading, spacing: 5) {
                Text(marker.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Untitled Marker #\(marker.id)" : marker.name)
                    .font(LahmTypography.serifRowTitle(16.5, weight: .bold))
                    .foregroundColor(LahmColors.textPrimary)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)

                if !marker.description_.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Text(marker.description_)
                        .font(.system(size: 13.5))
                        .foregroundColor(LahmColors.textSecondary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                }

                HStack(spacing: 8) {
                    Label(
                        String(format: "%.4f, %.4f", marker.latitude, marker.longitude),
                        systemImage: "mappin.and.ellipse"
                    )
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundColor(LahmColors.textSecondary)
                    .lineLimit(1)

                    if photoCount > 0 {
                        Text("•")
                            .foregroundColor(LahmColors.textSecondary.opacity(0.6))
                        Label(
                            photoCount == 1 ? "1 photo" : "\(photoCount) photos",
                            systemImage: "photo"
                        )
                        .font(.system(size: 11.5, weight: .medium))
                        .foregroundColor(LahmColors.textSecondary)
                    }
                }
                .padding(.top, 1)

                if marker.isRejected {
                    LahmCardBadge(text: marker.submittedByDisplayName ?? (marker.hasSubmitter ? "Registered submitter" : "Anonymous"))
                    if let date = marker.rejectedAt { Text("Rejected " + Self.formatDate(date)).font(.caption) }
                    if let note = marker.activeRejectionReason { Text(note).font(.subheadline).multilineTextAlignment(.leading) }
                } else if marker.resubmittedAt != nil {
                    LahmCardBadge(text: "Resubmitted")
                }
                if !marker.isRejected && !marker.createdTimestamp.isEmpty {
                    Text(Self.formatDate(marker.createdTimestamp))
                        .font(.system(size: 11.5))
                        .foregroundColor(LahmColors.textSecondary.opacity(0.85))
                }
            }

            Spacer(minLength: 4)

            Image(systemName: "chevron.right")
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(LahmColors.textSecondary)
                .padding(.top, 6)
        }
        .padding(14)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    @ViewBuilder
    private func pendingMarkerThumbnail(_ marker: MarkerDto, photoUrls: [String]) -> some View {
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        ZStack {
            if let first = photoUrls.first, let url = URL(string: first) {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let image):
                        image
                            .resizable()
                            .scaledToFill()
                    case .empty:
                        ZStack {
                            LahmColors.surfaceSecondary
                            ProgressView()
                                .scaleEffect(0.75)
                                .tint(LahmColors.primary)
                        }
                    case .failure:
                        ZStack {
                            LahmColors.surfaceSecondary
                            Image(systemName: "photo")
                                .font(.system(size: 20, weight: .medium))
                                .foregroundColor(LahmColors.textSecondary.opacity(0.65))
                        }
                    @unknown default:
                        LahmColors.surfaceSecondary
                    }
                }
            } else {
                pendingMapFallback(marker)
            }
        }
        .frame(width: 68, height: 68)
        .clipShape(shape)
        .overlay(alignment: .topLeading) {
            if !photoUrls.isEmpty {
                MarkerIconPlaque(type: marker.type, size: 20)
                    .padding(4)
            }
        }
        .overlay(alignment: .bottomTrailing) {
            if photoUrls.count > 1 {
                Text("+\(photoUrls.count - 1)")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 5)
                    .padding(.vertical, 2)
                    .background(Color.black.opacity(0.68), in: Capsule())
                    .padding(4)
            }
        }
        .overlay(
            shape.strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private func pendingMapFallback(_ marker: MarkerDto) -> some View {
        let coord = CLLocationCoordinate2D(latitude: marker.latitude, longitude: marker.longitude)
        let region = MKCoordinateRegion(
            center: coord,
            span: MKCoordinateSpan(latitudeDelta: 0.015, longitudeDelta: 0.015)
        )
        return Map(initialPosition: .region(region), interactionModes: []) {
            Annotation("", coordinate: coord) {
                MarkerIconPlaque(type: marker.type, size: 22)
            }
        }
        .id("\(marker.id)-\(marker.latitude)-\(marker.longitude)")
        .mapStyle(.standard(elevation: .flat, pointsOfInterest: .excludingAll))
        .allowsHitTesting(false)
    }

    // MARK: - Reports Tab

    private var reportsTabContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Toggle(isOn: $showResolvedReports) {
                    Text("Show Resolved Reports")
                        .font(.system(size: 14.5, weight: .medium))
                        .foregroundColor(LahmColors.textPrimary)
                }
                .tint(LahmColors.primary)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                )
                .onChange(of: showResolvedReports) { _, _ in
                    Task { await loadReports() }
                }

                if !reportsError.isEmpty {
                    LahmAlert(text: reportsError) { reportsError = "" }
                }

                if isLoadingReports && reports.isEmpty {
                    loadingPlaceholder("Loading reports...")
                } else if reports.isEmpty {
                    emptyPlaceholder(
                        icon: "flag.slash",
                        title: showResolvedReports ? "No Reports" : "No Open Reports",
                        subtitle: showResolvedReports
                            ? "There are no marker reports yet."
                            : "Every reported marker issue has been resolved."
                    )
                } else {
                    ForEach(reports, id: \.id) { report in
                        reportCard(report)
                    }
                }
            }
            .padding(16)
        }
        .refreshable {
            await loadReports()
        }
    }

    private func reportCard(_ report: MarkerReportDto) -> some View {
        let isResolving = resolvingReportIds.contains(report.id)
        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(report.markerName)
                        .font(LahmTypography.serifRowTitle(16, weight: .bold))
                        .foregroundColor(LahmColors.textPrimary)
                    Text(Self.formatDate(report.createdAt))
                        .font(.system(size: 12))
                        .foregroundColor(LahmColors.textSecondary)
                }
                Spacer()
                if report.isResolved {
                    statusPill("Resolved", color: LahmColors.secondaryPin)
                } else {
                    statusPill("Open", color: LahmColors.alert)
                }
            }

            Text(report.reportText)
                .font(.system(size: 14.5))
                .foregroundColor(LahmColors.textPrimary)
                .fixedSize(horizontal: false, vertical: true)

            HStack(spacing: 10) {
                LahmButton(
                    title: "View Marker",
                    color: LahmColors.primary,
                    style: .tonal,
                    systemImage: "pencil"
                ) {
                    editingDestination = AdminDestination(markerId: report.markerId, otp: nil)
                }

                Spacer()

                if !report.isResolved {
                    LahmButton(
                        title: isResolving ? "Resolving..." : "Resolve",
                        color: LahmColors.secondaryPin,
                        style: .solid,
                        foregroundColor: LahmColors.lightText,
                        systemImage: "checkmark",
                        disabled: isResolving
                    ) {
                        Task { await resolveReport(report) }
                    }
                }
            }
            .padding(.top, 2)
        }
        .padding(15)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    // MARK: - Feedback Tab

    private var feedbackTabContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Toggle(isOn: $showReviewedFeedback) {
                    Text("Show Reviewed Feedback")
                        .font(.system(size: 14.5, weight: .medium))
                        .foregroundColor(LahmColors.textPrimary)
                }
                .tint(LahmColors.primary)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                )
                .onChange(of: showReviewedFeedback) { _, _ in
                    Task { await loadFeedback() }
                }

                if !feedbackError.isEmpty {
                    LahmAlert(text: feedbackError) { feedbackError = "" }
                }

                if isLoadingFeedback && feedbackItems.isEmpty {
                    loadingPlaceholder("Loading feedback...")
                } else if feedbackItems.isEmpty {
                    emptyPlaceholder(
                        icon: "tray",
                        title: showReviewedFeedback ? "No Feedback" : "Inbox Clear",
                        subtitle: showReviewedFeedback
                            ? "No user feedback has been submitted yet."
                            : "All feedback messages have been reviewed."
                    )
                } else {
                    ForEach(feedbackItems, id: \.id) { item in
                        feedbackCard(item)
                    }
                }
            }
            .padding(16)
        }
        .refreshable {
            await loadFeedback()
        }
    }

    private func feedbackCard(_ item: FeedbackItemDto) -> some View {
        let isReviewing = reviewingFeedbackIds.contains(item.id)
        let senderLabel: String = {
            if let email = item.email?.trimmingCharacters(in: .whitespacesAndNewlines), !email.isEmpty {
                return email
            }
            return "Anonymous"
        }()

        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(senderLabel)
                        .font(.system(size: 14.5, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)
                    Text(Self.formatDate(item.createdAt))
                        .font(.system(size: 12))
                        .foregroundColor(LahmColors.textSecondary)
                }
                Spacer()
                if item.isReviewed {
                    statusPill("Reviewed", color: LahmColors.secondaryPin)
                } else {
                    statusPill("New", color: LahmColors.accent)
                }
            }

            Text(item.feedbackText)
                .font(.system(size: 14.5))
                .foregroundColor(LahmColors.textPrimary)
                .fixedSize(horizontal: false, vertical: true)

            if !item.isReviewed {
                HStack {
                    Spacer()
                    LahmButton(
                        title: isReviewing ? "Saving..." : "Mark Reviewed",
                        color: LahmColors.primary,
                        style: .tonal,
                        systemImage: "checkmark.circle",
                        disabled: isReviewing
                    ) {
                        Task { await markFeedbackReviewed(item) }
                    }
                }
            }
        }
        .padding(15)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    // MARK: - Invites Tab (Admin Only)

    private var invitesTabContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if !invitesError.isEmpty {
                    LahmAlert(text: invitesError) { invitesError = "" }
                }

                // New Invite Card
                VStack(alignment: .leading, spacing: 10) {
                    BrassKicker(text: "INVITE MODERATOR")

                    FormGroup(
                        label: "Email Address:",
                        text: $inviteEmail,
                        placeholder: "moderator@example.com",
                        disabled: isSendingInvite,
                        keyboardType: .emailAddress,
                        testId: TestIds.shared.MODERATION_INVITE_EMAIL_INPUT
                    )

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Role:")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(LahmColors.textSecondary)
                            .padding(.horizontal, 2)

                        Picker("Role", selection: $inviteRole) {
                            Text("Moderator").tag("Moderator")
                            Text("Admin").tag("Admin")
                        }
                        .pickerStyle(.segmented)
                        .disabled(isSendingInvite)
                    }
                    .padding(.top, 4)

                    LahmButton(
                        title: isSendingInvite ? "Sending Invite..." : "Send Invite",
                        color: LahmColors.primary,
                        style: .solid,
                        systemImage: "paperplane.fill",
                        fullWidth: true,
                        disabled: isSendingInvite || inviteEmail.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                        testId: TestIds.shared.MODERATION_INVITE_SEND_BUTTON
                    ) {
                        dismissActiveKeyboard()
                        Task { await sendInvite() }
                    }
                    .padding(.top, 6)
                }
                .padding(16)
                .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                )

                // Existing Invites
                VStack(alignment: .leading, spacing: 10) {
                    BrassKicker(text: "SENT INVITES")
                        .padding(.horizontal, 2)

                    if isLoadingInvites && invites.isEmpty {
                        loadingPlaceholder("Loading invites...")
                    } else if invites.isEmpty {
                        emptyPlaceholder(
                            icon: "envelope.open",
                            title: "No Invites Yet",
                            subtitle: "Send an invite above to onboard a new moderator or admin."
                        )
                    } else {
                        ForEach(invites, id: \.id) { invite in
                            inviteCard(invite)
                        }
                    }
                }
            }
            .padding(16)
            .background {
                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture {
                        dismissActiveKeyboard()
                    }
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .refreshable {
            await loadInvites()
        }
    }

    private func inviteCard(_ invite: InviteSummaryDto) -> some View {
        let isBusy = busyInviteIds.contains(invite.id)
        let normalizedStatus = invite.status.lowercased()
        let canResend = normalizedStatus == "pending" || normalizedStatus == "sent" || normalizedStatus == "expired"
        let canRevoke = normalizedStatus == "pending" || normalizedStatus == "sent"

        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(invite.email)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(LahmColors.textPrimary)

                    HStack(spacing: 6) {
                        Text(invite.targetRole)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LahmColors.primary)
                        Text("•")
                            .foregroundColor(LahmColors.textSecondary.opacity(0.6))
                        Text(Self.formatDate(invite.createdAt))
                            .font(.system(size: 12))
                            .foregroundColor(LahmColors.textSecondary)
                    }
                }

                Spacer()

                statusPill(invite.status, color: inviteStatusColor(invite.status))
            }

            if canResend || canRevoke {
                HStack(spacing: 10) {
                    if canResend {
                        LahmButton(
                            title: "Resend",
                            color: LahmColors.primary,
                            style: .tonal,
                            systemImage: "arrow.clockwise",
                            disabled: isBusy
                        ) {
                            Task { await resendInvite(invite) }
                        }
                    }

                    Spacer()

                    if canRevoke {
                        LahmButton(
                            title: "Revoke",
                            color: LahmColors.alert,
                            style: .tonal,
                            systemImage: "xmark.circle",
                            disabled: isBusy
                        ) {
                            Task { await revokeInvite(invite) }
                        }
                    }
                }
            }
        }
        .padding(14)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private func inviteStatusColor(_ status: String) -> Color {
        switch status.lowercased() {
        case "used": return LahmColors.secondaryPin
        case "sent": return LahmColors.primary
        case "pending": return LahmColors.accent
        case "revoked", "expired": return LahmColors.alert
        default: return LahmColors.textSecondary
        }
    }

    // MARK: - Passkeys Tab

    private var passkeysTabContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if !passkeysError.isEmpty {
                    LahmAlert(text: passkeysError) { passkeysError = "" }
                }

                // Actions Card
                VStack(alignment: .leading, spacing: 10) {
                    BrassKicker(text: "ADD OR LINK DEVICES")

                    LahmButton(
                        title: isAddingPasskey ? "Creating Passkey..." : "Add Passkey on This Device",
                        color: LahmColors.primary,
                        style: .solid,
                        systemImage: "plus.circle.fill",
                        fullWidth: true,
                        disabled: isAddingPasskey || isCreatingLinkCode
                    ) {
                        Task { await addPasskeyOnThisDevice() }
                    }

                    LahmButton(
                        title: isCreatingLinkCode ? "Generating Code..." : "Link Another Device",
                        color: LahmColors.primary,
                        style: .tonal,
                        systemImage: "qrcode",
                        fullWidth: true,
                        disabled: isAddingPasskey || isCreatingLinkCode,
                        testId: TestIds.shared.MODERATION_DEVICE_LINK_BUTTON
                    ) {
                        Task { await generateDeviceLinkCode() }
                    }
                }
                .padding(16)
                .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                )

                if let linkCode = deviceLinkCode {
                    deviceLinkCodeCard(linkCode)
                }

                // Registered Passkeys List
                VStack(alignment: .leading, spacing: 10) {
                    BrassKicker(text: "REGISTERED PASSKEYS")
                        .padding(.horizontal, 2)

                    if isLoadingPasskeys && passkeys.isEmpty {
                        loadingPlaceholder("Loading passkeys...")
                    } else if passkeys.isEmpty {
                        emptyPlaceholder(
                            icon: "key.slash",
                            title: "No Passkeys",
                            subtitle: "Add a passkey on this device for seamless passwordless sign-in."
                        )
                    } else {
                        ForEach(passkeys, id: \.credentialIdBase64Url) { passkey in
                            passkeyCard(passkey, canRevoke: passkeys.count > 1)
                        }
                    }
                }
            }
            .padding(16)
        }
        .refreshable {
            await loadPasskeys()
        }
    }

    private func deviceLinkCodeCard(_ link: DeviceLinkCodeResponse) -> some View {
        let sharePayload = "Use this 15-minute Louisiana Historical Markers code on your other device: \(link.code)\nhttps://\(appState.inviteUniversalLinkHost)/invite#\(link.code)"
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                BrassKicker(text: "15-MINUTE DEVICE LINK CODE")
                Spacer()
                Button {
                    withAnimation { deviceLinkCode = nil }
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 18))
                        .foregroundColor(LahmColors.textSecondary)
                }
                .buttonStyle(.plain)
            }

            Text(link.code)
                .font(.system(size: 24, weight: .bold, design: .monospaced))
                .foregroundColor(LahmColors.primary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(LahmColors.accent.opacity(0.6), lineWidth: 1.2)
                )

            Text("Expires \(Self.formatDate(link.expiresAt))")
                .font(.system(size: 12.5))
                .foregroundColor(LahmColors.textSecondary)

            HStack(spacing: 10) {
                LahmButton(
                    title: "Copy Code",
                    color: LahmColors.primary,
                    style: .tonal,
                    systemImage: "doc.on.doc",
                    fullWidth: true
                ) {
                    UIPasteboard.general.setItems(
                        [[UIPasteboard.typeAutomatic: link.code]],
                        options: [
                            .localOnly: true,
                            .expirationDate: Date().addingTimeInterval(300),
                        ]
                    )
                    appState.showToast("Device link code copied (expires from clipboard in 5m).")
                }

                ShareLink(item: sharePayload) {
                    HStack(spacing: 6) {
                        Image(systemName: "square.and.arrow.up")
                            .font(.system(size: 14, weight: .semibold))
                        Text("Share")
                            .font(.system(size: 15, weight: .semibold))
                    }
                    .foregroundColor(LahmColors.onPrimary)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 11)
                    .frame(maxWidth: .infinity)
                    .background(LahmColors.primary, in: Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(16)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.accent.opacity(0.55), lineWidth: 1.5)
        )
    }

    private func passkeyCard(_ passkey: PasskeySummaryDto, canRevoke: Bool) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: "key.fill")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LahmColors.primary)
                    .frame(width: 34, height: 34)
                    .background(LahmColors.accent.opacity(0.18), in: RoundedRectangle(cornerRadius: 9, style: .continuous))

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(passkey.name ?? "Passkey")
                            .font(.system(size: 15.5, weight: .semibold))
                            .foregroundColor(LahmColors.textPrimary)
                        if passkey.isBackedUp {
                            statusPill("Synced", color: LahmColors.secondaryPin)
                        }
                    }

                    Text("Added \(Self.formatDate(passkey.createdAt))")
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary)

                    if let lastUsed = passkey.lastUsedAt, !lastUsed.isEmpty {
                        Text("Last used \(Self.formatDate(lastUsed))")
                            .font(.system(size: 12.5))
                            .foregroundColor(LahmColors.textSecondary)
                    }
                }

                Spacer()
            }

            HStack {
                if !canRevoke {
                    Text("At least one passkey is required")
                        .font(.system(size: 12))
                        .foregroundColor(LahmColors.textSecondary)
                }
                Spacer()
                LahmButton(
                    title: "Revoke",
                    color: LahmColors.alert,
                    style: .tonal,
                    systemImage: "trash",
                    disabled: !canRevoke
                ) {
                    passkeyToRevoke = passkey
                }
            }
        }
        .padding(14)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    // MARK: - Duplicates Tab

    private var duplicatesTabContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Toggle("Show dismissed pairs", isOn: $showDismissedDuplicates)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundColor(LahmColors.textPrimary)
                    .tint(LahmColors.primary)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(LahmColors.separator, lineWidth: 1)
                    )
                    .onChange(of: showDismissedDuplicates) { _, _ in
                        Task { await loadDuplicates() }
                    }

                if !duplicatesError.isEmpty {
                    LahmAlert(text: duplicatesError) { duplicatesError = "" }
                }

                if isLoadingDuplicates && duplicatePairs.isEmpty {
                    loadingPlaceholder("Scanning approved markers for duplicates...")
                } else if duplicatePairs.isEmpty {
                    emptyPlaceholder(
                        icon: "checkmark.seal.fill",
                        title: "No Suspected Duplicates",
                        subtitle: duplicatesScannedCount > 0
                            ? "Scanned \(duplicatesScannedCount) approved markers across Louisiana — no active duplicates found."
                            : "No approved markers appear unusually close or identically named right now."
                    )
                } else {
                    Text("Scanned \(duplicatesScannedCount) approved markers • \(duplicatePairs.count) suspected \(duplicatePairs.count == 1 ? "pair" : "pairs")")
                        .font(.system(size: 13))
                        .foregroundColor(LahmColors.textSecondary)
                        .padding(.horizontal, 4)

                    ForEach(duplicatePairs, id: \.pairKey) { pair in
                        duplicatePairCard(pair)
                    }
                }
            }
            .padding(16)
        }
        .refreshable {
            await loadDuplicates()
        }
    }

    private func duplicatePairCard(_ pair: ServerDuplicatePairDto) -> some View {
        let key = pair.pairKey
        let verdict = duplicatePairVerdicts[key]
        let isJudging = judgingPairKeys.contains(key)
        let isBusy = busyPairKeys.contains(key)
        let badgeColor: Color = {
            switch pair.parsedConfidence {
            case .high: return LahmColors.alert
            case .medium: return LahmColors.yellow400
            case .low: return LahmColors.textSecondary
            }
        }()

        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                statusPill(pair.confidence, color: badgeColor)
                if pair.isDismissed {
                    statusPill("Dismissed", color: LahmColors.textSecondary)
                }
                Text(pair.reason)
                    .font(.system(size: 12.5, weight: .medium))
                    .foregroundColor(LahmColors.textSecondary)
                    .lineLimit(2)
                Spacer(minLength: 4)
            }

            if let verdict {
                HStack(spacing: 5) {
                    Image(systemName: "sparkles")
                        .font(.system(size: 11, weight: .semibold))
                    Text("\(verdict.kind.label): \(verdict.reason)")
                        .font(.system(size: 12, weight: .medium))
                        .fixedSize(horizontal: false, vertical: true)
                }
                .foregroundColor(
                    verdict.kind == .likelyDuplicate
                        ? LahmColors.alert
                        : (verdict.kind == .sameSiteDifferentPlaque ? LahmColors.secondaryPin : LahmColors.textSecondary)
                )
            } else if OnDeviceIntelligence.isOnDeviceLlmAvailable {
                Button {
                    Task { await judgeDuplicatePairWithAi(pair) }
                } label: {
                    HStack(spacing: 5) {
                        if isJudging {
                            ProgressView().scaleEffect(0.7).tint(LahmColors.primary)
                        } else {
                            Image(systemName: "sparkles")
                                .font(.system(size: 11.5, weight: .semibold))
                        }
                        Text(isJudging ? "Analyzing..." : "Compare with On-Device AI")
                            .font(.system(size: 12, weight: .semibold))
                    }
                    .foregroundColor(LahmColors.primary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(LahmColors.accent.opacity(0.2), in: Capsule())
                }
                .buttonStyle(.plain)
                .disabled(isJudging)
            }

            duplicateMemberRow(pair.first, label: "A")
            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 0.5)
            duplicateMemberRow(pair.second, label: "B")

            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 0.5)

            HStack(spacing: 8) {
                LahmButton(
                    title: "Merge",
                    color: LahmColors.primary,
                    style: .solid,
                    systemImage: "arrow.triangle.merge",
                    fullWidth: true,
                    disabled: isBusy,
                    testId: TestIds.shared.DUPLICATE_MERGE_BUTTON
                ) {
                    mergingDestination = MergeDestination(first: pair.first, second: pair.second)
                }

                if pair.isDismissed {
                    LahmButton(
                        title: isBusy ? "Restoring..." : "Restore",
                        color: LahmColors.secondaryPin,
                        style: .tonal,
                        systemImage: "arrow.uturn.backward",
                        fullWidth: true,
                        disabled: isBusy
                    ) {
                        Task { await restoreDismissedPair(pair) }
                    }
                } else {
                    LahmButton(
                        title: isBusy ? "Saving..." : "Not Duplicates",
                        color: LahmColors.textSecondary,
                        style: .tonal,
                        systemImage: "hand.thumbsup",
                        fullWidth: true,
                        disabled: isBusy,
                        testId: TestIds.shared.DUPLICATE_NOT_DUPLICATES_BUTTON
                    ) {
                        Task { await dismissDuplicatePair(pair) }
                    }
                }
            }
        }
        .padding(14)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(pair.isDismissed ? LahmColors.separator : badgeColor.opacity(0.35), lineWidth: 1)
        )
    }

    private func duplicateMemberRow(_ marker: MarkerDto, label: String) -> some View {
        let photoUrls = marker.displayPhotoUrls(photosBaseUrl: appState.container.config.photosUrl)
        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 10) {
                ZStack {
                    if let first = photoUrls.first, let url = URL(string: first) {
                        AsyncImage(url: url) { phase in
                            switch phase {
                            case .success(let img): img.resizable().scaledToFill()
                            default:
                                ZStack {
                                    LahmColors.surfaceSecondary
                                    MarkerIconPlaque(type: marker.type, size: 22)
                                }
                            }
                        }
                    } else {
                        ZStack {
                            LahmColors.surfaceSecondary
                            MarkerIconPlaque(type: marker.type, size: 22)
                        }
                    }
                }
                .frame(width: 50, height: 50)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(label)
                            .font(.system(size: 10.5, weight: .bold))
                            .foregroundColor(LahmColors.primary)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 1.5)
                            .background(LahmColors.surfaceSecondary, in: Capsule())
                        Text(marker.name)
                            .font(LahmTypography.serifRowTitle(15, weight: .bold))
                            .foregroundColor(LahmColors.textPrimary)
                            .lineLimit(1)
                    }
                    Text(marker.description_)
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary)
                        .lineLimit(2)
                    Text("#\(marker.id) • \(photoUrls.count) \(photoUrls.count == 1 ? "photo" : "photos")")
                        .font(.system(size: 11))
                        .foregroundColor(LahmColors.textSecondary.opacity(0.85))
                }
                Spacer(minLength: 0)
            }

            HStack(spacing: 8) {
                LahmButton(
                    title: "Review",
                    color: LahmColors.primary,
                    style: .tonal,
                    systemImage: "pencil"
                ) {
                    editingDestination = AdminDestination(markerId: marker.id, otp: nil)
                }

                Spacer()

                if !marker.isApproved || isAdmin {
                    LahmButton(
                        title: "Delete",
                        color: LahmColors.alert,
                        style: .tonal,
                        systemImage: "trash"
                    ) {
                        duplicateMarkerToDelete = marker
                    }
                }
            }
        }
    }

    // MARK: - Shared UI Helpers

    private func statusPill(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.system(size: 11.5, weight: .bold))
            .foregroundColor(color)
            .padding(.horizontal, 9)
            .padding(.vertical, 3.5)
            .background(color.opacity(0.14), in: Capsule())
    }

    private func loadingPlaceholder(_ message: String) -> some View {
        VStack(spacing: 12) {
            ProgressView()
                .scaleEffect(1.2)
                .tint(LahmColors.primary)
            Text(message)
                .font(.system(size: 14, weight: .medium))
                .foregroundColor(LahmColors.textSecondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 60)
    }

    private func emptyPlaceholder(icon: String, title: String, subtitle: String) -> some View {
        VStack(spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 30, weight: .medium))
                .foregroundColor(LahmColors.accent)
            Text(title)
                .font(LahmTypography.serifHeading(19, weight: .bold))
                .foregroundColor(LahmColors.textPrimary)
            Text(subtitle)
                .font(.system(size: 14))
                .foregroundColor(LahmColors.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 24)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 48)
        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    // MARK: - Data Loading & Mutations

    private func loadCurrentTab() async {
        switch selectedTab {
        case .rejected: await loadRejected()
        case .pending: await loadPending()
        case .reports: await loadReports()
        case .feedback: await loadFeedback()
        case .invites: await loadInvites()
        case .passkeys: await loadPasskeys()
        case .duplicates: await loadDuplicates()
        }
    }

    private func loadDuplicates() async {
        isLoadingDuplicates = true
        duplicatesError = ""
        defer { isLoadingDuplicates = false }
        do {
            let response = try await appState.container.moderationApi.getDuplicatePairs(
                includeDismissed: showDismissedDuplicates
            )
            duplicatesScannedCount = response.scannedCount
            duplicatePairs = response.pairs
        } catch {
            duplicatesError = error.localizedDescription.isEmpty
                ? "Failed to scan markers for duplicates."
                : error.localizedDescription
        }
    }

    private func dismissDuplicatePair(_ pair: ServerDuplicatePairDto) async {
        let key = pair.pairKey
        busyPairKeys.insert(key)
        duplicatesError = ""
        defer { busyPairKeys.remove(key) }
        do {
            _ = try await appState.container.moderationApi.dismissDuplicates(
                markerIds: [KotlinInt(int: pair.first.id), KotlinInt(int: pair.second.id)],
                anchorMarkerId: nil
            )
            appState.showToast("Marked #\(pair.first.id) & #\(pair.second.id) as not duplicates.")
            await loadDuplicates()
        } catch {
            duplicatesError = error.localizedDescription.isEmpty
                ? "Failed to mark pair as not duplicates."
                : error.localizedDescription
        }
    }

    private func restoreDismissedPair(_ pair: ServerDuplicatePairDto) async {
        let key = pair.pairKey
        busyPairKeys.insert(key)
        duplicatesError = ""
        defer { busyPairKeys.remove(key) }
        do {
            try await appState.container.moderationApi.restoreDismissedDuplicate(
                markerIdA: pair.first.id,
                markerIdB: pair.second.id
            )
            appState.showToast("Restored pair #\(pair.first.id) & #\(pair.second.id).")
            await loadDuplicates()
        } catch {
            duplicatesError = error.localizedDescription.isEmpty
                ? "Failed to restore pair."
                : error.localizedDescription
        }
    }

    private func judgeDuplicatePairWithAi(_ pair: ServerDuplicatePairDto) async {
        let key = pair.pairKey
        judgingPairKeys.insert(key)
        defer { judgingPairKeys.remove(key) }
        if let verdict = await OnDeviceIntelligence.judgeDuplicate(
            nameA: pair.first.name,
            descriptionA: pair.first.description_,
            ocrTextA: nil,
            nameB: pair.second.name,
            descriptionB: pair.second.description_,
            distanceMeters: pair.distanceMeters
        ) {
            duplicatePairVerdicts[key] = verdict
        } else {
            appState.showToast("On-device AI isn't ready on this device right now.")
        }
    }

    private func deleteDuplicateMarker(_ marker: MarkerDto, reason: String? = nil) async {
        duplicatesError = ""
        do {
            try await appState.container.moderationApi.deleteMarker(markerId: marker.id, reason: reason)
            appState.showToast("Deleted \"\(marker.name)\".")
            await loadDuplicates()
        } catch {
            duplicatesError = error.localizedDescription.isEmpty
                ? "Failed to delete marker."
                : error.localizedDescription
        }
    }

    private func loadPending() async {
        isLoadingPending = true
        pendingError = ""
        defer { isLoadingPending = false }
        do {
            async let markersTask = appState.container.moderationApi.getPendingMarkers()
            async let photosTask = appState.container.moderationApi.getPendingPhotos(markerId: nil)
            let (markers, photos) = try await (markersTask, photosTask)
            pendingMarkers = markers
            pendingPhotos = photos
        } catch {
            pendingError = error.localizedDescription
        }
    }

    private func approvePendingPhoto(_ photo: PendingPhotoDto) async {
        busyPendingPhotoIds.insert(photo.id)
        pendingError = ""
        defer { busyPendingPhotoIds.remove(photo.id) }
        do {
            try await appState.container.moderationApi.approvePendingPhoto(photoId: photo.id)
            let approvedCover = "\(photo.fileGuid.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().replacingOccurrences(of: ".png", with: "")).png"
            withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                pendingPhotos = pendingPhotos
                    .filter { $0.id != photo.id }
                    .map { item in
                        if item.markerId == photo.markerId && (item.markerCoverFileName ?? "").isEmpty {
                            return PendingPhotoDto(
                                id: item.id,
                                fileGuid: item.fileGuid,
                                markerId: item.markerId,
                                markerName: item.markerName,
                                markerCoverFileName: approvedCover,
                                hasSubmitter: item.hasSubmitter,
                                submittedByDisplayName: item.submittedByDisplayName,
                                createdAtUtc: item.createdAtUtc
                            )
                        }
                        return item
                    }
            }
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
            appState.showToast("Photo approved.")
        } catch {
            pendingError = error.localizedDescription.isEmpty
                ? "Failed to approve photo."
                : error.localizedDescription
        }
    }

    private func rejectPendingPhoto(_ photo: PendingPhotoDto, reason: String?) async {
        busyPendingPhotoIds.insert(photo.id)
        pendingError = ""
        defer { busyPendingPhotoIds.remove(photo.id) }
        do {
            try await appState.container.moderationApi.rejectPendingPhoto(photoId: photo.id, reason: reason)
            withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                pendingPhotos.removeAll { $0.id == photo.id }
            }
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            appState.showToast("Photo rejected.")
        } catch {
            pendingError = error.localizedDescription.isEmpty
                ? "Failed to reject photo."
                : error.localizedDescription
        }
    }

    private func rejectMarker(_ marker: MarkerDto, reason: String? = nil) async {
        await removeFromPending(marker, verb: "Rejected", fallbackError: "Failed to reject marker.") {
            let token = try await appState.container.authSession.getValidAccessToken(forceRefresh: false)
            _ = try await appState.container.moderationApi.rejectMarker(accessToken: token, markerId: marker.id, moderatorNote: reason)
        }
    }

    private func deletePendingMarker(_ marker: MarkerDto, reason: String? = nil) async {
        await removeFromPending(marker, verb: "Deleted", fallbackError: "Failed to delete marker.") {
            try await appState.container.moderationApi.deleteMarker(markerId: marker.id, reason: reason)
        }
    }

    private func removeFromPending(
        _ marker: MarkerDto,
        verb: String,
        fallbackError: String,
        request: () async throws -> Void
    ) async {
        pendingError = ""
        let originalIndex = pendingMarkers.firstIndex(where: { $0.id == marker.id })
        withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
            pendingMarkers.removeAll { $0.id == marker.id }
        }
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()

        do {
            try await request()
            appState.showToast("\(verb) \"\(displayName(marker))\".")
        } catch {
            withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                if !pendingMarkers.contains(where: { $0.id == marker.id }) {
                    let insertAt = min(originalIndex ?? pendingMarkers.count, pendingMarkers.count)
                    pendingMarkers.insert(marker, at: insertAt)
                }
            }
            pendingError = error.localizedDescription.isEmpty
                ? fallbackError
                : error.localizedDescription
        }
    }

    private func loadReports() async {
        isLoadingReports = true
        reportsError = ""
        defer { isLoadingReports = false }
        do {
            reports = try await appState.container.moderationApi.getReports(includeResolved: showResolvedReports)
        } catch {
            reportsError = error.localizedDescription
        }
    }

    private func resolveReport(_ report: MarkerReportDto) async {
        resolvingReportIds.insert(report.id)
        defer { resolvingReportIds.remove(report.id) }
        do {
            try await appState.container.moderationApi.resolveReport(reportId: report.id)
            appState.showToast("Report resolved.")
            await loadReports()
        } catch {
            reportsError = error.localizedDescription
        }
    }

    private func loadFeedback() async {
        isLoadingFeedback = true
        feedbackError = ""
        defer { isLoadingFeedback = false }
        do {
            feedbackItems = try await appState.container.moderationApi.getFeedback(includeReviewed: showReviewedFeedback)
        } catch {
            feedbackError = error.localizedDescription
        }
    }

    private func markFeedbackReviewed(_ item: FeedbackItemDto) async {
        reviewingFeedbackIds.insert(item.id)
        defer { reviewingFeedbackIds.remove(item.id) }
        do {
            try await appState.container.moderationApi.markFeedbackReviewed(feedbackId: item.id)
            appState.showToast("Feedback marked reviewed.")
            await loadFeedback()
        } catch {
            feedbackError = error.localizedDescription
        }
    }

    private func loadInvites() async {
        isLoadingInvites = true
        invitesError = ""
        defer { isLoadingInvites = false }
        do {
            invites = try await appState.container.authSession.getInvites()
        } catch {
            invitesError = error.localizedDescription
        }
    }

    private func sendInvite() async {
        let email = inviteEmail.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !email.isEmpty else { return }
        isSendingInvite = true
        invitesError = ""
        defer { isSendingInvite = false }
        do {
            _ = try await withStepUpReauth {
                try await appState.container.authSession.createInvite(email: email, role: inviteRole)
            }
            inviteEmail = ""
            appState.showToast("Invite sent to \(email).")
            await loadInvites()
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // Cancelled cleanly.
        } catch {
            invitesError = error.localizedDescription
        }
    }

    private func resendInvite(_ invite: InviteSummaryDto) async {
        busyInviteIds.insert(invite.id)
        invitesError = ""
        defer { busyInviteIds.remove(invite.id) }
        do {
            _ = try await withStepUpReauth {
                try await appState.container.authSession.resendInvite(inviteId: invite.id)
            }
            appState.showToast("Invite resent to \(invite.email).")
            await loadInvites()
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // Cancelled cleanly.
        } catch {
            invitesError = error.localizedDescription
        }
    }

    private func revokeInvite(_ invite: InviteSummaryDto) async {
        busyInviteIds.insert(invite.id)
        invitesError = ""
        defer { busyInviteIds.remove(invite.id) }
        do {
            try await withStepUpReauth {
                try await appState.container.authSession.revokeInvite(inviteId: invite.id)
            }
            appState.showToast("Invite revoked.")
            await loadInvites()
        } catch {
            invitesError = error.localizedDescription
        }
    }

    private func loadPasskeys() async {
        isLoadingPasskeys = true
        passkeysError = ""
        defer { isLoadingPasskeys = false }
        do {
            passkeys = try await appState.container.authSession.getPasskeys()
        } catch {
            passkeysError = error.localizedDescription
        }
    }

    private func isStepUpReauthError(_ error: Error) -> Bool {
        let msg = error.localizedDescription.lowercased()
        return msg.contains("reauth_required") || msg.contains("verify your passkey")
    }

    private func performStepUpPasskeyVerification() async throws {
        let options = try await appState.container.authApi.requestPasskeyLoginOptions(userName: nil)
        let credentialJson = try await IosPasskeyProvider.shared.authenticate(optionsJson: options.optionsJson)
        _ = try await appState.container.authSession.completePasskeyLogin(
            challengeId: options.challengeId,
            credentialJson: credentialJson,
            deviceLabel: IosPasskeyProvider.defaultDeviceLabel
        )
    }

    private func withStepUpReauth<T>(_ action: () async throws -> T) async throws -> T {
        do {
            return try await action()
        } catch {
            guard isStepUpReauthError(error) else { throw error }
            try await performStepUpPasskeyVerification()
            return try await action()
        }
    }

    private func addPasskeyOnThisDevice() async {
        isAddingPasskey = true
        passkeysError = ""
        defer { isAddingPasskey = false }
        do {
            let options = try await withStepUpReauth {
                try await appState.container.authSession.requestPasskeyRegisterOptionsForCurrentUser()
            }
            let credentialJson = try await IosPasskeyProvider.shared.register(optionsJson: options.optionsJson)
            _ = try await appState.container.authSession.completePasskeyRegistration(
                challengeId: options.challengeId,
                credentialJson: credentialJson,
                deviceLabel: IosPasskeyProvider.defaultDeviceLabel
            )
            appState.showToast("Passkey added for this device.")
            await loadPasskeys()
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // Cancelled cleanly.
        } catch {
            passkeysError = error.localizedDescription
        }
    }

    private func generateDeviceLinkCode() async {
        isCreatingLinkCode = true
        passkeysError = ""
        defer { isCreatingLinkCode = false }
        do {
            let code = try await withStepUpReauth {
                try await appState.container.authSession.createDeviceLinkCode()
            }
            withAnimation {
                deviceLinkCode = code
            }
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // Cancelled cleanly.
        } catch {
            passkeysError = error.localizedDescription
        }
    }

    private func revokePasskey(_ passkey: PasskeySummaryDto) async {
        passkeysError = ""
        do {
            try await withStepUpReauth {
                try await appState.container.authSession.deletePasskey(credentialIdBase64Url: passkey.credentialIdBase64Url)
            }
            appState.showToast("Passkey revoked.")
            await loadPasskeys()
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // Cancelled cleanly.
        } catch {
            passkeysError = error.localizedDescription
        }
    }

    private static let isoWithFractional: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let isoStandard: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        return f
    }()

    private static let displayDateFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateStyle = .medium
        f.timeStyle = .short
        return f
    }()

    private static func parseDate(_ raw: String) -> Date {
        isoWithFractional.date(from: raw) ?? isoStandard.date(from: raw) ?? .distantPast
    }

    private static func formatDate(_ raw: String) -> String {
        if let date = isoWithFractional.date(from: raw) ?? isoStandard.date(from: raw) {
            return displayDateFormatter.string(from: date)
        }
        return raw
    }
}
