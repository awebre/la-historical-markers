---
name: verify-pipeline
description: Run the 3-track verification pipeline for LA Historical Markers (Track 1 Deterministic Regressions -> Track 2 Diff-Only Exploratory Verification -> Track 3 Graduate New Features & Bug Repros into Regressions). Use before pushing major changes or deploying to Azure / TestFlight / Google Play.
---

# LA Historical Markers — 3-Track Verification Pipeline

This repository uses a 3-track verification workflow backed by **isolated Aspire AppHost instances** (`--isolated`, dynamic ports, `ContainerLifetime.Session` — zero collision with local Aspire dev containers) and **shared Xcode/Gradle caches**.

## Track 1: Deterministic Regressions (Fail Fast)

Build once with shared caches (`~/Library/Caches/lahm-spm`, `~/Library/Caches/lahm-derived-data`) and run all permanent regression suites:

1. **Backend + Native AOT Regressions (~45s):**
   ```bash
   scripts/e2e/run-regressions.sh --aot --backend-only
   ```
   - Publishes `Web` and `QueueWorkers` as `osx-arm64` Native AOT binaries and enforces `0` `DAP*` warnings.
   - Boots an isolated Aspire `AppHost` (ephemeral SQL Server + Azurite + `Migrator` + AOT `Web` + AOT `QueueWorkers` + in-process `MockFcmServer`).
   - Runs `Tests/LAHistoricalMarkers.IntegrationTests` (xUnit) directly against the Native AOT binaries and auto-cleans containers.

2. **Mobile Regressions (iOS & Android):**
   ```bash
   scripts/e2e/build.sh --mobile-only
   scripts/e2e/run-regressions.sh --skip-build --ios
   scripts/e2e/run-regressions.sh --skip-build --android
   ```
   - Enforces `0` Swift app warnings/errors, passes KMP `:shared:desktopTest`, and boots an isolated Aspire `AppHost` (`--isolated --print-endpoints-file`) using DEBUG-only Option B URL overrides (`LAHM_API_URL`, `LAHM_PHOTOS_URL`) + `adb reverse`.
   - Calls `POST /api/dev/reset` between targets so specs start from clean canonical data in `<200ms`.
   - For faster iOS runs when 2 simulators are available, pass `E2E_WORKERS=2`.

**Rule:** If Track 1 fails, fix the regression before running Track 2.

## Track 2: Focused Exploratory Verification (Diff-Only)

Once Track 1 is green, run exploratory verification scoped **strictly to `git diff origin/main..HEAD`**:

- Reuse the **already-built** artifacts from Track 1:
  - AOT binaries in `.e2e-artifacts/aot/{web,workers}/`
  - iOS `.app` in `~/Library/Caches/lahm-derived-data/Build/Products/Debug-iphonesimulator/LAHistoricalMarkers.app`
  - Android `.apk` in `mobile/androidApp/build/outputs/apk/debug/androidApp-debug.apk`
- Do **not** re-run existing specs (`e2e/tests/*.e2e.ts`) or re-verify unchanged backend endpoints.
- Focus 100% of exploratory effort on breaking the new diff:
  - Race conditions, double-taps, cancellation, offline/error states
  - Dark mode, 320 dp narrow widths, 1.5x font scale
  - Back navigation, tab switching, keyboard/scroll/caret behavior
  - Privacy boundaries, authorization checks, Native AOT serialization/Dapper edge cases
  - iOS vs. Android parity
- Never run `az bicep lint` unless `infra/` changed (and always scope `AZURE_CONFIG_DIR` away from `~/.azure`).

## Track 3: Graduate Exploratory Findings to Regressions

After Track 2 passes (or after fixing any High/Medium bugs and re-checking them):

1. **Backend invariants & bug repros** → append permanent `[Fact]` tests to `Tests/LAHistoricalMarkers.IntegrationTests/`.
2. **Mobile happy paths & High/Medium bug repros** → promote into `e2e/tests/` (either in a matching spec or a new feature spec `<feature>.e2e.ts` — no number prefixes; every spec resets the DB via `resetLocalDatabase()` so specs stay order-independent).
3. **Verify only the newly added test/spec** to prove determinism without paying for another full suite run:
   ```bash
   dotnet test Tests/LAHistoricalMarkers.IntegrationTests --filter "<NewTestName>"
   scripts/e2e/run-regressions.sh --skip-build --ios --filter "tests/<feature>.e2e.ts"
   scripts/e2e/run-regressions.sh --skip-build --android --filter "tests/<feature>.e2e.ts"
   ```
4. Commit the graduated tests alongside the feature.
