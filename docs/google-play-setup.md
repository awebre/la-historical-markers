# Google Play Setup & Launch Checklist

Tracking the setup of **LA Historical Markers** (`com.austinwebre.lahistoricalmarkers.v2`) on Google Play Console, plus the remaining pre-launch items (including automated account deletion).

## Current Status

- **Paused at:** **Data safety** — pausing Play Console setup to build an automated **Delete My Account** feature (both in-app and web instructions/flow) so Data safety and Production review pass cleanly on both Google Play and the Apple App Store.
- **Package Name:** `com.austinwebre.lahistoricalmarkers.v2`
- **Privacy Policy URL:** `https://lahistoricalmarkers.com/privacy-policy/`
- **Latest Signed `.aab` Artifact:** `android-release-2.0-55` from [run #52814631648](https://github.com/awebre/la-historical-markers/actions/runs/52814631648) (`gh run download 52814631648 --repo awebre/la-historical-markers -n android-release-2.0-55`) *(re-download newer build after Delete Account ships)*

---

## Completed Play Console Steps

- [x] Google Play developer account verified
- [x] App created in Play Console (`LA Historical Markers`, Free, App, English US, `com.austinwebre.lahistoricalmarkers.v2`)
- [x] **Privacy policy:** `https://lahistoricalmarkers.com/privacy-policy/`
- [x] **App access:** All functionality available without special access
- [x] **Ads:** No ads
- [x] **Content ratings (IARC):** Reference/Educational, no violence/chat/live location sharing
- [x] **Target audience:** 13+ / 18+ (under 13 unchecked; does not appeal to children)
- [x] **Declarations:** News (No), Government (No), Financial (None), Health (None), Advertising ID (No)

---

## Blocker to Build Before Finishing Data Safety

### Automated "Delete My Account" Feature (Google Play + Apple App Store 5.1.1(v))
- [ ] **Backend (`DELETE /api/auth/me`):**
  - Authenticated endpoint to delete the current user's account and associated personal/account data:
    - Revoke/delete sessions (`RefreshTokens`), passkey credentials (`PasskeyCredentials`), push tokens (`DevicePushTokens`), submission outcomes (`SubmissionOutcomes`), and the `Users` row (or tombstone/nullify references cleanly so public historical markers remain intact without personal attribution!).
    - Handle edge cases cleanly: guard against deleting the sole remaining admin (or require explicit confirmation), and decide whether pending unapproved submissions/photos are anonymized (`SubmittedByUserId = NULL`) vs deleted.
- [ ] **Mobile Apps (iOS + Android):**
  - Add a **Delete Account** action in **Settings** (signed-in state) with a clear confirmation modal explaining what is deleted (passkey credentials, optional display name, push tokens, Authored submission tracking) vs what remains (approved public markers, anonymized).
  - Clear local auth state, push token registration, and local authored-tracking cache on success.
- [ ] **Web Deletion Page / URL (`lahistoricalmarkers.com`):**
  - Add an explicit `#account-deletion` section (or dedicated `/delete-account/` page) on `lahistoricalmarkers.com` explaining:
    - How to delete your account directly in-app (**Settings → Delete Account**)
    - How to request web/email deletion if the app is already uninstalled (or self-service passkey web deletion if desired!)
    - Exact list of data deleted immediately vs anonymized public historical marker records retained.

---

## Remaining Google Play Console Steps

### 1. Finish Data Safety Form
- **Collects or shares required data?** Yes (encrypted in transit: Yes)
- **Account creation supported:** Other (optional passkey/WebAuthn)
- **Delete account URL:** `https://lahistoricalmarkers.com/privacy-policy/#account-deletion` (or dedicated `/delete-account/` URL)
- **Data types checked** *(all: Collected = Yes, Shared = No, Optional = Yes)*:
  - **Location:** Approximate location & Precise location *(Processed ephemerally: Yes · App functionality)*
  - **Personal info:**
    - Name *(App functionality, Account management)*
    - Email address *(App functionality, Developer communications)*
    - User IDs *(App functionality, Account management)*
  - **Photos and videos:** Photos *(App functionality)*
  - **App activity:** Other user-generated content *(App functionality)*
  - **Device or other IDs:** Device or other IDs *(FCM push token · App functionality)*

### 2. First Manual `.aab` Upload (Internal Testing)
- [ ] Download the latest signed `androidApp-release.aab` (and `mapping.txt`) from GitHub Actions `Build and Deploy Mobile`.
- [ ] **Test and release → Testing → Internal testing → Create new release**.
- [ ] Opt into **Google Play App Signing** ("Let Google manage and protect your app signing key").
- [ ] Upload `androidApp-release.aab` + `mapping.txt`, save, and roll out to Internal testing.
- [ ] Add yourself as an internal tester and verify install on a real Android device.

### 3. Wire Up Google Play App Signing SHA-256 (Required for Passkeys & App Links)
- [ ] In Play Console: **Test and release → Setup → App signing** → copy **App signing key certificate → SHA-256 fingerprint**.
- [ ] Add the SHA-256 fingerprint to Azure backend `PasskeySettings__AndroidSha256Fingerprints` (see `infra/main.bicep:289` and `Web/Features/Auth/WellKnownEndpoints.cs:45`) so `https://api.lahistoricalmarkers.com/.well-known/assetlinks.json` returns the Play signing fingerprint.
- [ ] Add the same SHA-256 fingerprint in **Firebase Console → Project Settings → Android app → Add fingerprint** (for FCM).
- [ ] Verify Android Passkey signup/sign-in and `/invite` App Links on a Play-installed build.

### 4. Main Store Listing & Graphics
- [ ] Short description (≤80 chars) & full description
- [ ] App icon (512×512 PNG)
- [ ] Feature graphic (1024×500 PNG)
- [ ] Phone screenshots (at least 2; ideally 4–6 showing Explore map, Search, Marker Detail, Offline Favorites, Submit)

### 5. Automate GitHub Actions Play Uploads (Optional, After Step 2)
- [ ] Create a Google Cloud / Play Console service account with **Release to testing tracks** (or **Release manager**) permission on `com.austinwebre.lahistoricalmarkers.v2`.
- [ ] Add GitHub `Production` secret `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`.
- [ ] Add GitHub `Production` variable `ENABLE_ANDROID_PLAY_UPLOAD=true` (enables the existing `r0adkll/upload-google-play@v1` step in `.github/workflows/deploy-mobile.yml`).

### 6. Optional — Maps Provider Decision
- [ ] Currently `GOOGLE_MAPS_API_KEY` is unset in GitHub `Production` secrets, so Play builds use **MapLibre** ($0, no API key needed). Decide whether to keep MapLibre or add a SHA-256-restricted `GOOGLE_MAPS_API_KEY` secret to `Production` for Google Maps + Satellite on Android.

### 7. Testing Track & Production Rollout
- [ ] Complete Closed testing if required by Google Play for personal developer accounts, then promote to **Production**.
