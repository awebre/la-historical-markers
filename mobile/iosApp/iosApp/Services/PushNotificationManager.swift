import Foundation
import UIKit
import UserNotifications
import FirebaseCore
import FirebaseMessaging
import Shared

final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate, MessagingDelegate {
    private(set) static var isFirebaseConfigured = false

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self

        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil {
            if FirebaseApp.app() == nil {
                FirebaseApp.configure()
            }
            Self.isFirebaseConfigured = true
            Messaging.messaging().delegate = self
        } else {
            Self.isFirebaseConfigured = false
        }

        return true
    }

    func application(
        _ application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
    ) {
        guard Self.isFirebaseConfigured else { return }
        Messaging.messaging().apnsToken = deviceToken
    }

    func application(
        _ application: UIApplication,
        didFailToRegisterForRemoteNotificationsWithError error: Error
    ) {
        Task { @MainActor in
            PushNotificationManager.shared.handleRemoteRegistrationError(error)
        }
    }

    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let token = fcmToken?.trimmingCharacters(in: .whitespacesAndNewlines), !token.isEmpty else {
            return
        }
        Task { @MainActor in
            await PushNotificationManager.shared.handleRefreshedToken(token)
        }
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .sound, .list]
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse
    ) async {
        let userInfo = response.notification.request.content.userInfo
        await MainActor.run {
            PushNotificationManager.shared.handleNotificationTap(userInfo: userInfo)
        }
    }
}

@MainActor
final class PushNotificationManager: ObservableObject {
    static let shared = PushNotificationManager()

    @Published private(set) var isEnabled: Bool = false
    @Published private(set) var submissionUpdatesEnabled: Bool = false
    @Published private(set) var isUpdating: Bool = false

    var isFirebaseAvailable: Bool { AppDelegate.isFirebaseConfigured }

    private weak var appState: AppState?
    private var latestToken: String?
    private var pendingTapPayload: [String: String]?

    private init() {}

    func attach(appState: AppState) {
        self.appState = appState
        self.isEnabled = appState.container.pushPreferencesRepository.currentEnabled
        self.submissionUpdatesEnabled = appState.container.pushPreferencesRepository.currentSubmissionUpdatesEnabled
        self.latestToken = appState.container.pushPreferencesRepository.getLastRegisteredToken()

        flushPendingTapIfPossible()

        Task {
            await syncIfEligible()
        }
    }

    private func isAnyEnabled(for appState: AppState) -> Bool {
        let user = appState.authSession.user
        let isModerator = appState.authSession.isSignedIn && (user?.isModerator == true || user?.isAdmin == true)
        return (isModerator && isEnabled) || (appState.authSession.isSignedIn && submissionUpdatesEnabled)
    }

    func syncIfEligible() async {
        guard let appState else { return }
        guard appState.authSession.isSignedIn, isAnyEnabled(for: appState), isFirebaseAvailable else { return }

        let settings = await UNUserNotificationCenter.current().notificationSettings()
        guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else {
            return
        }

        UIApplication.shared.registerForRemoteNotifications()
        Messaging.messaging().isAutoInitEnabled = true
        if let token = try? await Messaging.messaging().token(), !token.isEmpty {
            await registerTokenWithBackend(token, appState: appState)
        }
    }

    func setModeratorAlertsEnabled(_ enabled: Bool) async {
        await updatePreference(
            appState: appState,
            newModeratorEnabled: enabled,
            newSubmissionEnabled: submissionUpdatesEnabled,
            enabledToast: "Moderation alerts enabled.",
            disabledToast: "Moderation alerts turned off."
        )
    }

    func setSubmissionUpdatesEnabled(_ enabled: Bool) async {
        await updatePreference(
            appState: appState,
            newModeratorEnabled: isEnabled,
            newSubmissionEnabled: enabled,
            enabledToast: "Submission update alerts enabled.",
            disabledToast: "Submission update alerts turned off."
        )
    }

    private func updatePreference(
        appState: AppState?,
        newModeratorEnabled: Bool,
        newSubmissionEnabled: Bool,
        enabledToast: String,
        disabledToast: String
    ) async {
        guard let appState else { return }
        guard !isUpdating else { return }

        isUpdating = true
        defer { isUpdating = false }

        let user = appState.authSession.user
        let isModerator = appState.authSession.isSignedIn && (user?.isModerator == true || user?.isAdmin == true)
        let effectiveMod = isModerator && newModeratorEnabled
        let wantsAny = effectiveMod || newSubmissionEnabled

        if wantsAny {
            guard isFirebaseAvailable else {
                isEnabled = false
                submissionUpdatesEnabled = false
                appState.container.pushPreferencesRepository.setEnabled(enabled: false)
                appState.container.pushPreferencesRepository.setSubmissionUpdatesEnabled(enabled: false)
                appState.showToast("Push notifications aren't configured in this build yet.")
                return
            }

            do {
                let granted = try await UNUserNotificationCenter.current().requestAuthorization(
                    options: [.alert, .badge, .sound]
                )
                guard granted else {
                    isEnabled = false
                    submissionUpdatesEnabled = false
                    appState.container.pushPreferencesRepository.setEnabled(enabled: false)
                    appState.container.pushPreferencesRepository.setSubmissionUpdatesEnabled(enabled: false)
                    appState.showToast("Enable notifications for LAHM in iOS Settings.")
                    return
                }
            } catch {
                appState.showToast("Could not request notification permission.")
                return
            }

            let turningOn = (newModeratorEnabled && !isEnabled) || (newSubmissionEnabled && !submissionUpdatesEnabled)
            isEnabled = newModeratorEnabled
            submissionUpdatesEnabled = newSubmissionEnabled
            appState.container.pushPreferencesRepository.setEnabled(enabled: newModeratorEnabled)
            appState.container.pushPreferencesRepository.setSubmissionUpdatesEnabled(enabled: newSubmissionEnabled)
            Messaging.messaging().isAutoInitEnabled = true
            UIApplication.shared.registerForRemoteNotifications()

            if let token = try? await Messaging.messaging().token(), !token.isEmpty {
                let ok = await registerTokenWithBackend(token, appState: appState)
                if ok {
                    appState.showToast(turningOn ? enabledToast : disabledToast)
                } else {
                    appState.showToast("Saved locally — will finish syncing shortly.")
                }
            } else {
                appState.showToast(turningOn ? enabledToast : disabledToast)
            }
        } else {
            let tokenToRemove = latestToken ?? appState.container.pushPreferencesRepository.getLastRegisteredToken()
            if let tokenToRemove, !tokenToRemove.isEmpty, appState.authSession.isSignedIn {
                try? await appState.container.moderationApi.unregisterPushToken(deviceToken: tokenToRemove)
            }
            if isFirebaseAvailable {
                Messaging.messaging().isAutoInitEnabled = false
                try? await Messaging.messaging().deleteToken()
            }
            latestToken = nil
            appState.container.pushPreferencesRepository.clearRegistration()
            isEnabled = false
            submissionUpdatesEnabled = false
            appState.showToast(disabledToast)
        }
    }

    func unregisterOnSignOut() async {
        guard let appState else { return }
        let tokenToRemove = latestToken ?? appState.container.pushPreferencesRepository.getLastRegisteredToken()
        if let tokenToRemove, !tokenToRemove.isEmpty {
            try? await appState.container.moderationApi.unregisterPushToken(deviceToken: tokenToRemove)
        }
        await clearLocalRegistration(for: appState)
    }

    func clearLocalRegistration(for appState: AppState) async {
        pendingTapPayload = nil
        latestToken = nil
        appState.container.pushPreferencesRepository.clearRegistration()
        isEnabled = false
        submissionUpdatesEnabled = false
        if isFirebaseAvailable {
            Messaging.messaging().isAutoInitEnabled = false
            try? await Messaging.messaging().deleteToken()
        }
    }

    func handleRefreshedToken(_ token: String) async {
        guard let appState else { return }
        guard isAnyEnabled(for: appState) else { return }
        _ = await registerTokenWithBackend(token, appState: appState)
    }

    func handleRemoteRegistrationError(_ error: Error) {
        #if DEBUG
        print("APNs remote notification registration failed: \(error.localizedDescription)")
        #endif
    }

    func handleNotificationTap(userInfo: [AnyHashable: Any]) {
        var payload: [String: String] = [:]
        for (key, value) in userInfo {
            if let keyStr = key as? String {
                if let strVal = value as? String {
                    payload[keyStr] = strVal
                } else if let numVal = value as? NSNumber {
                    payload[keyStr] = numVal.stringValue
                }
            }
        }

        guard let appState, appState.authSession.isSignedIn else {
            pendingTapPayload = payload
            return
        }
        routeNotificationPayload(payload, in: appState)
    }

    func flushPendingTapIfPossible() {
        guard let appState, appState.authSession.isSignedIn, let pending = pendingTapPayload else {
            return
        }
        pendingTapPayload = nil
        routeNotificationPayload(pending, in: appState)
    }

    private func routeNotificationPayload(_ payload: [String: String], in appState: AppState) {
        let type = (payload["type"] ?? "").lowercased()
        let tab = (payload["tab"] ?? "").lowercased()

        if type == "submission_approved" || type == "submission_merged" || type == "photo_approved" {
            Task { await appState.syncAuthoredMarkers() }
            if let rawId = payload["markerId"], let markerId = Int32(rawId) {
                appState.openMarkerInExplore(markerId: markerId)
            } else {
                appState.openAuthoredInMyMarkers()
            }
            return
        }

        if type == "submission_rejected" || type == "submission_removed" || type == "photo_rejected" || tab == "authored" {
            Task { await appState.syncAuthoredMarkers() }
            appState.openAuthoredInMyMarkers()
            return
        }

        if type == "pending_photo", appState.showModerationTab {
            appState.adminDestination = nil
            appState.openModerationTab("pending")
            return
        }

        if type == "pending_marker",
           let rawId = payload["markerId"],
           let markerId = Int32(rawId),
           appState.showModerationTab {
            appState.selectedTab = .moderate
            appState.adminDestination = AdminDestination(markerId: markerId, otp: nil)
            return
        }

        if appState.showModerationTab {
            appState.adminDestination = nil
            appState.openModerationTab(tab.isEmpty ? "pending" : tab)
        }
    }

    @discardableResult
    private func registerTokenWithBackend(_ token: String, appState: AppState) async -> Bool {
        guard appState.authSession.isSignedIn, isAnyEnabled(for: appState) else { return false }
        latestToken = token
        let user = appState.authSession.user
        let isModerator = appState.authSession.isSignedIn && (user?.isModerator == true || user?.isAdmin == true)
        let modAlerts = isModerator && isEnabled
        let request = RegisterPushTokenRequestDto(
            token: token,
            platform: "ios",
            deviceLabel: IosPasskeyProvider.defaultDeviceLabel,
            notifyPendingMarkers: modAlerts,
            notifyReports: modAlerts,
            notifyFeedback: modAlerts,
            notifySubmissionUpdates: submissionUpdatesEnabled
        )
        do {
            _ = try await appState.container.moderationApi.registerPushToken(request: request)
            guard latestToken == token else { return false }
            appState.container.pushPreferencesRepository.setLastRegisteredToken(token: token)
            return true
        } catch {
            return false
        }
    }
}
