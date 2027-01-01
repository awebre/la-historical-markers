# LAHM UI Style Guide

This guide records the values that the iOS (SwiftUI) and Android (Jetpack Compose) apps use now. Use it for mockups and for new screens.

- **The code is the source of truth.** If a value here and the code do not agree, use the code and correct this guide.
- **Units:** iOS values are `pt`. Android values are `dp`, or `sp` for text. A single number applies to both platforms.
- **Do not make the platforms identical by accident.** Where the values differ, use the value for your platform. Section 7 lists the differences.
- **Rules that are not in the code** have the label **Guidance**.

| Area            | iOS (`mobile/iosApp/iosApp/`)                               | Android (`.../lahistoricalmarkers/android/`)                 |
| --------------- | ----------------------------------------------------------- | ------------------------------------------------------------ |
| Tokens          | `Theme/Colors.swift` (`LahmColors`, `LahmTypography`)       | `theme/Theme.kt` (`lahmPalette`, `LahmTypography`)           |
| Shared controls | `Components/CommonComponents.swift`                         | `components/CommonComponents.kt`                             |
| Photo picker    | `Screens/SubmitMarkerView.swift` (`ImagePreviewPickerView`) | `components/PhotoSelectionManager.kt` (`ImagePreviewPicker`) |
| Map and sheet   | `Screens/ExploreScreen.swift`                               | `screens/ExploreScreen.kt`                                   |
| Dock            | `LAHistoricalMarkersApp.swift` (`FloatingLiquidDock`)       | `MainActivity.kt` (`FloatingExpressiveDock`)                 |
| Grouped cards   | `Screens/SettingScreen.swift`                               | `screens/SettingScreen.kt`                                   |

---

## 1. Color

Use tokens, not hex literals. On Android, read `lahmPalette.*` in composables. The Android `LahmColors` object is only for code that is not composable, such as map bitmaps.

### Core palette

| Role                                   | Light     | Dark      | iOS `LahmColors.`                       | Android `lahmPalette.`    |
| -------------------------------------- | --------- | --------- | --------------------------------------- | ------------------------- |
| Screen background                      | `#F0E7DA` | `#17120D` | `mediumBackground`                      | `background`              |
| Surface (card, sheet)                  | `#FAF6F0` | `#231B14` | `lightBackground`                       | `surface`                 |
| Secondary surface (input, inline card) | `#F3ECE0` | `#2E241B` | `surfaceSecondary`                      | `surfaceSecondary`        |
| Text primary                           | `#231911` | `#F5EDE3` | `textPrimary`                           | `textPrimary`             |
| Text secondary                         | `#6E5C4C` | `#B3A18F` | `textSecondary`                         | `textSecondary`           |
| Primary (bronze, brass in dark)        | `#5C3A1E` | `#D8A962` | `primary`                               | `primary`                 |
| Primary dark                           | `#432812` | `#B88642` | `primaryDark`                           | `primaryDark`             |
| Content on primary                     | `#FAF6F0` | `#1C130B` | `onPrimary`                             | `onPrimary`               |
| Accent (antique brass)                 | `#C89B54` | `#D8A962` | `accent`                                | `accent`                  |
| Success (cypress)                      | `#1E6B3A` | `#45A366` | `secondaryPin`, `goGreen`, `checkGreen` | `secondaryPin`, `goGreen` |
| Destructive and error                  | `#C0483A` | `#E26D60` | `alert`                                 | `alert`                   |
| Warning, iOS                           | `#D49A2A` | `#E6B44C` | `yellow400`                             | n/a                       |
| Warning, Android                       | `#D99B26` | `#E5AE42` | n/a                                     | `warning`                 |

### Lines

| Role                             | Light                     | Dark                      | Token                              |
| -------------------------------- | ------------------------- | ------------------------- | ---------------------------------- |
| Hairline                         | `#5C3A1E` at 14%          | `#F5EDE3` at 12%          | iOS `separator`, Android `divider` |
| Card and control border, iOS     | Same as hairline          | Same as hairline          | `separator`                        |
| Card and control border, Android | `#5C3A1E` at 18% (`0x2E`) | `#F5EDE3` at 17% (`0x2B`) | `borderSubtle`                     |

### Platform-only tokens

| Token                                       | Light                        | Dark                         | Use                                     |
| ------------------------------------------- | ---------------------------- | ---------------------------- | --------------------------------------- |
| iOS `darkGrey`                              | `#C7B9A7`                    | `#57483A`                    | Grabber, list chevron, disabled fill    |
| iOS `lightText`                             | `#FAF6F0`                    | `#FAF6F0`                    | Text on a dark or colored fill          |
| iOS `plaqueHeaderBar`                       | `#432812`                    | `#17120D`                    | `AdminScreen` header, `LahmCard` header |
| Android `tonalButtonBg` / `tonalButtonText` | `#EBE1D2` / `#432812`        | `#352A20` / `#F5EDE3`        | Tonal pill                              |
| Android `badgeBg` / `badgeText`             | `#C89B54` at 20% / `#5C3A1E` | `#D8A962` at 20% / `#E8C486` | `LahmCardBadge`                         |
| Android `disabledBg` / `disabledText`       | `#DDD3C5` / `#8C7B6B`        | `#3A2F26` / `#807060`        | Disabled button                         |
| Android `onAccent`                          | `#231911`                    | `#1C130B`                    | Content on accent                       |
| Android `onGoGreen`                         | `#FAF6F0`                    | `#0D1E13`                    | Content on cypress                      |
| Android `onAlert`                           | `#FAF6F0`                    | `#1F0D0B`                    | Content on alert                        |
| Android `dockBg` / `dockActivePill`         | `#F6EFE4` / `#C89B54` at 28% | `#271E16` / `#D8A962` at 22% | Dock                                    |
| Android `toastBg` / `toastText`             | `#2E2015` / `#FAF6F0`        | `#F5EDE3` / `#1C130B`        | Toast                                   |

### The two reds

| Use                                                     | Value                                    | Where                                                      |
| ------------------------------------------------------- | ---------------------------------------- | ---------------------------------------------------------- |
| Semantic red: rows, ghost buttons, icons, error text    | `LahmColors.alert` / `lahmPalette.alert` | All screens                                                |
| Filled button for the final, permanent account deletion | `#B91C1C` with white text                | Only the last button in the Delete Account sheet or dialog |

- `#B91C1C` is a literal in `SettingScreen` on both platforms. It is not a token, and it does not change in dark mode.
- iOS `red500` and `red400` have the same values as `alert`. Use `alert` in new code.

### Contrast (calculated WCAG ratios)

| Pair                       | Light    | Dark | Result                         |
| -------------------------- | -------- | ---- | ------------------------------ |
| Text primary on surface    | 16.0     | 14.6 | Pass                           |
| Text secondary on surface  | 5.9      | 6.8  | Pass                           |
| Primary on surface         | 9.4      | 7.9  | Pass                           |
| Success on surface         | 6.1      | 5.4  | Pass                           |
| Alert on surface           | 4.6      | 5.3  | Pass                           |
| Alert on screen background | **4.05** | 5.8  | Light fails 4.5 for small text |
| Accent on surface          | **2.4**  | 7.9  | Light fails for text           |
| White on `#B91C1C`         | 6.5      | 6.5  | Pass                           |

**Guidance:** Accent text is only for the kicker, because the heading below it gives the context. Do not put information only in accent text. Put small red text on `surface`, not on the screen background.

---

## 2. Typography

There are no custom font files. iOS uses the system font and `design: .serif`. Android uses `FontFamily.Default` and `FontFamily.Serif`.

| Role                                     | iOS                                       | Android                                           |
| ---------------------------------------- | ----------------------------------------- | ------------------------------------------------- |
| Kicker                                   | 10 bold, tracking 1.1, uppercase, accent  | 11 SemiBold, tracking 1.4, uppercase, accent      |
| Screen title ("Settings")                | Serif 28 bold                             | Serif 28 Bold                                     |
| Marker detail title                      | Serif 21 bold                             | Serif 21 Bold, line height 26                     |
| Browse sheet heading                     | Serif 20 bold                             | Serif 19 Bold                                     |
| Submission step heading                  | Serif 19 bold                             | Serif 19 Bold, line height 25                     |
| Question in a step                       | Serif 17 semibold                         | Serif 17 SemiBold                                 |
| List row title (marker name)             | Serif 15.5 semibold                       | Serif 15 SemiBold, line height 20                 |
| Settings row label                       | 15.5 medium                               | 15.5 Medium                                       |
| Marker description                       | 15.5 regular, line spacing 4.5            | 15 Normal, line height 23                         |
| Helper text                              | 14 to 14.5 regular, text secondary        | 14 to 14.5 Normal, line height 20, text secondary |
| Row subtitle, metadata                   | 12 to 13                                  | 12 to 13                                          |
| Form label                               | 13 semibold, text secondary               | 13 SemiBold, tracking 0.2, text secondary         |
| Input text                               | 15                                        | 15, line height 22                                |
| `LahmButton` label                       | 15 semibold                               | 14 SemiBold, tracking 0.2                         |
| Small pill label                         | 12 to 12.5 semibold                       | 12 to 12.5 SemiBold                               |
| Dock label                               | 10.5, semibold if selected, medium if not | 11, SemiBold if selected, Medium if not           |
| Coordinates in `AdminScreen` (read-only) | 12.5 medium, `design: .monospaced`        | `FontFamily.Monospace`                            |

- iOS helpers: `LahmTypography.serifTitle(24)`, `serifHeading(20)`, `serifRowTitle(16)`, `kicker`. The numbers are the default sizes.
- Many Android screens set the font values inline. They do not read `MaterialTheme.typography`.
- Coordinate **inputs** use the usual input font. They are not monospaced.
- The code does not use tabular numbers.

---

## 3. Cards, containers, and dividers

### Card values

| Container               | iOS                                                    | Android                                                     |
| ----------------------- | ------------------------------------------------------ | ----------------------------------------------------------- |
| Grouped card (Settings) | Radius 16, `lightBackground`, 1 `separator`, no shadow | Radius 18, `surface`, 1 `borderSubtle`, elevation 1         |
| Admin card              | Radius 14, padding 12, 1 `separator`                   | Radius 14 to 16, or 20 with padding 18 for "Marker Details" |
| Inline card in a sheet  | Radius 12, `surfaceSecondary`, 1 `separator`           | Radius 12, `surfaceSecondary`, 1 `borderSubtle`             |
| Empty photo card        | Radius 14, padding 14, `surfaceSecondary`              | Radius 16, padding 14 x 12, `surfaceSecondary`              |
| Modal card              | n/a (native sheet)                                     | Radius 24, padding 22, elevation 8                          |
| Filter popover          | Radius 18, width 268, padding 14                       | Radius 20, width 276, padding 14                            |
| `LahmCard`              | Radius 18, bronze header, footer height 58             | Radius 22, `surface` header, elevation 6                    |

All iOS rounded rectangles use `style: .continuous`.

### Dividers

|                                            | iOS                                      | Android          |
| ------------------------------------------ | ---------------------------------------- | ---------------- |
| Element                                    | `Rectangle().fill(LahmColors.separator)` | `LahmDivider()`  |
| Thickness                                  | **0.5**                                  | **0.75** (not 1) |
| Leading inset in a grouped card            | 54                                       | 56               |
| Marker list inset                          | Leading 54, trailing 18                  | 18 on each side  |
| Below a sheet header, above a sheet footer | Full width                               | Full width       |

Put dividers between rows only. Do not put one above the first row or below the last row.

### Grouped card anatomy (`SettingScreen`)

```text
KICKER                          inset 4, then 8 gap
+------------------------------------------+
| [30x30 badge]  12  Row label          >  |  padding 14 horizontal, 11.5 vertical
|                ------------------------- |  inset divider
| [30x30 badge]  12  Row label          >  |
+------------------------------------------+
                                20 gap to the next section
```

- Screen padding: 18 horizontal. Top is 14 on iOS and 16 on Android.
- Bottom scroll padding: 108 on iOS and 114 on Android. This keeps the last row above the dock.
- Trailing icon: a chevron opens a screen in the app. An "open externally" arrow opens a URL. Sign Out and Delete Account have no trailing icon.
- Destructive row: the badge and the label use `alert`. The row has no red fill. It is the last row.
- `settingsCardStyle()` and `SettingsRow` are `private`. A new screen must copy the values, or you must move them to the shared components first.

---

## 4. Controls and components

### Kicker

iOS `BrassKicker(text:)`. Android `EditorialKicker(text)`. There is no Android `BrassKicker`. Put the kicker 2 above the heading in browse and submission sheets, and 4 above it in the marker detail.

### `LahmButton`

The button is always a full pill (iOS `Capsule`, Android radius 999).

|            | iOS                                                                    | Android                                                                              |
| ---------- | ---------------------------------------------------------------------- | ------------------------------------------------------------------------------------ |
| Style API  | `style: .solid`, `.tonal` (default), `.ghost`                          | No `style` parameter. `color` selects the look                                       |
| Solid      | `color` fill, `onPrimary` text                                         | `color = palette.primary`                                                            |
| Tonal      | `color` at 14% fill, `color` at 28% border (1), `color` text           | `color = palette.tonalButtonBg`, `contentColor = palette.tonalButtonText`, no border |
| Ghost      | Clear fill, `color` text, padding 12 x 10                              | Use `TextButton`, padding 12 x 8                                                     |
| Outlined   | Not available                                                          | Not available                                                                        |
| Usual size | Padding 18 x 11, no minimum height (approximately 40)                  | Padding 16 x 9, minimum height 42                                                    |
| Floating   | `floating: true`: minimum height 46, padding 22 x 12, shadow radius 10 | `elevated = true`: minimum height 48, padding 20 x 12, elevation 6                   |
| Icon       | `systemImage`, 14 semibold, gap 6                                      | No icon parameter                                                                    |
| Full width | `fullWidth: true`                                                      | `Modifier.fillMaxWidth()`                                                            |
| Disabled   | Solid: `darkGrey` at 45%. Text: `textSecondary` at 55%                 | `disabledBg` and `disabledText`                                                      |

- On iOS, set `foregroundColor: LahmColors.lightText` for a solid `alert` button.
- **Rounded-rectangle buttons** (radius 10) are only for the tool rows in `AdminScreen`, such as "Street View" and "Adjust Pin".
- **Small pills** ("Retry", "Resume", "Set Up"): solid `primary`, 12 to 12.5 semibold, padding 10 to 11 x 5 to 6.
- **Small neutral pills** ("Save Draft", "Paste lat, lng"): `surfaceSecondary` fill, 1 border, `primary` text, padding 10 x 5.

### Icon badges

| Badge                       | Size     | Radius | Fill                                                | Icon                          |
| --------------------------- | -------- | ------ | --------------------------------------------------- | ----------------------------- |
| Settings row                | 30       | 8      | Tint at 13%                                         | iOS 14.5 semibold, Android 17 |
| Notification row            | 30       | 8      | Cypress at 14%, brass at 15% (iOS) or 16% (Android) | Same as above                 |
| Signed-out account row      | 38       | 10     | `primary` at 12%                                    | iOS 18, Android 21            |
| Profile, iOS                | 38       | 10     | `accent` at 18%                                     | 18 semibold                   |
| Profile, Android            | 40       | Circle | `badgeBg`, 1 `accent` at 45% border                 | Serif initials, 14 Bold       |
| Inline prompt card, iOS     | 34       | 9      | Tint at 16% to 18%                                  | 16 semibold                   |
| Inline prompt card, Android | No badge | n/a    | n/a                                                 | Icon only, 20                 |

`IconBadge` is a different control. It is a 32 circle on a photo. Its kinds are `expand`, `trash`, `warning`, and `refresh`.

### Status badge: `LahmCardBadge`

Pill, 12 semibold, padding 10 x 5 (iOS) or 10 x 4 (Android). The fill is brass at 20%. The border is `accent` at 45%, 0.8 wide (iOS), or at 35%, 1 wide (Android).

### Form inputs: `FormGroup`

|                       | iOS                                                            | Android                                                 |
| --------------------- | -------------------------------------------------------------- | ------------------------------------------------------- |
| Label                 | 6 above the field, inset 2                                     | Same                                                    |
| Space above the group | 8                                                              | 14                                                      |
| Fill and radius       | `surfaceSecondary`, 12                                         | `surfaceSecondary`, 12                                  |
| Border                | **1.5**, `primary` at 28%                                      | **1.5**, `borderSubtle`                                 |
| Single-line           | Padding 13 x 11                                                | Padding 14 x 12, minimum height 46                      |
| Multiline             | Editor height 148, padding 9 x 6                               | Minimum height 104 (submission uses 96, admin uses 120) |
| Placeholder           | Multiline: `textSecondary` at 65%. Single-line: system default | `textSecondary` at 70%                                  |
| Focus state           | **None.** The border does not change                           | **None.** Only the cursor uses `primary`                |
| Error state           | **None on the field**                                          | **None on the field**                                   |

- Labels end with a colon, for example `Name:`.
- `CoordinateInputFields` puts two `FormGroup` controls side by side with a gap of 10. The error is 12 medium text in `alert` below the fields.
- `LocationEntrySwitch` is a card on iOS (radius 12, cypress track). It is a plain row on Android (`primary` track).

### `MarkerTypeSelector`

- Label: `Marker Type:`. The field has the same fill, radius, and border as `FormGroup`.
- Content: `MarkerIconPlaque` at 22, gap 10, then the type name.
- Padding: 12 x 8 (iOS), 14 x 12 (Android).
- iOS opens a native `.menu` picker. Android opens a `DropdownMenu` that has a plaque in each row.
- Get the names from `MarkerTypeHelpers.description(type)`. Do not type the names in the UI code.
- `OFFICIAL` uses a bronze plaque. `OTHER` uses a cypress plaque. Detail kickers are `OFFICIAL STATE MARKER` and `OTHER HISTORICAL SITE`.

### Alerts, banners, and toasts

| Component                       | Values                                                                                                                                                         |
| ------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `LahmAlert`, iOS                | Radius 14, padding 14, `alert` at 12% fill, 1.2 border at 38%. Warning icon. Serif 15 bold title in `textPrimary`. Body 14 in `textSecondary`. Ghost "Dismiss" |
| `LahmAlert`, Android            | Radius 14, padding 14, `alert` at 12% fill (20% in dark), 1 border at 45%. No icon. Serif 16 Bold title in `alert`. Body 14 in `textPrimary`. Filled "Dismiss" |
| Upload failure banner           | Radius 12, `surfaceSecondary`, 1 `accent` at 55% border. Wi-Fi-off icon in `primary`, 12.5 text, "Retry" pill. This is not red, because the user can recover   |
| Draft banner                    | Radius 12, `surfaceSecondary`, 1 draft-ink border at 45%. Title 13 semibold, subtitle 12, "Resume" or "View Drafts" pill                                       |
| Photo auto-fill banner          | Radius 12. Reading: `surfaceSecondary`. Filled: `accent` at 16% with a 45% border                                                                              |
| `AdminScreen` warnings, Android | Radius 14, tint at 10%, 1.2 border at 45%. The tint is `alert` for a high-confidence duplicate, or else `warning`                                              |
| `ToastBanner`, iOS              | Pill, `#231911` at 94%, `lightText`, 14 medium, check icon in `accent`, 1 `accent` at 40% border, padding 16 x 11                                              |
| `ToastBanner`, Android          | Pill, `toastBg`, `toastText`, 14 Medium, no icon, 1 `accent` at 35% border, padding 18 x 11                                                                    |

- Draft ink on iOS: `SavedCategoryIcon.inkColor(...)`, `#9A5B13` light, `#E5A94C` dark.
- Draft ink on Android: `inkColorForCategoryType(...)`, `#B56917` in both modes.

### Photos

| Element                 | iOS                                                    | Android                                            |
| ----------------------- | ------------------------------------------------------ | -------------------------------------------------- |
| Upload thumbnail        | 140 x 140, radius 12                                   | 140 box with 6 padding (128 image), radius 14      |
| Layout                  | Adaptive grid, minimum 136, gaps 12 x 16               | `FlowRow`, `SpaceEvenly`, vertical gap 14          |
| Upload overlay          | Black at 32%                                           | Same                                               |
| Progress pill           | 108 x 22, black at 68%, 0.8 white at 24% border        | Same                                               |
| Progress track and fill | Height 7, white at 28%, `plaqueBrassRim` with shimmer  | Height 7, white at 28%, `plaqueBrass` with shimmer |
| Uploaded                | Cypress check, 18, top leading                         | Cypress check, 20, top start                       |
| Error                   | Warning `IconBadge`, plus "Failed · Tap to Retry" pill | Warning `IconBadge`, plus "Failed · Retry" pill    |
| Delete                  | Trash `IconBadge`, top trailing, offset 8 outside      | Same                                               |
| Carousel                | Height 230 in detail (default 240), radius 14          | Height 190 in detail (default 210), radius 14      |
| Admin thumbnail         | 78, radius 10                                          | 80, radius 12                                      |
| Admin cover photo       | 2 `accent` border, plus "Cover" label                  | Same                                               |

**There is no `+ Add` tile in the app now.** The current controls are:

- Submission: a tonal "Add Photos" `LahmButton` (or "Add More Photos" once photos exist) below the thumbnails.
- Marker detail and admin: a small "Add Photo" pill.

**Guidance:** If a design needs an add tile, treat it as a new component. Use the thumbnail size and radius for the platform, a `surfaceSecondary` fill, the usual 1 border, and a `primary` plus icon. Include it in the design review.

The limit is 10 photos for each marker.

---

## 5. Explore map, sheet, and dock

The map fills the screen behind all other elements. The sheet is a **custom container**, not a system sheet. Do not replace it with `.sheet` or `ModalBottomSheet`.

### Sheet shell

|                   | iOS `FieldGuideSheetContainer`           | Android `ExploreBottomOverlay`     |
| ----------------- | ---------------------------------------- | ---------------------------------- |
| Top corner radius | 26                                       | 26                                 |
| Fill and border   | `lightBackground`, 1 `separator`         | `surface`, 1 `borderSubtle`        |
| Shadow            | Black at 18%, radius 18, y -4            | Elevation 12                       |
| Grabber           | **40 x 4.5**, `darkGrey` at 75%          | **36 x 4**, `textSecondary` at 35% |
| Grabber padding   | Top 10, bottom 8                         | Top 10, bottom 6                   |
| Header padding    | 18 horizontal, bottom 12 (submission 10) | Same, plus top 4                   |
| Snap spring       | Response 0.36, damping 0.86              | Damping 0.86, `StiffnessMediumLow` |

The user can drag the grabber and the header. A tap on the grabber changes the detent.

### Detents

The detents are `peek`, `medium`, and `expanded`. **"Compact" is not a detent.** It is a submission mode (`submitSheetCompact`) that makes `medium` shorter, so the map stays visible.

`H` is the screen height, `F` is `H` minus the top safe area, and `top` is the top inset.

| State                          | iOS                           | Android                                  |
| ------------------------------ | ----------------------------- | ---------------------------------------- |
| Peek                           | max(clearance + 78, 22% of F) | max(clearance + 76, 22% of H)            |
| Medium, browse                 | 46% of F                      | 45% of H (minimum 330, maximum 50% of H) |
| Medium, marker detail          | 64% of F                      | 67% of H (minimum 450)                   |
| Medium, compact submission     | **48% of F**                  | **48% of H**                             |
| Medium, full submission        | min(80% of H, H - top - 92)   | min(81% of H, H - top - 92)              |
| Expanded, browse               | 80% of H                      | min(78% of H, H - top - 88)              |
| Expanded, detail or submission | min(85% of H, H - top - 78)   | Same                                     |

- On Android, more limits apply on short screens. Read `ExploreBottomOverlay` for the full formula.
- The keyboard changes these heights on both platforms.
- Compact step: Set Location (while the Coordinates disclosure is collapsed). Full steps: Set Location with Coordinates expanded, Add Photos, Marker Details, Review & Submit, and Get Notified?.

### Controls above the map

| Control                 | iOS                                              | Android                                              |
| ----------------------- | ------------------------------------------------ | ---------------------------------------------------- |
| Filter and search pills | Height 44, `lahmGlassCapsule`                    | Height 48, `surface` at 96%, 1 border, elevation 6   |
| Pill row position       | 14 side padding, 10 above the sheet, gap 10      | Same                                                 |
| Recenter button         | 40 circle, `lahmGlassCircle`, top 8, trailing 14 | 42 circle, `surface` at 95%, top 12, end 14          |
| Active filter           | `primary` tint, `onPrimary` content              | `primary` fill, `onPrimary` content, `accent` border |

The filter and search pills are hidden during marker detail and submission.

**Glass:** `lahmGlassCapsule`, `lahmGlassCircle`, and `lahmGlassSurface` use `glassEffect` on iOS 26 and later. Earlier versions use `.ultraThinMaterial` with a 0.75 white border and a shadow. Android has no glass effect. It uses an almost opaque surface, a 1 border, and elevation.

### Marker detail (`ViewMarkerCard`)

- **Header:** plaque and kicker, then the serif 21 title. The distance badge is in the kicker row on iOS and at the end of the header on Android. The close button has a 44 touch target, with a visible circle of 32 (iOS) or 36 (Android).
- **Body:** 18 horizontal and 14 vertical padding.
- **Footer:** "Report" is a ghost button in `alert` at the leading edge. "Save" is a tonal pill at the trailing edge. The top padding is 10. The bottom padding is the dock clearance.

### Dock and bottom clearance

|                                  | iOS                       | Android                                           |
| -------------------------------- | ------------------------- | ------------------------------------------------- |
| Height                           | 56                        | 60                                                |
| Shape                            | Glass capsule             | Radius 28, `dockBg` at 97%, 1 border, elevation 8 |
| Side margin                      | 14                        | 14                                                |
| Bottom margin                    | 6 above the safe area     | 10 above the navigation bar                       |
| Selected tab                     | Capsule, `primary` at 14% | Radius 22, `dockActivePill`                       |
| Context button (add or GO)       | 56 circle, gap 10         | 56, radius 18, gap 10                             |
| **Dock clearance**               | **78 + bottom safe area** | **86 + navigation bar inset**                     |
| Gap from the dock to the content | 16                        | 16                                                |

The tabs are Explore, My Markers, and Settings. Moderators can also have a Moderate tab.

**Clearance rules**

1. The sheet goes behind the dock. The content must not.
2. Use the value that the shell supplies: `bottomClearance` (iOS) or `dockClearanceBottom` (Android). Do not type 78 or 86 in a new screen.
3. A pinned footer uses the clearance as its bottom padding.
4. Scroll content below a floating action bar needs more space:

|                                     | iOS                                 | Android                              |
| ----------------------------------- | ----------------------------------- | ------------------------------------ |
| Usual step                          | Clearance + 84                      | Clearance + 88                       |
| Manual location step                | Clearance + 124                     | Clearance + 128                      |
| Bar position with the keyboard open | max(clearance, keyboard height + 8) | 12 (the parent applies `imePadding`) |

### Submission footer

```text
[ x | < | Skip ]                         ( Next )
  cluster at the leading edge     solid pill at the trailing edge
```

- iOS: `FloatingGlassActionBar`, `DetachedGlassCluster` (height 46), `DetachedGlassOrbButton` (46).
- Android: `FloatingActionBar`, `DetachedFloatingCluster` (height 48), `DetachedFloatingOrb` (48).
- Bar padding: 18 horizontal, 18 top. A gradient of the sheet color is behind the bar.
- Dividers in the cluster: 1 x 22.
- Close uses `alert`. Back, Skip, and Save Draft use `primary`.
- Review step: `[ x | Save Draft ]` and `( Submit )`.
- Location edit from review: a single close orb and `( Save )`.

---

## 6. Design principles

The tone is a quiet Louisiana field guide: parchment, bronze, brass, and cypress. The map and the marker are the subject. The controls are not.

| Do                                                                        | Do not                                                               |
| ------------------------------------------------------------------------- | -------------------------------------------------------------------- |
| Use one solid `primary` action in each view                               | Put two solid buttons side by side                                   |
| Use `alert` for all destructive and error elements                        | Add another red, or use `#B91C1C` outside the final account deletion |
| Use a quiet red row or ghost button to start a deletion, then confirm it  | Put a filled red button in a list or a sheet footer                  |
| Use a swipe for quick list actions, then confirm: Reject in `primary`, Delete in `alert` | Repeat a reject or delete button on each row of the pending list |
| Use brass or neutral banners for problems that the user can recover from  | Show each problem as a red error                                     |
| Align the kicker, heading, and body to the same 18 leading edge           | Mix centered and left-aligned text in one step                       |
| Use serif for titles and marker names                                     | Use serif for body text, labels, or buttons                          |
| Keep the map visible above the sheet. Use compact mode for location steps | Cover the map in a step that asks about the location                 |
| Use a hairline and space to separate content                              | Put a card in a card, or add a heavy shadow                          |
| Use icons and words together with color                                   | Show a status with color only                                        |

Some screens do not obey the alignment rule now. The photo and review steps have centered helper text. **Guidance:** Align it to the left in new work.

### Accessibility (Guidance)

- **Text size:** Most iOS text uses fixed sizes (`.system(size:)`), so it does **not** scale with Dynamic Type. The Delete Account sheet uses some text styles that scale. Android `sp` text scales. New iOS screens must use a text style or `@ScaledMetric` if they must scale. Do not say that a screen supports Dynamic Type until you test it.
- **Height:** Use a minimum height, not a fixed height, for elements that contain text.
- **Width:** Test at 320. The content width is 284 after the 18 padding on each side. Two 140 iOS thumbnails and a gap of 12 need 292, so they become one column.
- **Footer width:** Do not add a fourth item to the footer cluster. Long primary labels do not fit beside it at 320.
- **Touch targets:** Use a minimum of 44 (iOS) or 48 (Android). Some current controls are smaller: `IconBadge` is 32, the edit-name button is 32, and the iOS cluster segments are 38 to 40 wide.
- **Labels:** Give each icon-only button an accessibility label. Add a `TestIds` value to each important control.
- **Modes:** Examine each design in light and dark mode. `primary` changes from dark bronze to light brass, so the text on it must be `onPrimary`, not white.

---

## 7. Known platform differences

Do not correct these as part of other work. Use the value for your platform.

| Item                                  | iOS                                                          | Android                                |
| ------------------------------------- | ------------------------------------------------------------ | -------------------------------------- |
| Kicker                                | `BrassKicker`, 10 bold, 1.1                                  | `EditorialKicker`, 11 SemiBold, 1.4    |
| Grouped card radius                   | 16, no shadow                                                | 18, elevation 1                        |
| Divider                               | 0.5, inset 54                                                | 0.75, inset 56                         |
| Grabber                               | 40 x 4.5                                                     | 36 x 4                                 |
| Input border                          | `primary` at 28%                                             | `borderSubtle` (17% to 18%)            |
| Tonal button                          | Tint and border                                              | Opaque sand, no border                 |
| Button label                          | 15                                                           | 14                                     |
| `LahmAlert`                           | Icon, ghost "Dismiss"                                        | No icon, red title, filled "Dismiss"   |
| Toast in dark mode                    | Dark pill                                                    | Light pill                             |
| Warning color                         | `#D49A2A` / `#E6B44C`                                        | `#D99B26` / `#E5AE42`                  |
| Location and approval switches        | Cypress                                                      | `primary`                              |
| Text on dark-mode cypress (GO button) | `lightText`, contrast **2.9**                                | `onGoGreen`, contrast 5.5              |
| Dark-mode plaque colors               | Lighter (`#56351A`, `#247A44`)                               | Same as light mode                     |
| Context button                        | Circle                                                       | Radius 18                              |
| "Delete Marker" in admin              | Tonal `alert`                                                | Filled `alert` in a "Danger Zone" card |
| Photo source names                    | "Camera Roll" in submission, "Choose from Library" in detail | Same                                   |

---

## 8. Checklist for a new screen

- [ ] All colors come from tokens and work in light and dark mode.
- [ ] The kicker, serif heading, and body start at the same leading edge.
- [ ] The view has one solid primary action.
- [ ] Destructive elements use `alert`.
- [ ] Cards, inputs, and dividers use the values for the platform.
- [ ] The footer uses the supplied dock clearance, and the scroll content can move fully above the footer.
- [ ] Location steps keep the map and the pin visible.
- [ ] The screen works at 320 wide, with large text, and with the keyboard open.
- [ ] Icon-only buttons have accessibility labels.
