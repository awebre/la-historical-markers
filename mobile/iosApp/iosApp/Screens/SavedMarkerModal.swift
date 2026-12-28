import SwiftUI
import Shared

struct IdentifiableSavedMarker: Identifiable {
    let id: Int32
    let marker: SavedMarker

    init(_ marker: SavedMarker) {
        self.id = marker.id
        self.marker = marker
    }
}

struct SavedMarkerModal: View {
    @EnvironmentObject private var appState: AppState
    let marker: SavedMarker
    let onDismiss: () -> Void

    @State private var selectedCategories: [SavedMarkerCategory]
    @State private var customText: String
    @FocusState private var isCustomFocused: Bool

    init(marker: SavedMarker, onDismiss: @escaping () -> Void) {
        self.marker = marker
        self.onDismiss = onDismiss
        _selectedCategories = State(initialValue: marker.categories)
        let existingCustom = marker.categories.first { $0.type == SavedMarkerCategory.companion.TYPE_CUSTOM }
        _customText = State(initialValue: existingCustom?.value ?? "")
    }

    private var isCustomSelected: Bool {
        isCategorySelected(SavedMarkerCategory.companion.TYPE_CUSTOM)
    }

    private var customSuggestions: [String] {
        FuzzyMatcher.shared.search(
            query: customText,
            options: appState.allCustomCategories(),
            emptyLimit: 5
        )
    }

    private var shouldShowDropdown: Bool {
        isCustomFocused &&
        !customSuggestions.isEmpty &&
        (customSuggestions.count > 1 || customSuggestions.first != customText)
    }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                ScrollView {
                    VStack(spacing: 18) {
                        Spacer(minLength: 28)

                        VStack(spacing: 10) {
                            MarkerIconPlaque(type: marker.type, size: 36)

                            BrassKicker(text: "SAVE TO FIELD LOG")

                            Text(marker.name)
                                .font(LahmTypography.serifTitle(25, weight: .bold))
                                .foregroundColor(LahmColors.textPrimary)
                                .multilineTextAlignment(.center)
                                .padding(.horizontal, 16)

                            Text("You have saved this marker to your map. Select one or more of the categories below.")
                                .font(.system(size: 15))
                                .foregroundColor(LahmColors.textSecondary)
                                .multilineTextAlignment(.center)
                                .padding(.horizontal, 20)
                        }

                        VStack(spacing: 16) {
                            HStack(alignment: .top, spacing: 8) {
                                PassportStampPickerButton(
                                    type: SavedMarkerCategory.companion.TYPE_VISITED,
                                    label: "Visited",
                                    isActive: isCategorySelected(SavedMarkerCategory.companion.TYPE_VISITED),
                                    testId: TestIds.shared.SAVED_CATEGORY_VISITED
                                ) {
                                    toggleCategory(SavedMarkerCategory.companion.VISITED)
                                }

                                PassportStampPickerButton(
                                    type: SavedMarkerCategory.companion.TYPE_AUTHORED,
                                    label: "Authored",
                                    isActive: isCategorySelected(SavedMarkerCategory.companion.TYPE_AUTHORED),
                                    testId: TestIds.shared.SAVED_CATEGORY_AUTHORED
                                ) {
                                    toggleCategory(SavedMarkerCategory.companion.AUTHORED)
                                }

                                PassportStampPickerButton(
                                    type: SavedMarkerCategory.companion.TYPE_FOR_LATER,
                                    label: "For Later",
                                    isActive: isCategorySelected(SavedMarkerCategory.companion.TYPE_FOR_LATER),
                                    testId: TestIds.shared.SAVED_CATEGORY_FOR_LATER
                                ) {
                                    toggleCategory(SavedMarkerCategory.companion.FOR_LATER)
                                }

                                PassportStampPickerButton(
                                    type: SavedMarkerCategory.companion.TYPE_CUSTOM,
                                    label: customText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                                        ? "Custom"
                                        : customText.trimmingCharacters(in: .whitespacesAndNewlines),
                                    isActive: isCustomSelected,
                                    testId: TestIds.shared.SAVED_CATEGORY_CUSTOM
                                ) {
                                    toggleCategory(SavedMarkerCategory.companion.custom(value: customText))
                                }
                            }
                            .padding(.vertical, 14)
                            .padding(.horizontal, 10)
                            .background(LahmColors.surfaceSecondary.opacity(0.65), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 18, style: .continuous)
                                    .strokeBorder(LahmColors.separator, lineWidth: 1)
                            )

                            if isCustomSelected {
                                VStack(alignment: .leading, spacing: 6) {
                                    TextField("Find or Add Custom Category", text: $customText)
                                        .focused($isCustomFocused)
                                        .font(.system(size: 15))
                                        .foregroundColor(LahmColors.textPrimary)
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 12)
                                        .background(LahmColors.surfaceSecondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                                .strokeBorder(LahmColors.primary.opacity(0.32), lineWidth: 1.5)
                                        )
                                        .accessibilityIdentifier(TestIds.shared.SAVED_CUSTOM_INPUT)

                                    if shouldShowDropdown {
                                        VStack(alignment: .leading, spacing: 0) {
                                            ForEach(customSuggestions, id: \.self) { suggestion in
                                                Button {
                                                    customText = suggestion
                                                    isCustomFocused = false
                                                } label: {
                                                    Text(suggestion)
                                                        .font(.system(size: 15, weight: .medium))
                                                        .foregroundColor(LahmColors.textPrimary)
                                                        .frame(maxWidth: .infinity, alignment: .leading)
                                                        .padding(.horizontal, 14)
                                                        .padding(.vertical, 10)
                                                }
                                                .buttonStyle(.plain)

                                                if suggestion != customSuggestions.last {
                                                    Rectangle()
                                                        .fill(LahmColors.separator)
                                                        .frame(height: 0.5)
                                                }
                                            }
                                        }
                                        .background(LahmColors.lightBackground, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                                .strokeBorder(LahmColors.separator, lineWidth: 1)
                                        )
                                        .shadow(color: Color.black.opacity(0.12), radius: 8, y: 3)
                                    }
                                }
                                .padding(.top, 4)
                            }
                        }
                        .padding(.horizontal, 18)
                        .padding(.vertical, 12)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.bottom, 108)
                    .background {
                        Color.clear
                            .contentShape(Rectangle())
                            .onTapGesture {
                                dismissActiveKeyboard()
                            }
                    }
                }
                .scrollDismissesKeyboard(.interactively)

                FloatingGlassActionBar {
                    DetachedGlassOrbButton(
                        systemImage: "trash",
                        color: LahmColors.alert,
                        accessibilityLabelText: "Delete",
                        testId: TestIds.shared.SAVED_DELETE_BUTTON
                    ) {
                        appState.removeSavedMarker(id: marker.id)
                        onDismiss()
                    }

                    Spacer()

                    LahmButton(
                        title: "Done",
                        color: LahmColors.primary,
                        style: .solid,
                        floating: true,
                        disabled: selectedCategories.isEmpty,
                        testId: TestIds.shared.SAVED_DONE_BUTTON
                    ) {
                        let finalCategories = selectedCategories.map { cat -> SavedMarkerCategory in
                            if cat.type == SavedMarkerCategory.companion.TYPE_CUSTOM {
                                return SavedMarkerCategory.companion.custom(value: customText)
                            }
                            return cat
                        }
                        let updated = SavedMarker(
                            id: marker.id,
                            name: marker.name,
                            type: marker.type,
                            latitude: marker.latitude,
                            longitude: marker.longitude,
                            categories: finalCategories
                        )
                        appState.updateSavedMarker(updated)
                        onDismiss()
                    }
                }
            }
            .background(LahmColors.lightBackground.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    private func isCategorySelected(_ type: String) -> Bool {
        selectedCategories.contains { $0.type == type }
    }

    private func toggleCategory(_ category: SavedMarkerCategory) {
        let generator = UIImpactFeedbackGenerator(style: .light)
        generator.impactOccurred(intensity: 0.65)
        withAnimation(.spring(response: 0.24, dampingFraction: 0.8)) {
            if let idx = selectedCategories.firstIndex(where: { $0.type == category.type }) {
                selectedCategories.remove(at: idx)
                if category.type == SavedMarkerCategory.companion.TYPE_CUSTOM {
                    customText = ""
                    isCustomFocused = false
                }
            } else {
                selectedCategories.append(category)
            }
        }
    }
}

private struct PassportStampPickerButton: View {
    let type: String
    let label: String
    let isActive: Bool
    let testId: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            PassportStampMedallion(
                type: type,
                label: label,
                count: nil,
                isFilled: isActive,
                isMuted: !isActive,
                diameter: 56
            )
            .frame(maxWidth: .infinity)
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(testId)
    }
}
