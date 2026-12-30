import SwiftUI
import Shared

struct SettingScreen: View {
    @EnvironmentObject private var appState: AppState
    @ObservedObject private var pushManager = PushNotificationManager.shared
    @Environment(\.openURL) private var openURL

    @StateObject private var keyboard = KeyboardObserver()
    @State private var email = ""
    @State private var feedback = ""
    @State private var isSubmitting = false
    @State private var isSigningOut = false
    @State private var moderationInitialTab: ModerationTab? = nil
    @State private var showEditNameAlert = false
    @State private var editedDisplayName = ""
    @State private var isSavingDisplayName = false

    private var config: AppConfig { appState.container.config }

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                // Links Section
                VStack(alignment: .leading, spacing: 12) {
                    SectionHeading(kicker: "RESOURCES", text: "Links")

                    VStack(spacing: 0) {
                        LinkRow(
                            text: "Our Website",
                            systemImage: "safari",
                            badgeColor: LahmColors.primary,
                            textColor: LahmColors.textPrimary,
                            testId: TestIds.shared.LINK_WEBSITE
                        ) {
                            if let url = URL(string: config.websiteUrl) {
                                openURL(url)
                            }
                        }

                        Rectangle()
                            .fill(LahmColors.separator)
                            .frame(height: 0.5)
                            .padding(.leading, 56)

                        LinkRow(
                            text: "Source Code on GitHub",
                            systemImage: "chevron.left.forwardslash.chevron.right",
                            badgeColor: LahmColors.primary,
                            textColor: LahmColors.textPrimary,
                            testId: TestIds.shared.LINK_GITHUB
                        ) {
                            if let url = URL(string: config.githubUrl) {
                                openURL(url)
                            }
                        }

                        Rectangle()
                            .fill(LahmColors.separator)
                            .frame(height: 0.5)
                            .padding(.leading, 56)

                        LinkRow(
                            text: "Privacy Policy",
                            systemImage: "doc.text",
                            badgeColor: LahmColors.red500,
                            textColor: LahmColors.red500,
                            testId: TestIds.shared.LINK_PRIVACY
                        ) {
                            if let url = URL(string: config.privacyPolicyUrl) {
                                openURL(url)
                            }
                        }
                    }
                    .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(LahmColors.separator, lineWidth: 1)
                    )
                }

                // Feedback Section
                VStack(alignment: .leading, spacing: 12) {
                    SectionHeading(kicker: "GET IN TOUCH", text: "Feedback")

                    VStack(alignment: .leading, spacing: 8) {
                        Text("Have feedback about the app? We'd love to hear from you.")
                            .font(.system(size: 15))
                            .foregroundColor(LahmColors.textSecondary)
                            .padding(.bottom, 4)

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
                            color: LahmColors.red500,
                            style: .solid,
                            foregroundColor: LahmColors.lightText,
                            fullWidth: true,
                            disabled: feedback.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isSubmitting,
                            testId: TestIds.shared.FEEDBACK_SUBMIT_BUTTON
                        ) {
                            Task { await submitFeedback() }
                        }
                        .padding(.top, 12)
                    }
                    .padding(16)
                    .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(LahmColors.separator, lineWidth: 1)
                    )
                }

                // Field Guide Account Section
                accountSection
            }
            .padding(.horizontal, 18)
            .padding(.top, 18)
            .padding(.bottom, keyboard.isVisible ? max(108, keyboard.height + 72) : 108)
            .background {
                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture {
                        dismissActiveKeyboard()
                    }
            }
            }
            .background(LahmColors.mediumBackground.ignoresSafeArea())
            .scrollDismissesKeyboard(.interactively)

            if keyboard.isVisible {
                KeyboardDismissGlassButton()
                    .padding(.trailing, 16)
                    .padding(.bottom, keyboard.height + 12)
                    .ignoresSafeArea(edges: .bottom)
                    .transition(.scale(scale: 0.78).combined(with: .opacity))
            }
        }
        .animation(.spring(response: 0.28, dampingFraction: 0.82), value: keyboard.isVisible)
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

    private var accountSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeading(kicker: "ACCOUNT", text: "Field Guide Account")

            if appState.authSession.isSignedIn, let user = appState.authSession.user {
                VStack(spacing: 0) {
                    // Signed-in profile header
                    HStack(spacing: 12) {
                        Image(systemName: user.isAdmin ? "shield.checkered" : "person.crop.circle.fill")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundColor(LahmColors.primary)
                            .frame(width: 40, height: 40)
                            .background(LahmColors.accent.opacity(0.18), in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 8) {
                                let shownName = user.displayName.trimmingCharacters(in: .whitespacesAndNewlines)
                                Text(shownName.isEmpty ? "Anonymous Explorer" : shownName)
                                    .font(LahmTypography.serifRowTitle(16.5, weight: .bold))
                                    .foregroundColor(LahmColors.textPrimary)

                                let roleLabel: String = user.isAdmin ? "Admin" : (user.isModerator ? "Moderator" : "Explorer")
                                let badgeTint: Color = user.isAdmin ? LahmColors.accent : (user.isModerator ? LahmColors.secondaryPin : LahmColors.primary)
                                Text(roleLabel)
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(user.isAdmin ? LahmColors.primary : badgeTint)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 3)
                                    .background(badgeTint.opacity(0.16), in: Capsule())
                            }

                            Text("@\(user.userName)")
                                .font(.system(size: 13.5))
                                .foregroundColor(LahmColors.textSecondary)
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
                    .padding(14)

                    if user.isModerator {
                        LahmButton(
                            title: "Moderation Dashboard",
                            color: LahmColors.primary,
                            style: .solid,
                            systemImage: "checklist",
                            fullWidth: true,
                            testId: TestIds.shared.MODERATION_DASHBOARD_BUTTON
                        ) {
                            if appState.showModerationTab {
                                appState.moderationResetToPendingTrigger += 1
                                appState.selectedTab = .moderate
                            } else {
                                moderationInitialTab = .pending
                            }
                        }
                        .padding(.horizontal, 14)
                        .padding(.bottom, 12)
                    }

                    Rectangle()
                        .fill(LahmColors.separator)
                        .frame(height: 0.5)

                    AccountActionRow(
                        text: "Manage Passkeys",
                        systemImage: "key.fill",
                        badgeColor: LahmColors.primary,
                        textColor: LahmColors.textPrimary,
                        trailingChevron: true
                    ) {
                        moderationInitialTab = .passkeys
                    }

                    Rectangle()
                        .fill(LahmColors.separator)
                        .frame(height: 0.5)
                        .padding(.leading, 56)

                    HStack(spacing: 12) {
                        Image(systemName: "bell.fill")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(LahmColors.secondaryPin)
                            .frame(width: 32, height: 32)
                            .background(LahmColors.secondaryPin.opacity(0.14), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

                        VStack(alignment: .leading, spacing: 2) {
                            Text("Submission Updates")
                                .font(.system(size: 16, weight: .medium))
                                .foregroundColor(LahmColors.textPrimary)
                            Text("Approved, merged, or removed markers")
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
                        Rectangle()
                            .fill(LahmColors.separator)
                            .frame(height: 0.5)
                            .padding(.leading, 56)

                        HStack(spacing: 12) {
                            Image(systemName: "bell.badge.fill")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundColor(LahmColors.accent)
                                .frame(width: 32, height: 32)
                                .background(LahmColors.accent.opacity(0.15), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

                            VStack(alignment: .leading, spacing: 2) {
                                Text("Moderation Alerts")
                                    .font(.system(size: 16, weight: .medium))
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

                    Rectangle()
                        .fill(LahmColors.separator)
                        .frame(height: 0.5)
                        .padding(.leading, 56)

                    AccountActionRow(
                        text: isSigningOut ? "Signing Out..." : "Sign Out",
                        systemImage: "rectangle.portrait.and.arrow.right",
                        badgeColor: LahmColors.red500,
                        textColor: LahmColors.red500,
                        trailingChevron: false,
                        disabled: isSigningOut,
                        testId: TestIds.shared.AUTH_SIGN_OUT_BUTTON
                    ) {
                        Task { await signOut() }
                    }
                }
                .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                )
            } else {
                VStack(spacing: 0) {
                    AccountActionRow(
                        text: appState.authSession.isRestoring ? "Restoring Session..." : "Account & Moderation",
                        systemImage: "key.viewfinder",
                        badgeColor: LahmColors.primary,
                        textColor: LahmColors.textPrimary,
                        trailingChevron: !appState.authSession.isRestoring,
                        disabled: appState.authSession.isRestoring,
                        testId: TestIds.shared.MORE_ACCOUNT_ROW
                    ) {
                        appState.presentAuthSheet()
                    }
                }
                .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(LahmColors.separator, lineWidth: 1)
                )
            }
        }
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

    private func submitFeedback() async {
        isSubmitting = true
        defer { isSubmitting = false }
        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            try await appState.container.api.submitFeedback(
                email: trimmedEmail.isEmpty ? nil : trimmedEmail,
                feedback: feedback
            )
            email = ""
            feedback = ""
            appState.showToast("Thanks for your feedback!")
        } catch {
            appState.showToast("Failed to submit feedback. Please try again.")
        }
    }
}

private struct SectionHeading: View {
    let kicker: String
    let text: String

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            BrassKicker(text: kicker)
            Text(text)
                .font(LahmTypography.serifTitle(26, weight: .bold))
                .foregroundColor(LahmColors.textPrimary)
        }
        .padding(.horizontal, 2)
    }
}

private struct LinkRow: View {
    let text: String
    let systemImage: String
    let badgeColor: Color
    let textColor: Color
    let testId: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: systemImage)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(badgeColor)
                    .frame(width: 32, height: 32)
                    .background(badgeColor.opacity(0.13), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

                Text(text)
                    .font(.system(size: 16, weight: .medium))
                    .foregroundColor(textColor)

                Spacer()

                Image(systemName: "arrow.up.right")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(LahmColors.textSecondary)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 13)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(testId)
    }
}

private struct AccountActionRow: View {
    let text: String
    let systemImage: String
    let badgeColor: Color
    let textColor: Color
    var trailingChevron: Bool = true
    var disabled: Bool = false
    var testId: String? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: systemImage)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(badgeColor)
                    .frame(width: 32, height: 32)
                    .background(badgeColor.opacity(0.13), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

                Text(text)
                    .font(.system(size: 16, weight: .medium))
                    .foregroundColor(textColor)

                Spacer()

                if trailingChevron {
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
        .disabled(disabled)
        .modifier(OptionalTestId(testId: testId))
    }
}
