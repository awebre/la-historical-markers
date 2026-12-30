import SwiftUI
import Shared

@main
struct LAHistoricalMarkersApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var appState = AppState()
    @StateObject private var locationManager = LocationManager()

    var body: some Scene {
        WindowGroup {
            NavigationStack {
                MainShellView()
                    .toolbar(.hidden, for: .navigationBar)
            }
            .environmentObject(appState)
            .environmentObject(locationManager)
            .onOpenURL { url in
                appState.handleDeepLink(url)
            }
        }
    }
}

private enum ActiveRootCover: Identifiable, Equatable {
    case terms
    case admin(AdminDestination)

    var id: String {
        switch self {
        case .terms: return "terms"
        case .admin(let dest): return "admin-\(dest.id)"
        }
    }
}

private struct MainShellView: View {
    @EnvironmentObject private var appState: AppState
    @EnvironmentObject private var locationManager: LocationManager
    @State private var presentedCover: ActiveRootCover? = nil
    @State private var presentedAuthSheet: AuthSheetRequest? = nil

    private var desiredCover: ActiveRootCover? {
        if !appState.termsAccepted {
            return .terms
        }
        if let destination = appState.adminDestination {
            return .admin(destination)
        }
        return nil
    }

    private var activeContextualOrb: ContextualOrbMode {
        appState.selectedTab == .explore ? appState.contextualOrb : .none
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            ZStack {
                ExploreScreen()
                    .opacity(appState.selectedTab == .explore ? 1 : 0)
                    .allowsHitTesting(appState.selectedTab == .explore)
                    .accessibilityHidden(appState.selectedTab != .explore)

                MyMarkersScreen()
                    .opacity(appState.selectedTab == .myMarkers ? 1 : 0)
                    .allowsHitTesting(appState.selectedTab == .myMarkers)
                    .accessibilityHidden(appState.selectedTab != .myMarkers)

                if appState.showModerationTab {
                    ModerationDashboardView(embeddedInTab: true, onDismiss: {})
                        .opacity(appState.selectedTab == .moderate ? 1 : 0)
                        .allowsHitTesting(appState.selectedTab == .moderate)
                        .accessibilityHidden(appState.selectedTab != .moderate)
                }

                SettingScreen()
                    .opacity(appState.selectedTab == .more ? 1 : 0)
                    .allowsHitTesting(appState.selectedTab == .more)
                    .accessibilityHidden(appState.selectedTab != .more)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            VStack(spacing: 10) {
                ToastBanner(message: appState.toastMessage)
                    .allowsHitTesting(false)

                FloatingLiquidDock(
                    selectedTab: $appState.selectedTab,
                    showModerationTab: appState.showModerationTab,
                    contextualOrb: activeContextualOrb,
                    onAddMarker: {
                        appState.triggerAddMarker()
                    }
                )
            }
            .padding(.horizontal, 14)
            .padding(.bottom, 6)
        }
        .ignoresSafeArea(.keyboard, edges: .bottom)
        .onAppear {
            PushNotificationManager.shared.attach(appState: appState)
            syncPresentedCover()
            syncPresentedAuthSheet()
        }
        .onChange(of: appState.termsAccepted) { _, _ in
            syncPresentedCover()
            syncPresentedAuthSheet()
        }
        .onChange(of: appState.adminDestination) { _, _ in
            syncPresentedCover()
            syncPresentedAuthSheet()
        }
        .onChange(of: appState.authSheetRequest) { _, _ in
            syncPresentedAuthSheet()
        }
        .onChange(of: appState.authSession.isSignedIn) { _, isSignedIn in
            if isSignedIn {
                PushNotificationManager.shared.flushPendingTapIfPossible()
            }
        }
        .onChange(of: appState.showModerationTab) { _, canModerate in
            if canModerate {
                PushNotificationManager.shared.flushPendingTapIfPossible()
            } else if appState.selectedTab == .moderate {
                appState.selectedTab = .explore
            }
        }
        .fullScreenCover(item: $presentedCover, onDismiss: {
            if appState.termsAccepted, let queuedAdmin = appState.adminDestination {
                presentedCover = .admin(queuedAdmin)
            } else {
                syncPresentedAuthSheet()
            }
        }) { cover in
            switch cover {
            case .terms:
                TermsAndConditionsModal()
                    .environmentObject(appState)
            case .admin(let destination):
                AdminScreen(destination: destination) {
                    appState.adminDestination = nil
                }
                .environmentObject(appState)
            }
        }
        .sheet(item: $presentedAuthSheet, onDismiss: {
            if appState.authSheetRequest?.id == presentedAuthSheet?.id {
                appState.authSheetRequest = nil
            }
            presentedAuthSheet = nil
        }) { request in
            AuthSheetView(
                initialInviteCode: request.initialInviteCode,
                startInInviteMode: request.startInInviteMode
            ) {
                appState.authSheetRequest = nil
                presentedAuthSheet = nil
            }
            .environmentObject(appState)
        }
    }

    private func syncPresentedCover() {
        let target = desiredCover
        if presentedCover == target { return }
        if presentedCover != nil && target != nil {
            // Dismiss current cover first; onDismiss will present any queued cover cleanly.
            presentedCover = nil
        } else {
            presentedCover = target
        }
    }

    private func syncPresentedAuthSheet() {
        guard appState.termsAccepted, presentedCover == nil, desiredCover == nil else {
            return
        }
        if presentedAuthSheet != appState.authSheetRequest {
            presentedAuthSheet = appState.authSheetRequest
        }
    }
}

private struct FloatingLiquidDock: View {
    @Binding var selectedTab: AppTab
    let showModerationTab: Bool
    let contextualOrb: ContextualOrbMode
    let onAddMarker: () -> Void

    @State private var showNavigationChoices = false

    private var navCoordinates: (Double, Double)? {
        if case .navigate(let lat, let lng) = contextualOrb {
            return (lat, lng)
        }
        return nil
    }

    var body: some View {
        HStack(spacing: 10) {
            HStack(spacing: 4) {
                TabBarButton(
                    title: "Explore",
                    isSelected: selectedTab == .explore,
                    testId: TestIds.shared.TAB_EXPLORE
                ) {
                    Image(systemName: "safari.fill")
                        .font(.system(size: 18, weight: selectedTab == .explore ? .semibold : .medium))
                } action: {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                        selectedTab = .explore
                    }
                }

                TabBarButton(
                    title: "My Markers",
                    isSelected: selectedTab == .myMarkers,
                    testId: TestIds.shared.TAB_MY_MARKERS
                ) {
                    BookmarksStackGlyph(
                        isFilled: selectedTab == .myMarkers,
                        size: 19,
                        color: selectedTab == .myMarkers ? LahmColors.primary : LahmColors.textSecondary
                    )
                } action: {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                        selectedTab = .myMarkers
                    }
                }

                if showModerationTab {
                    TabBarButton(
                        title: "Moderate",
                        isSelected: selectedTab == .moderate,
                        testId: TestIds.shared.TAB_MODERATION
                    ) {
                        Image(systemName: selectedTab == .moderate ? "checkmark.shield.fill" : "checkmark.shield")
                            .font(.system(size: 18, weight: selectedTab == .moderate ? .semibold : .medium))
                    } action: {
                        withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                            selectedTab = .moderate
                        }
                    }
                }

                TabBarButton(
                    title: "More",
                    isSelected: selectedTab == .more,
                    testId: TestIds.shared.TAB_MORE
                ) {
                    Image(systemName: selectedTab == .more ? "ellipsis.circle.fill" : "ellipsis.circle")
                        .font(.system(size: 18, weight: selectedTab == .more ? .semibold : .medium))
                } action: {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                        selectedTab = .more
                    }
                }
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 5)
            .frame(height: 56)
            .frame(maxWidth: .infinity)
            .lahmGlassCapsule(interactive: false)

            switch contextualOrb {
            case .none:
                EmptyView()

            case .addMarker:
                Button(action: onAddMarker) {
                    Image(systemName: "plus")
                        .font(.system(size: 22, weight: .bold))
                        .foregroundColor(LahmColors.onPrimary)
                        .frame(width: 56, height: 56)
                        .lahmGlassCircle(tint: LahmColors.primary, interactive: true)
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Add a Marker")
                .accessibilityIdentifier(TestIds.shared.EXPLORE_ADD_MARKER_BUTTON)
                .transition(.scale(scale: 0.72).combined(with: .opacity))

            case .navigate:
                Button {
                    showNavigationChoices = true
                } label: {
                    VStack(spacing: 1) {
                        Image(systemName: "arrow.triangle.turn.up.right.diamond.fill")
                            .font(.system(size: 17, weight: .semibold))
                        Text("GO")
                            .font(.system(size: 11, weight: .heavy))
                            .tracking(0.6)
                    }
                    .foregroundColor(LahmColors.lightText)
                    .frame(width: 56, height: 56)
                    .lahmGlassCircle(tint: LahmColors.goGreen, interactive: true)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Directions")
                .accessibilityIdentifier(TestIds.shared.VIEW_MARKER_GO_BUTTON)
                .transition(.scale(scale: 0.72).combined(with: .opacity))
            }
        }
        .animation(.spring(response: 0.30, dampingFraction: 0.82), value: contextualOrb)
        .mapNavigationDialog(
            isPresented: $showNavigationChoices,
            latitude: navCoordinates?.0 ?? 0,
            longitude: navCoordinates?.1 ?? 0
        )
    }
}

private struct TabBarButton<Icon: View>: View {
    let title: String
    let isSelected: Bool
    let testId: String
    @ViewBuilder let icon: () -> Icon
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 2) {
                icon()
                    .frame(height: 20)
                Text(title)
                    .font(.system(size: 10.5, weight: isSelected ? .semibold : .medium))
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .foregroundColor(isSelected ? LahmColors.primary : LahmColors.textSecondary)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background {
                if isSelected {
                    Capsule()
                        .fill(LahmColors.primary.opacity(0.14))
                }
            }
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(testId)
    }
}

/// Stacked bookmarks glyph matching Set 2 ("Bookmarks") & Android Icons.Bookmarks.
private struct BookmarksStackGlyph: View {
    let isFilled: Bool
    let size: CGFloat
    let color: Color

    var body: some View {
        Canvas { ctx, canvasSize in
            let s = min(canvasSize.width, canvasSize.height) / 24.0
            let ox = (canvasSize.width - 24.0 * s) / 2.0
            let oy = (canvasSize.height - 24.0 * s) / 2.0
            func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
                CGPoint(x: ox + x * s, y: oy + y * s)
            }

            // Rear bookmark edge tucked behind top-right
            var back = Path()
            back.move(to: pt(9.5, 2.8))
            back.addLine(to: pt(17.0, 2.8))
            back.addQuadCurve(to: pt(19.0, 4.8), control: pt(19.0, 2.8))
            back.addLine(to: pt(19.0, 17.2))
            ctx.stroke(
                back,
                with: .color(color),
                style: StrokeStyle(lineWidth: (isFilled ? 2.1 : 1.85) * s, lineCap: .round, lineJoin: .round)
            )

            // Front bookmark ribbon
            var front = Path()
            front.move(to: pt(5.0, 7.0))
            front.addQuadCurve(to: pt(7.0, 5.0), control: pt(5.0, 5.0))
            front.addLine(to: pt(14.0, 5.0))
            front.addQuadCurve(to: pt(16.0, 7.0), control: pt(16.0, 5.0))
            front.addLine(to: pt(16.0, 20.5))
            front.addLine(to: pt(10.5, 17.0))
            front.addLine(to: pt(5.0, 20.5))
            front.closeSubpath()

            if isFilled {
                ctx.fill(front, with: .color(color))
                ctx.stroke(
                    front,
                    with: .color(color),
                    style: StrokeStyle(lineWidth: 1.2 * s, lineCap: .round, lineJoin: .round)
                )
            } else {
                ctx.stroke(
                    front,
                    with: .color(color),
                    style: StrokeStyle(lineWidth: 1.85 * s, lineCap: .round, lineJoin: .round)
                )
            }
        }
        .frame(width: size, height: size)
    }
}
