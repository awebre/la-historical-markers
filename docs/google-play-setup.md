# Google Play Setup & Launch Checklist

Tracking the setup of **LA Historical Markers** (`com.austinwebre.lahistoricalmarkers.v2`) on Google Play Console, plus the remaining pre-launch items (including automated account deletion).

## Current Status

- **Current step:** **10/11 Play Console setup items complete** (Data safety saved with live `https://api.lahistoricalmarkers.com/delete-account` URL; store listing assets & copy drafted). Next: upload the first signed `.aab` (`android-release-2.0-56`) manually to **Internal testing** and grab Play's **App Signing SHA-256**.
- **Package Name:** `com.austinwebre.lahistoricalmarkers.v2`
- **Privacy Policy URL:** `https://lahistoricalmarkers.com/privacy-policy/`
- **Latest Signed `.aab` Artifact:** `android-release-2.0-56` from [run #52826563151](https://github.com/awebre/la-historical-markers/actions/runs/52826563151) (downloaded locally to `.e2e-artifacts/play-upload/android-release-2.0-56/`)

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
- [x] **Data safety:** Completed with live Delete Account URL (`https://api.lahistoricalmarkers.com/delete-account`)
- [x] **Main store listing assets & copy:** Generated (`store-assets/google-play/`, `store-assets/store-copy.md`) and uploaded as draft in Play Console *(confirm remaining 1/11 checklist item on Store Listing / tags)*

---

## Blocker to Build Before Finishing Data Safety

### Automated "Delete My Account" Feature (Google Play + Apple App Store 5.1.1(v))
- [x] **Backend (`GET /api/auth/me/deletion-summary`, `DELETE /api/auth/me`, `GET /delete-account`):**
  - Authenticated deletion summary + transactional deletion removing sessions, passkeys, push tokens, submission outcomes, auth challenges, and redeemed moderator invites (`013_InviteRedeemedByUserId.sql`), while anonymizing approved markers/photos (`SubmittedByUserId = NULL`).
  - Optional `deletePendingSubmissions=true|false` flag to delete pending markers/photos and unreferenced blobs, plus sole-active-admin `409` guard with `sp_getapplock`.
  - Self-service WebAuthn page at `https://api.lahistoricalmarkers.com/delete-account`.
- [x] **Mobile Apps (iOS + Android):**
  - Added **Delete Account** button + confirmation sheet/dialog in **Settings** with pending counts, optional pending deletion toggle, sole-admin warning, and full local cleanup (preserving `Visited` & `For Later`).
- [x] **Web Deletion Policy (`lahistoricalmarkers.com`):**
  - Added `#account-deletion` section to `https://lahistoricalmarkers.com/privacy-policy/` linking to `https://api.lahistoricalmarkers.com/delete-account` *(deploy API first, then push site so the link is live)*.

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
- [x] Short description (≤80 chars) & full description (`store-assets/store-copy.md`)
- [x] App icon (512×512 PNG — `store-assets/google-play/app-icon-512.png`)
- [x] Feature graphic (1024×500 PNG — `store-assets/google-play/feature-graphic-1024x500.png`)
- [x] Phone screenshots (`store-assets/google-play/01-explore.png` – `05-contribute.png`)
- [ ] Confirm tags (`Travel guide`, `Maps & navigation`) and mark the final 11/11 Dashboard store listing item complete

### 5. Automate GitHub Actions Play Uploads (Optional, After Step 2)
- [ ] Create a Google Cloud / Play Console service account with **Release to testing tracks** (or **Release manager**) permission on `com.austinwebre.lahistoricalmarkers.v2`.
- [ ] Add GitHub `Production` secret `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`.
- [ ] Add GitHub `Production` variable `ENABLE_ANDROID_PLAY_UPLOAD=true` (enables the existing `r0adkll/upload-google-play@v1` step in `.github/workflows/deploy-mobile.yml`).

### 6. Optional — Maps Provider Decision
- [ ] Currently `GOOGLE_MAPS_API_KEY` is unset in GitHub `Production` secrets, so Play builds use **MapLibre** ($0, no API key needed). Decide whether to keep MapLibre or add a SHA-256-restricted `GOOGLE_MAPS_API_KEY` secret to `Production` for Google Maps + Satellite on Android.

### 7. Testing Track & Production Rollout
- [ ] Complete Closed testing if required by Google Play for personal developer accounts, then promote to **Production**.
