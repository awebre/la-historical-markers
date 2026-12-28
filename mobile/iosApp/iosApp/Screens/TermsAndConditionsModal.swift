import SwiftUI
import Shared

struct TermsAndConditionsModal: View {
    @EnvironmentObject private var appState: AppState
    @State private var showSafari = false

    var body: some View {
        VStack(spacing: 24) {
            Spacer()

            ZStack {
                Circle()
                    .fill(LahmColors.surfaceSecondary)
                    .frame(width: 96, height: 96)
                    .overlay(
                        Circle()
                            .strokeBorder(LahmColors.accent.opacity(0.65), lineWidth: 1.5)
                    )
                MarkerIconPlaque(type: .official, size: 50)
            }

            VStack(spacing: 10) {
                BrassKicker(text: "LOUISIANA HISTORICAL MARKERS")

                Text("Read and Accept the Terms and Conditions to Continue")
                    .font(LahmTypography.serifTitle(25, weight: .bold))
                    .foregroundColor(LahmColors.textPrimary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 24)

                Text("Before exploring the field guide, please review and accept our terms of use.")
                    .font(.system(size: 15))
                    .foregroundColor(LahmColors.textSecondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 32)
            }

            HStack(spacing: 14) {
                LahmButton(
                    title: "Read",
                    color: LahmColors.primary,
                    style: .tonal,
                    systemImage: "doc.text",
                    testId: TestIds.shared.TERMS_READ_BUTTON
                ) {
                    showSafari = true
                }

                LahmButton(
                    title: "Accept",
                    color: LahmColors.primary,
                    style: .solid,
                    systemImage: "checkmark",
                    testId: TestIds.shared.TERMS_ACCEPT_BUTTON
                ) {
                    appState.acceptTerms()
                }
            }
            .padding(.top, 6)

            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(LahmColors.lightBackground.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(TestIds.shared.TERMS_MODAL)
        .sheet(isPresented: $showSafari) {
            if let url = URL(string: appState.container.config.termsUrl) {
                SafariView(url: url)
                    .ignoresSafeArea()
            }
        }
    }
}
