import SwiftUI
import Shared

struct SettingScreen: View {
    @EnvironmentObject private var appState: AppState
    @ObservedObject private var pushManager = PushNotificationManager.shared
    @Environment(\.openURL) private var openURL

    @State private var showFeedbackSheet = false
    @State private var showDeleteAccount = false
    @State private var isSigningOut = false
    @State private var moderationInitialTab: ModerationTab? = nil
    @State private var showEditNameAlert = false
    @State private var editedDisplayName = ""
    @State private var isSavingDisplayName = false

    private var config: AppConfig { appState.container.config }

    private var appVersionText: String? {
        let info = Bundle.main.infoDictionary
        let shortVersion = info?["CFBundleShortVersionString"] as? String
        let buildNumber = info?["CFBundleVersion"] as? String
        switch (shortVersion, buildNumber) {
        case let (v?, b?) where !v.isEmpty && !b.isEmpty:
            return "Version \(v) (\(b))"
        case let (v?, _) where !v.isEmpty:
            return "Version \(v)"
        default:
            return nil
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Text("Settings")
                    .font(LahmTypography.serifTitle(28, weight: .bold))
                    .foregroundColor(LahmColors.textPrimary)
                    .padding(.horizontal, 2)

                accountSection

                if appState.authSession.isSignedIn, let user = appState.authSession.user {
                    notificationsSection(for: user)
                }

                supportAndAboutSection

                if let versionText = appVersionText {
                    Text(versionText)
                        .font(.system(size: 12.5))
                        .foregroundColor(LahmColors.textSecondary.opacity(0.75))
                        .frame(maxWidth: .infinity)
                        .padding(.top, 2)
                }
            }
            .padding(.horizontal, 18)
            .padding(.top, 14)
            .padding(.bottom, 108)
        }
        .background(LahmColors.mediumBackground.ignoresSafeArea())
        .sheet(isPresented: $showDeleteAccount) {
            DeleteAccountSheet()
        }
        .sheet(isPresented: $showFeedbackSheet) {
            FeedbackSheetView(
                onSubmitSuccess: {
                    showFeedbackSheet = false
                    appState.showToast("Thanks for your feedback!")
                }
            )
            .environmentObject(appState)
            .presentationDetents([.medium, .large])
            .presentationDragIndicator(.visible)
        }
        .fullScreenCover(item: $moderationInitialTab) { tab in
            ModerationDashboardView(initialTab: tab) {
                moderationInitialTab = nil
            }
            .environmentObject(appState)
        }
        .alert("Display Name", isPresented: $showEditNameAlert) {
            TextField("Optional nickname", text: $editedDisplayName)
            Button("Save") {
                Task { await saveDisplayName() }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Set an optional display name for your account. Leave blank to stay unnamed.")
        }
    }

    // MARK: - Account Section

    private var accountSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            BrassKicker(text: "ACCOUNT")
                .padding(.horizontal, 4)

            if appState.authSession.isSignedIn, let user = appState.authSession.user {
                VStack(spacing: 0) {
                    // Profile summary row
                    HStack(spacing: 12) {
                        Image(systemName: user.isAdmin ? "shield.checkered" : "person.crop.circle.fill")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundColor(LahmColors.primary)
                            .frame(width: 38, height: 38)
                            .background(LahmColors.accent.opacity(0.18), in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 8) {
                                let shownName = user.displayName.trimmingCharacters(in: .whitespacesAndNewlines)
                                Text(shownName.isEmpty ? "Anonymous Explorer" : shownName)
                                    .font(LahmTypography.serifRowTitle(16, weight: .bold))
                                    .foregroundColor(LahmColors.textPrimary)
                                    .lineLimit(1)

                                let roleLabel: String = user.isAdmin ? "Admin" : (user.isModerator ? "Moderator" : "Explorer")
                                let badgeTint: Color = user.isAdmin ? LahmColors.accent : (user.isModerator ? LahmColors.secondaryPin : LahmColors.primary)
                                Text(roleLabel)
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(user.isAdmin ? LahmColors.primary : badgeTint)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 2.5)
                                    .background(badgeTint.opacity(0.16), in: Capsule())
                            }

                            Text("@\(user.userName)")
                                .font(.system(size: 13))
                                .foregroundColor(LahmColors.textSecondary)
                                .lineLimit(1)
                        }

                        Spacer()

                        Button {
                            editedDisplayName = user.displayName
                            showEditNameAlert = true
                        } label: {
                            Image(systemName: "pencil")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(LahmColors.primary)
                                .frame(width: 32, height: 32)
                                .background(LahmColors.surfaceSecondary, in: Circle())
                                .overlay(Circle().strokeBorder(LahmColors.separator, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                        .disabled(isSavingDisplayName)
                        .accessibilityLabel("Edit display name")
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)

                    if user.isModerator {
                        settingsDivider(leadingInset: 54)

                        SettingsRow(
                            text: "Moderation Dashboard",
                            systemImage: "checklist",
                            badgeColor: LahmColors.primary,
                            textColor: LahmColors.textPrimary,
                            trailingIcon: "chevron.right",
                            testId: TestIds.shared.MODERATION_DASHBOARD_BUTTON
                        ) {
                            if appState.showModerationTab {
                                appState.moderationResetToPendingTrigger += 1
                                appState.selectedTab = .moderate
                            } else {
                                moderationInitialTab = .pending
                            }
                        }
                    }

                    settingsDivider(leadingInset: 54)

                    SettingsRow(
                        text: "Manage Passkeys",
                        systemImage: "key.fill",
                        badgeColor: LahmColors.primary,
                        textColor: LahmColors.textPrimary,
                        trailingIcon: "chevron.right"
                    ) {
                        moderationInitialTab = .passkeys
                    }

                    settingsDivider(leadingInset: 54)

                    SettingsRow(
                        text: isSigningOut ? "Signing Out..." : "Sign Out",
                        systemImage: "rectangle.portrait.and.arrow.right",
                        badgeColor: LahmColors.primary,
                        textColor: LahmColors.textPrimary,
                        trailingIcon: nil,
                        disabled: isSigningOut,
                        testId: TestIds.shared.AUTH_SIGN_OUT_BUTTON
                    ) {
                        Task { await signOut() }
                    }

                    settingsDivider(leadingInset: 54)

                    SettingsRow(
                        text: "Delete Account",
                        systemImage: "trash",
                        badgeColor: LahmColors.red500,
                        textColor: LahmColors.red500,
                        trailingIcon: nil,
                        disabled: isSigningOut,
                        testId: TestIds.shared.SETTINGS_DELETE_ACCOUNT_BUTTON
                    ) {
                        showDeleteAccount = true
                    }
                }
                .settingsCardStyle()
            } else {
                Button {
                    appState.presentAuthSheet()
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "person.crop.circle.badge.plus")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundColor(LahmColors.primary)
                            .frame(width: 38, height: 38)
                            .background(LahmColors.primary.opacity(0.12), in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                        VStack(alignment: .leading, spacing: 2) {
                            Text(appState.authSession.isRestoring ? "Restoring Session..." : "Sign In or Create Account")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundColor(LahmColors.textPrimary)
                            Text("Track submissions & get status alerts")
                                .font(.system(size: 13))
                                .foregroundColor(LahmColors.textSecondary)
                        }

                        Spacer()

                        if appState.authSession.isRestoring {
                            ProgressView()
                                .scaleEffect(0.85)
                        } else {
                            Image(systemName: "chevron.right")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(LahmColors.textSecondary)
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 13)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(appState.authSession.isRestoring)
                .accessibilityIdentifier(TestIds.shared.MORE_ACCOUNT_ROW)
                .settingsCardStyle()
            }
        }
    }

    // MARK: - Notifications Section

    private func notificationsSection(for user: AuthUserDto) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            BrassKicker(text: "NOTIFICATIONS")
                .padding(.horizontal, 4)

            VStack(spacing: 0) {
                HStack(spacing: 12) {
                    Image(systemName: "bell.fill")
                        .font(.system(size: 14.5, weight: .semibold))
                        .foregroundColor(LahmColors.secondaryPin)
                        .frame(width: 30, height: 30)
                        .background(LahmColors.secondaryPin.opacity(0.14), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

                    VStack(alignment: .leading, spacing: 1.5) {
                        Text("Submission Updates")
                            .font(.system(size: 15.5, weight: .medium))
                            .foregroundColor(LahmColors.textPrimary)
                        Text("Approved, merged, rejected, or removed")
                            .font(.system(size: 12.5))
                            .foregroundColor(LahmColors.textSecondary)
                    }

                    Spacer()

                    Toggle(
                        "",
                        isOn: Binding(
                            get: { pushManager.submissionUpdatesEnabled },
                            set: { newValue in
                                Task { await pushManager.setSubmissionUpdatesEnabled(newValue) }
                            }
                        )
                    )
                    .labelsHidden()
                    .tint(LahmColors.primary)
                    .disabled(pushManager.isUpdating)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)

                if user.isModerator || user.isAdmin {
                    settingsDivider(leadingInset: 54)

                    HStack(spacing: 12) {
                        Image(systemName: "bell.badge.fill")
                            .font(.system(size: 14.5, weight: .semibold))
                            .foregroundColor(LahmColors.accent)
                            .frame(width: 30, height: 30)
                            .background(LahmColors.accent.opacity(0.15), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

                        VStack(alignment: .leading, spacing: 1.5) {
                            Text("Moderation Alerts")
                                .font(.system(size: 15.5, weight: .medium))
                                .foregroundColor(LahmColors.textPrimary)
                            Text("New submissions, reports & feedback")
                                .font(.system(size: 12.5))
                                .foregroundColor(LahmColors.textSecondary)
                        }

                        Spacer()

                        Toggle(
                            "",
                            isOn: Binding(
                                get: { pushManager.isEnabled },
                                set: { newValue in
                                    Task { await pushManager.setModeratorAlertsEnabled(newValue) }
                                }
                            )
                        )
                        .labelsHidden()
                        .tint(LahmColors.primary)
                        .disabled(pushManager.isUpdating)
                        .accessibilityIdentifier(TestIds.shared.MODERATION_NOTIFICATIONS_SWITCH)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                }
            }
            .settingsCardStyle()
        }
    }

    // MARK: - Support & About Section

    private var supportAndAboutSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            BrassKicker(text: "SUPPORT & ABOUT")
                .padding(.horizontal, 4)

            VStack(spacing: 0) {
                SettingsRow(
                    text: "Send Feedback",
                    systemImage: "text.bubble",
                    badgeColor: LahmColors.primary,
                    textColor: LahmColors.textPrimary,
                    trailingIcon: "chevron.right",
                    testId: TestIds.shared.SETTINGS_FEEDBACK_ROW
                ) {
                    showFeedbackSheet = true
                }

                settingsDivider(leadingInset: 54)

                SettingsRow(
                    text: "Our Website",
                    systemImage: "safari",
                    badgeColor: LahmColors.primary,
                    textColor: LahmColors.textPrimary,
                    trailingIcon: "arrow.up.right",
                    testId: TestIds.shared.LINK_WEBSITE
                ) {
                    if let url = URL(string: config.websiteUrl) {
                        openURL(url)
                    }
                }

                settingsDivider(leadingInset: 54)

                SettingsRow(
                    text: "Source Code on GitHub",
                    systemImage: "chevron.left.forwardslash.chevron.right",
                    badgeColor: LahmColors.primary,
                    textColor: LahmColors.textPrimary,
                    trailingIcon: "arrow.up.right",
                    testId: TestIds.shared.LINK_GITHUB
                ) {
                    if let url = URL(string: config.githubUrl) {
                        openURL(url)
                    }
                }

                settingsDivider(leadingInset: 54)

                SettingsRow(
                    text: "Privacy Policy",
                    systemImage: "doc.text",
                    badgeColor: LahmColors.primary,
                    textColor: LahmColors.textPrimary,
                    trailingIcon: "arrow.up.right",
                    testId: TestIds.shared.LINK_PRIVACY
                ) {
                    if let url = URL(string: config.privacyPolicyUrl) {
                        openURL(url)
                    }
                }
            }
            .settingsCardStyle()
        }
    }

    private func settingsDivider(leadingInset: CGFloat = 0) -> some View {
        Rectangle()
            .fill(LahmColors.separator)
            .frame(height: 0.5)
            .padding(.leading, leadingInset)
    }

    private func saveDisplayName() async {
        isSavingDisplayName = true
        defer { isSavingDisplayName = false }
        let trimmed = editedDisplayName.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            _ = try await appState.container.authSession.updateDisplayName(
                displayName: trimmed.isEmpty ? nil : trimmed
            )
            appState.showToast(trimmed.isEmpty ? "Display name cleared." : "Display name updated.")
        } catch {
            appState.showToast("Could not update display name.")
        }
    }

    private func signOut() async {
        isSigningOut = true
        defer { isSigningOut = false }
        await PushNotificationManager.shared.unregisterOnSignOut()
        try? await appState.container.authSession.signOut()
        appState.showToast("Signed out.")
    }
}

// MARK: - Feedback Sheet

private struct FeedbackSheetView: View {
    @EnvironmentObject private var appState: AppState
    @Environment(\.dismiss) private var dismiss

    let onSubmitSuccess: () -> Void

    @State private var email = ""
    @State private var feedback = ""
    @State private var isSubmitting = false
    @State private var errorMessage = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Have a suggestion or spotted a bug? We'd love to hear from you.")
                        .font(.system(size: 14.5))
                        .foregroundColor(LahmColors.textSecondary)

                    if !errorMessage.isEmpty {
                        LahmAlert(text: errorMessage) {
                            errorMessage = ""
                        }
                    }

                    FormGroup(
                        label: "Email (Optional):",
                        text: $email,
                        placeholder: "dev@lahistoricalmarkers.com",
                        disabled: isSubmitting,
                        keyboardType: .emailAddress,
                        testId: TestIds.shared.FEEDBACK_EMAIL_INPUT
                    )

                    FormGroup(
                        label: "Feedback:",
                        text: $feedback,
                        placeholder: "I'd like to see...",
                        multiline: true,
                        disabled: isSubmitting,
                        testId: TestIds.shared.FEEDBACK_TEXT_INPUT
                    )

                    LahmButton(
                        title: isSubmitting ? "Submitting..." : "Submit Feedback",
                        color: LahmColors.primary,
                        style: .solid,
                        foregroundColor: LahmColors.onPrimary,
                        fullWidth: true,
                        disabled: feedback.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isSubmitting,
                        testId: TestIds.shared.FEEDBACK_SUBMIT_BUTTON
                    ) {
                        Task { await submitFeedback() }
                    }
                    .padding(.top, 8)
                }
                .padding(18)
                .background {
                    Color.clear
                        .contentShape(Rectangle())
                        .onTapGesture {
                            dismissActiveKeyboard()
                        }
                }
            }
            .background(LahmColors.lightBackground.ignoresSafeArea())
            .scrollDismissesKeyboard(.interactively)
            .navigationTitle("Send Feedback")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") {
                        dismiss()
                    }
                    .disabled(isSubmitting)
                }
            }
        }
    }

    private func submitFeedback() async {
        isSubmitting = true
        errorMessage = ""
        defer { isSubmitting = false }
        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            try await appState.container.api.submitFeedback(
                email: trimmedEmail.isEmpty ? nil : trimmedEmail,
                feedback: feedback
            )
            email = ""
            feedback = ""
            onSubmitSuccess()
        } catch {
            errorMessage = "Failed to submit feedback. Please try again."
        }
    }
}

// MARK: - Helpers

private extension View {
    func settingsCardStyle() -> some View {
        self
            .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(LahmColors.separator, lineWidth: 1)
            )
    }
}

private struct SettingsRow: View {
    let text: String
    let systemImage: String
    let badgeColor: Color
    let textColor: Color
    var trailingIcon: String? = "chevron.right"
    var disabled: Bool = false
    var testId: String? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: systemImage)
                    .font(.system(size: 14.5, weight: .semibold))
                    .foregroundColor(badgeColor)
                    .frame(width: 30, height: 30)
                    .background(badgeColor.opacity(0.13), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

                Text(text)
                    .font(.system(size: 15.5, weight: .medium))
                    .foregroundColor(textColor)

                Spacer()

                if let trailingIcon {
                    Image(systemName: trailingIcon)
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(LahmColors.textSecondary)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11.5)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .modifier(OptionalTestId(testId: testId))
    }
}

private struct DeleteAccountSheet: View {
    @EnvironmentObject private var appState: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var summary: AccountDeletionSummaryDto?
    @State private var isLoadingSummary = true
    @State private var deletePending = false
    @State private var isDeleting = false
    @State private var errorMessage: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Text("Delete Account")
                    .font(.system(.title, design: .serif, weight: .bold))
                    .accessibilityAddTraits(.isHeader)
                Text("This cannot be undone.").bold()
                VStack(alignment: .leading, spacing: 10) {
                    Text("Deleted immediately").font(.headline)
                    Text("Your account, passkey credentials, display name, push notification tokens, private Authored tracking and review notices will be deleted.")
                    Divider()
                    Text("What remains").font(.headline)
                    Text("Your approved markers and photos will stay in the public Louisiana Historical Markers archive. They will no longer be linked to your account.")
                    Text("Afterward, you can remove the saved passkey from the Passwords app on your device.")
                        .font(.footnote)
                        .foregroundStyle(LahmColors.textSecondary)
                }
                .padding()
                .settingsCardStyle()

                if isLoadingSummary {
                    ProgressView("Checking submissions…").controlSize(.small)
                } else if summary == nil {
                    VStack(alignment: .leading) {
                        Text("Couldn’t check your account details. You can still continue.")
                        Button("Retry") { Task { await loadSummary() } }
                            .disabled(isDeleting)
                    }
                }
                if summary?.isSoleActiveAdmin == true {
                    Label("You are the only active administrator. Promote another admin before deleting your account.", systemImage: "exclamationmark.triangle.fill")
                        .padding()
                        .background(LahmColors.red500.opacity(0.12), in: RoundedRectangle(cornerRadius: 12))
                }
                if summary == nil || (summary?.totalPendingCount ?? 0) > 0 {
                    VStack(alignment: .leading, spacing: 8) {
                        Toggle("Also delete my pending submissions", isOn: $deletePending)
                            .font(.headline)
                            .disabled(isDeleting)
                            .accessibilityIdentifier(TestIds.shared.DELETE_ACCOUNT_PENDING_TOGGLE)
                        if let summary {
                            Text(pendingCounts(summary)).font(.subheadline.bold())
                        }
                        Text("Off keeps pending submissions in the moderation queue anonymously. On permanently deletes them.")
                            .font(.subheadline)
                            .foregroundStyle(LahmColors.textSecondary)
                    }
                    .padding()
                    .settingsCardStyle()
                }
                if let errorMessage {
                    Text(errorMessage).foregroundStyle(LahmColors.red500)
                }
                Button(role: .destructive) {
                    isDeleting = true
                    Task { await deleteAccount() }
                } label: {
                    HStack {
                        if isDeleting { ProgressView().tint(.white) }
                        Text("Delete Account").bold()
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, minHeight: 36)
                }
                .buttonStyle(.borderedProminent)
                .tint(Color(hex: 0xB91C1C))
                .disabled(isDeleting || isLoadingSummary || summary?.isSoleActiveAdmin == true)
                .accessibilityIdentifier(TestIds.shared.DELETE_ACCOUNT_CONFIRM_BUTTON)
                Button("Cancel", role: .cancel) { dismiss() }
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .disabled(isDeleting)
            }
            .foregroundStyle(LahmColors.textPrimary)
            .padding(20)
        }
        .background(LahmColors.mediumBackground.ignoresSafeArea())
        .interactiveDismissDisabled(isDeleting)
        .task { await loadSummary() }
    }

    private func pendingCounts(_ summary: AccountDeletionSummaryDto) -> String {
        let markers = summary.pendingMarkersCount
        let photos = summary.pendingPhotosCount
        var counts: [String] = []
        if markers > 0 { counts.append("\(markers) pending marker\(markers == 1 ? "" : "s")") }
        if photos > 0 { counts.append("\(photos) pending photo\(photos == 1 ? "" : "s")") }
        return counts.joined(separator: " and ")
    }

    private func loadSummary() async {
        isLoadingSummary = true
        defer { isLoadingSummary = false }
        summary = try? await appState.container.authSession.getAccountDeletionSummary()
        if summary?.totalPendingCount == 0 { deletePending = false }
    }

    private func deleteAccount() async {
        defer { isDeleting = false }
        errorMessage = nil
        do {
            let result = try await appState.container.authSession.deleteAccount(deletePendingSubmissions: deletePending)
            guard result.deleted else {
                errorMessage = "Your account wasn’t deleted. Please try again."
                return
            }
            await appState.finishAccountDeletion()
            dismiss()
            appState.showToast("Account deleted")
        } catch {
            errorMessage = "Couldn’t delete your account. Please try again."
            await loadSummary()
        }
    }
}
