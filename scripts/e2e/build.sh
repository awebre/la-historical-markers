#!/usr/bin/env bash
set -euo pipefail

# Parallel, cache-friendly builder for Track 1/Track 2 verification.
# Reuses shared Xcode SwiftPM & DerivedData caches across git worktrees so Firebase/gRPC
# are not re-cloned/recompiled on every verification run.
#
# Usage:
#   scripts/e2e/build.sh [--aot] [--backend-only] [--mobile-only] [--ios-only] [--android-only]

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SPM_CACHE="${LAHM_SPM_CACHE:-$HOME/Library/Caches/lahm-spm}"
DERIVED_DATA="${LAHM_DERIVED_DATA:-$HOME/Library/Caches/lahm-derived-data}"
AOT_OUT_DIR="${LAHM_AOT_OUT_DIR:-$ROOT_DIR/.e2e-artifacts/aot}"
LOG_DIR="${LAHM_BUILD_LOG_DIR:-$ROOT_DIR/.e2e-artifacts/logs}"

BUILD_BACKEND=1
BUILD_AOT=0
BUILD_ANDROID=1
BUILD_IOS=1

for arg in "$@"; do
  case "$arg" in
    --aot) BUILD_AOT=1 ;;
    --backend-only) BUILD_ANDROID=0; BUILD_IOS=0 ;;
    --mobile-only) BUILD_BACKEND=0 ;;
    --ios-only) BUILD_BACKEND=0; BUILD_ANDROID=0 ;;
    --android-only) BUILD_BACKEND=0; BUILD_IOS=0 ;;
    *) echo "Unknown argument: $arg" >&2; exit 2 ;;
  esac
done

mkdir -p "$SPM_CACHE" "$DERIVED_DATA" "$LOG_DIR"

pids=()
names=()

run_bg() {
  local name="$1"
  shift
  echo "==> Starting: $name"
  "$@" >"$LOG_DIR/${name}.log" 2>&1 &
  pids+=($!)
  names+=("$name")
}

if [[ "$BUILD_BACKEND" == "1" ]]; then
  if [[ "$BUILD_AOT" == "1" ]]; then
    mkdir -p "$AOT_OUT_DIR/web" "$AOT_OUT_DIR/workers"
    run_bg "backend-aot" bash -c "
      set -euo pipefail
      dotnet build '$ROOT_DIR/Migrator/LAHistoricalMarkers.Migrator.csproj' -c Release
      dotnet publish '$ROOT_DIR/Web/LAHistoricalMarkers.Web.csproj' -c Release -r osx-arm64 -p:PublishAot=true -o '$AOT_OUT_DIR/web'
      dotnet publish '$ROOT_DIR/QueueWorkers/LAHistoricalMarkers.QueueWorkers.csproj' -c Release -r osx-arm64 -p:PublishAot=true -o '$AOT_OUT_DIR/workers'
    "
  else
    run_bg "backend-build" bash -c "
      set -euo pipefail
      dotnet build '$ROOT_DIR/Migrator/LAHistoricalMarkers.Migrator.csproj' -c Release
      dotnet build '$ROOT_DIR/Web/LAHistoricalMarkers.Web.csproj' -c Release
      dotnet build '$ROOT_DIR/QueueWorkers/LAHistoricalMarkers.QueueWorkers.csproj' -c Release
    "
  fi
fi

if [[ "$BUILD_ANDROID" == "1" ]]; then
  run_bg "android-kmp" bash -c "
    set -euo pipefail
    cd '$ROOT_DIR/mobile'
    ./gradlew :shared:desktopTest :androidApp:assembleDebug --no-daemon
  "
fi

# Note: iOS xcodebuild invokes Gradle for :shared, so when building both Android & iOS we wait for Android Gradle first
# to avoid Gradle cache lock contention, while backend builds in parallel the entire time.
failed=0
for i in "${!pids[@]}"; do
  if ! wait "${pids[$i]}"; then
    echo "FAIL: ${names[$i]} (log: $LOG_DIR/${names[$i]}.log)" >&2
    tail -n 60 "$LOG_DIR/${names[$i]}.log" >&2 || true
    failed=1
  else
    echo "PASS: ${names[$i]}"
  fi
done

if [[ "$failed" != "0" ]]; then
  exit 1
fi

# Check 0 DAP* warnings in backend log
if [[ "$BUILD_BACKEND" == "1" ]]; then
  blog="$LOG_DIR/$( [[ "$BUILD_AOT" == "1" ]] && echo backend-aot || echo backend-build ).log"
  if grep -E "warning DAP[0-9]+" "$blog" >/dev/null 2>&1; then
    echo "FAIL: Dapper.AOT warnings found in backend build:" >&2
    grep -E "warning DAP[0-9]+" "$blog" >&2
    exit 1
  fi
fi

if [[ "$BUILD_IOS" == "1" ]]; then
  echo "==> Starting: ios-debug (cached SPM: $SPM_CACHE, DerivedData: $DERIVED_DATA)"
  if ! xcodebuild \
    -project "$ROOT_DIR/mobile/iosApp/LAHistoricalMarkers.xcodeproj" \
    -scheme LAHistoricalMarkers \
    -destination 'generic/platform=iOS Simulator' \
    -derivedDataPath "$DERIVED_DATA" \
    -clonedSourcePackagesDirPath "$SPM_CACHE" \
    ARCHS=arm64 ONLY_ACTIVE_ARCH=YES \
    -configuration Debug \
    CODE_SIGNING_ALLOWED=NO \
    build >"$LOG_DIR/ios-debug.log" 2>&1; then
    echo "FAIL: ios-debug (log: $LOG_DIR/ios-debug.log)" >&2
    tail -n 80 "$LOG_DIR/ios-debug.log" >&2 || true
    exit 1
  fi

  if grep -E "\.swift:[0-9]+:[0-9]+: (warning|error):" "$LOG_DIR/ios-debug.log" >/dev/null 2>&1; then
    echo "FAIL: Swift warnings/errors found in ios-debug:" >&2
    grep -E "\.swift:[0-9]+:[0-9]+: (warning|error):" "$LOG_DIR/ios-debug.log" >&2
    exit 1
  fi
  echo "PASS: ios-debug (0 Swift warnings/errors)"
  echo "IOS_APP_PATH=$DERIVED_DATA/Build/Products/Debug-iphonesimulator/LAHistoricalMarkers.app"
fi

if [[ "$BUILD_AOT" == "1" ]]; then
  echo "LAHM_AOT_WEB_BIN=$AOT_OUT_DIR/web/LAHistoricalMarkers.Web"
  echo "LAHM_AOT_WORKERS_BIN=$AOT_OUT_DIR/workers/LAHistoricalMarkers.QueueWorkers"
fi
