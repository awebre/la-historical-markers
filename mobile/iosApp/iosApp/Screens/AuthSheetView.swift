import SwiftUI
import Shared

struct AuthSheetView: View {
    @EnvironmentObject private var appState: AppState
    let initialInviteCode: String?
    let startInInviteMode: Bool
    let onDismiss: () -> Void

    @State private var isInviteMode: Bool
    @State private var inviteCode: String
    @State private var userName: String = ""
    @State private var displayName: String = ""
    @State private var anonymousDisplayName: String = ""
    @State private var isWorking: Bool = false
    @State private var errorMessage: String = ""

    init(
        initialInviteCode: String? = nil,
        startInInviteMode: Bool = false,
        onDismiss: @escaping () -> Void
    ) {
        self.initialInviteCode = initialInviteCode
        self.startInInviteMode = startInInviteMode
        self.onDismiss = onDismiss
        _isInviteMode = State(initialValue: startInInviteMode || !(initialInviteCode ?? "").isEmpty)
        _inviteCode = State(initialValue: Self.formatInviteCodeBody(initialInviteCode ?? ""))
    }

    private static func formatInviteCodeBody(_ raw: String) -> String {
        let alnum = raw.uppercased().filter { $0.isASCII && ($0.isLetter || $0.isNumber) }
        let stripped = alnum.hasPrefix("LAHM") ? String(alnum.dropFirst(4)) : alnum
        let body = String(stripped.prefix(8))
        if body.count > 4 {
            return "\(body.prefix(4))-\(body.dropFirst(4))"
        }
        return body
    }

    private var trimmedInviteCode: String {
        inviteCode.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            ScrollView {
                VStack(spacing: 18) {
                    // Top header emblem
                    VStack(spacing: 10) {
                        Image(systemName: isInviteMode ? "person.badge.key.fill" : "key.viewfinder")
                            .font(.system(size: 30, weight: .semibold))
                            .foregroundColor(LahmColors.primary)
                            .frame(width: 64, height: 64)
                            .background(LahmColors.accent.opacity(0.18), in: Circle())
                            .overlay(
                                Circle()
                                    .strokeBorder(LahmColors.accent.opacity(0.5), lineWidth: 1.2)
                            )

                        BrassKicker(text: isInviteMode ? "INVITE REDEMPTION" : "FIELD GUIDE ACCOUNT")

                        Text(isInviteMode ? "Create Your Passkey" : "Account & Passkeys")
                            .font(LahmTypography.serifTitle(26, weight: .bold))
                            .foregroundColor(LahmColors.textPrimary)
                            .multilineTextAlignment(.center)

                        Text(
                            isInviteMode
                                ? "Enter your invite or device-link code to register a passkey on this device."
                                : "Sign in or create an anonymous passkey account — no email needed — to track markers you submit."
                        )
                        .font(.system(size: 14.5))
                        .foregroundColor(LahmColors.textSecondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 12)
                    }
                    .padding(.top, 28)

                    if !errorMessage.isEmpty {
                        LahmAlert(text: errorMessage) {
                            errorMessage = ""
                        }
                    }

                    if isInviteMode {
                        inviteModeCard
                    } else {
                        signInModeCard
                    }

                    if appState.isLocalDevEnvironment {
                        localDevSection
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 112)
                .background {
                    Color.clear
                        .contentShape(Rectangle())
                        .onTapGesture {
                            dismissActiveKeyboard()
                        }
                }
            }
            .scrollDismissesKeyboard(.interactively)

            // Option B detached floating close orb
            FloatingGlassActionBar {
                DetachedGlassOrbButton(
                    systemImage: "xmark",
                    color: LahmColors.primary,
                    disabled: isWorking,
                    accessibilityLabelText: "Close"
                ) {
                    onDismiss()
                }

                Spacer()

                if isWorking {
                    HStack(spacing: 8) {
                        ProgressView()
                            .tint(LahmColors.primary)
                        Text("Working...")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundColor(LahmColors.textSecondary)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .lahmGlassCapsule(interactive: false)
                }
            }
        }
        .background(LahmColors.lightBackground.ignoresSafeArea())
        .onChange(of: initialInviteCode) { _, newValue in
            if let code = newValue, !code.isEmpty {
                inviteCode = Self.formatInviteCodeBody(code)
                isInviteMode = true
            }
        }
    }

    private var signInModeCard: some View {
        VStack(spacing: 14) {
            LahmButton(
                title: isWorking ? "Working..." : "Sign In with Passkey",
                color: LahmColors.primary,
                style: .solid,
                systemImage: "person.badge.key.fill",
                fullWidth: true,
                disabled: isWorking,
                testId: TestIds.shared.AUTH_SIGN_IN_PASSKEY_BUTTON
            ) {
                Task { await signInWithPasskey() }
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Display Name (optional):")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundColor(LahmColors.textSecondary)
                    .padding(.horizontal, 2)

                TextField("e.g. BayouExplorer (optional)", text: $anonymousDisplayName)
                    .disabled(isWorking)
                    .textInputAutocapitalization(.words)
                    .font(.system(size: 15))
                    .foregroundColor(LahmColors.textPrimary)
                    .padding(.horizontal, 13)
                    .padding(.vertical, 10)
                    .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(LahmColors.primary.opacity(0.24), lineWidth: 1.2)
                    )
            }

            LahmButton(
                title: isWorking ? "Working..." : "Create Anonymous Account",
                color: LahmColors.secondaryPin,
                style: .tonal,
                systemImage: "person.crop.circle.badge.plus",
                fullWidth: true,
                disabled: isWorking,
                testId: TestIds.shared.AUTH_CREATE_ANONYMOUS_BUTTON
            ) {
                Task { await createAnonymousAccount() }
            }

            Text("Uses only a passkey — no email or personal info stored.")
                .font(.system(size: 12))
                .foregroundColor(LahmColors.textSecondary)
                .multilineTextAlignment(.center)

            Rectangle()
                .fill(LahmColors.separator)
                .frame(height: 0.5)
                .padding(.vertical, 2)

            LahmButton(
                title: "Have an invite code?",
                color: LahmColors.primary,
                style: .tonal,
                systemImage: "envelope.open",
                fullWidth: true,
                disabled: isWorking,
                testId: TestIds.shared.AUTH_HAVE_INVITE_BUTTON
            ) {
                errorMessage = ""
                withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                    isInviteMode = true
                }
            }
        }
        .padding(18)
        .background(LahmColors.surfaceSecondary.opacity(0.65), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private var inviteModeCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            VStack(alignment: .leading, spacing: 6) {
                Text("Invite or Device Link Code:")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(LahmColors.textSecondary)
                    .padding(.horizontal, 2)

                HStack(spacing: 2) {
                    Text("LAHM-")
                        .font(.system(size: 16, weight: .semibold, design: .monospaced))
                        .foregroundColor(LahmColors.textSecondary)

                    TextField(
                        "XXXX-XXXX",
                        text: Binding(
                            get: { inviteCode },
                            set: { inviteCode = Self.formatInviteCodeBody($0) }
                        )
                    )
                    .disabled(isWorking)
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled(true)
                    .font(.system(size: 16, weight: .semibold, design: .monospaced))
                    .foregroundColor(LahmColors.textPrimary)
                    .accessibilityIdentifier(TestIds.shared.AUTH_INVITE_CODE_INPUT)
                }
                .padding(.horizontal, 13)
                .padding(.vertical, 12)
                .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(LahmColors.primary.opacity(0.32), lineWidth: 1.5)
                )
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Handle / Username:")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(LahmColors.textSecondary)
                    .padding(.horizontal, 2)

                TextField("e.g. austin (optional for device link)", text: $userName)
                    .disabled(isWorking)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled(true)
                    .font(.system(size: 15))
                    .foregroundColor(LahmColors.textPrimary)
                    .padding(.horizontal, 13)
                    .padding(.vertical, 11)
                    .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(LahmColors.primary.opacity(0.28), lineWidth: 1.5)
                    )
                    .accessibilityIdentifier(TestIds.shared.AUTH_USERNAME_INPUT)
            }
            .padding(.top, 4)

            VStack(alignment: .leading, spacing: 6) {
                Text("Display Name:")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(LahmColors.textSecondary)
                    .padding(.horizontal, 2)

                TextField("Your name (optional)", text: $displayName)
                    .disabled(isWorking)
                    .textInputAutocapitalization(.words)
                    .font(.system(size: 15))
                    .foregroundColor(LahmColors.textPrimary)
                    .padding(.horizontal, 13)
                    .padding(.vertical, 11)
                    .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(LahmColors.primary.opacity(0.28), lineWidth: 1.5)
                    )
                    .accessibilityIdentifier(TestIds.shared.AUTH_DISPLAY_NAME_INPUT)
            }
            .padding(.top, 4)

            LahmButton(
                title: isWorking ? "Creating Passkey..." : "Create Passkey",
                color: LahmColors.primary,
                style: .solid,
                systemImage: "key.fill",
                fullWidth: true,
                disabled: isWorking || trimmedInviteCode.isEmpty,
                testId: TestIds.shared.AUTH_CREATE_PASSKEY_BUTTON
            ) {
                dismissActiveKeyboard()
                Task { await registerPasskey() }
            }
            .padding(.top, 10)

            LahmButton(
                title: "Back to Passkey Sign In",
                color: LahmColors.textSecondary,
                style: .ghost,
                fullWidth: true,
                disabled: isWorking
            ) {
                errorMessage = ""
                withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                    isInviteMode = false
                }
            }
        }
        .padding(18)
        .background(LahmColors.surfaceSecondary.opacity(0.65), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(LahmColors.separator, lineWidth: 1)
        )
    }

    private var localDevSection: some View {
        VStack(spacing: 8) {
            BrassKicker(text: "LOCAL DEVELOPMENT")

            LahmButton(
                title: "Local Dev Admin Sign In",
                color: LahmColors.secondaryPin,
                style: .tonal,
                systemImage: "wrench.and.screwdriver",
                fullWidth: true,
                disabled: isWorking,
                testId: TestIds.shared.AUTH_DEV_LOGIN_BUTTON
            ) {
                Task { await devSignIn() }
            }
            LahmButton(
                title: "Local Dev Moderator Sign In",
                color: LahmColors.secondaryPin,
                style: .tonal,
                systemImage: "wrench.and.screwdriver",
                fullWidth: true,
                disabled: isWorking,
                testId: TestIds.shared.AUTH_DEV_MODERATOR_BUTTON
            ) {
                Task { await devSignIn(moderator: true) }
            }
        }
        .padding(.top, 8)
    }

    private func signInWithPasskey() async {
        errorMessage = ""
        isWorking = true
        defer { isWorking = false }

        do {
            let options = try await appState.container.authApi.requestPasskeyLoginOptions(userName: nil)
            let credentialJson = try await IosPasskeyProvider.shared.authenticate(optionsJson: options.optionsJson)
            let response = try await appState.container.authSession.completePasskeyLogin(
                challengeId: options.challengeId,
                credentialJson: credentialJson,
                deviceLabel: IosPasskeyProvider.defaultDeviceLabel
            )
            appState.showToast("Signed in as \(response.user.displayName)")
            onDismiss()
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // User cancelled system passkey sheet; do not show an error alert.
        } catch {
            errorMessage = error.localizedDescription.isEmpty
                ? "Unable to sign in with passkey."
                : error.localizedDescription
        }
    }

    private func createAnonymousAccount() async {
        errorMessage = ""
        isWorking = true
        defer { isWorking = false }

        do {
            let trimmedAnon = anonymousDisplayName.trimmingCharacters(in: .whitespacesAndNewlines)
            let options = try await appState.container.authApi.requestAnonymousPasskeyRegisterOptions(
                displayName: trimmedAnon.isEmpty ? nil : trimmedAnon
            )
            let credentialJson = try await IosPasskeyProvider.shared.register(optionsJson: options.optionsJson)
            _ = try await appState.container.authSession.completeAnonymousPasskeyRegistration(
                challengeId: options.challengeId,
                credentialJson: credentialJson,
                deviceLabel: IosPasskeyProvider.defaultDeviceLabel
            )
            appState.showToast("Anonymous account created.")
            onDismiss()
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // Cancelled cleanly.
        } catch {
            let raw = error.localizedDescription
            errorMessage = raw.isEmpty
                ? "Passkeys require iCloud Keychain and a device passcode. You can still submit markers without an account."
                : raw
        }
    }

    private func registerPasskey() async {
        guard !trimmedInviteCode.isEmpty else { return }
        errorMessage = ""
        isWorking = true
        defer { isWorking = false }

        let trimmedUser = userName.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedDisplay = displayName.trimmingCharacters(in: .whitespacesAndNewlines)

        do {
            let options = try await appState.container.authApi.requestPasskeyRegisterOptions(
                inviteCode: "LAHM-\(trimmedInviteCode)",
                userName: trimmedUser.isEmpty ? nil : trimmedUser,
                displayName: trimmedDisplay.isEmpty ? nil : trimmedDisplay,
                accessToken: nil
            )
            let credentialJson = try await IosPasskeyProvider.shared.register(optionsJson: options.optionsJson)
            let response = try await appState.container.authSession.completePasskeyRegistration(
                challengeId: options.challengeId,
                credentialJson: credentialJson,
                deviceLabel: IosPasskeyProvider.defaultDeviceLabel
            )
            appState.showToast("Welcome, \(response.user.displayName)!")
            onDismiss()
        } catch let providerError as PasskeyProviderError where providerError.isCancellation {
            // User cancelled system passkey prompt cleanly.
        } catch {
            errorMessage = error.localizedDescription.isEmpty
                ? "Unable to create passkey. Check your invite code and try again."
                : error.localizedDescription
        }
    }

    private func devSignIn(moderator: Bool = false) async {
        errorMessage = ""
        isWorking = true
        defer { isWorking = false }

        do {
            let response = try await appState.container.authSession.devSignIn(
                role: moderator ? "Moderator" : "Admin",
                userName: moderator ? "local-moderator" : nil,
                displayName: moderator ? "Local Dev Moderator" : nil
            )
            appState.showToast("Signed in as \(response.user.displayName)")
            onDismiss()
        } catch {
            errorMessage = error.localizedDescription.isEmpty
                ? "Local dev sign-in failed."
                : error.localizedDescription
        }
    }
}
