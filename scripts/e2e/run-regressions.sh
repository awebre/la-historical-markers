#!/usr/bin/env bash
set -euo pipefail

# Track 1 deterministic regression runner backed by isolated Aspire AppHost instances.
# Never collides with your local Aspire dev containers (dynamic ports + ContainerLifetime.Session).
#
# Usage:
#   scripts/e2e/run-regressions.sh [--aot] [--skip-build] [--backend-only] [--ios] [--android] [--mobile] [--filter <spec>]

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
export PATH="$HOME/Library/Android/sdk/platform-tools:$HOME/Library/Android/sdk/emulator:$PATH"
DERIVED_DATA="${LAHM_DERIVED_DATA:-$HOME/Library/Caches/lahm-derived-data}"
AOT_OUT_DIR="${LAHM_AOT_OUT_DIR:-$ROOT_DIR/.e2e-artifacts/aot}"

USE_AOT=0
SKIP_BUILD=0
RUN_BACKEND=1
RUN_IOS=0
RUN_ANDROID=0
SPEC_FILTERS=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --aot) USE_AOT=1 ;;
    --skip-build) SKIP_BUILD=1 ;;
    --backend-only) RUN_IOS=0; RUN_ANDROID=0 ;;
    --ios) RUN_IOS=1; RUN_BACKEND=0 ;;
    --android) RUN_ANDROID=1; RUN_BACKEND=0 ;;
    --mobile) RUN_IOS=1; RUN_ANDROID=1 ;;
    --filter) shift; [[ -n "${1:-}" ]] && SPEC_FILTERS+=("$1") ;;
    *) echo "Unknown argument: $1" >&2; exit 2 ;;
  esac
  shift
done

if [[ "$SKIP_BUILD" == "0" ]]; then
  build_args=()
  [[ "$USE_AOT" == "1" ]] && build_args+=(--aot)
  if [[ "$RUN_IOS" == "0" && "$RUN_ANDROID" == "0" ]]; then
    build_args+=(--backend-only)
  fi
  "$ROOT_DIR/scripts/e2e/build.sh" "${build_args[@]}"
fi

if [[ "$RUN_BACKEND" == "1" ]]; then
  echo "==> Running Track 1 Backend Integration Suite (Aspire isolated$( [[ "$USE_AOT" == "1" ]] && echo ' + Native AOT' || echo '' ))..."
  if [[ "$USE_AOT" == "1" ]]; then
    LAHM_AOT_WEB_BIN="$AOT_OUT_DIR/web/LAHistoricalMarkers.Web" \
    LAHM_AOT_WORKERS_BIN="$AOT_OUT_DIR/workers/LAHistoricalMarkers.QueueWorkers" \
      dotnet test "$ROOT_DIR/Tests/LAHistoricalMarkers.IntegrationTests/LAHistoricalMarkers.IntegrationTests.csproj" --logger "console;verbosity=normal"
  else
    dotnet test "$ROOT_DIR/Tests/LAHistoricalMarkers.IntegrationTests/LAHistoricalMarkers.IntegrationTests.csproj" --logger "console;verbosity=normal"
  fi
fi

if [[ "$RUN_IOS" == "1" || "$RUN_ANDROID" == "1" ]]; then
  ENDPOINTS_FILE="$(mktemp -t lahm-aspire-endpoints.XXXXXX)"
  APPHOST_LOG="$ROOT_DIR/.e2e-artifacts/logs/apphost-mobile.log"
  mkdir -p "$(dirname "$APPHOST_LOG")"

  cleanup_apphost() {
    if [[ -n "${APPHOST_PID:-}" ]] && kill -0 "$APPHOST_PID" 2>/dev/null; then
      echo "==> Stopping isolated Aspire AppHost (PID $APPHOST_PID)..."
      kill -TERM "$APPHOST_PID" 2>/dev/null || true
      for _ in $(seq 1 15); do
        kill -0 "$APPHOST_PID" 2>/dev/null || break
        sleep 1
      done
      if kill -0 "$APPHOST_PID" 2>/dev/null; then
        kill -KILL "$APPHOST_PID" 2>/dev/null || true
      fi
      wait "$APPHOST_PID" 2>/dev/null || true
    fi
    rm -f "$ENDPOINTS_FILE"
  }
  trap cleanup_apphost EXIT

  echo "==> Building & booting isolated Aspire AppHost for mobile E2E..."
  dotnet build "$ROOT_DIR/AppHost/LAHistoricalMarkers.AppHost.csproj" -c Debug >/dev/null
  APPHOST_DLL="$ROOT_DIR/AppHost/bin/Debug/net11.0/LAHistoricalMarkers.AppHost.dll"
  dotnet "$APPHOST_DLL" --isolated --print-endpoints-file "$ENDPOINTS_FILE" >"$APPHOST_LOG" 2>&1 &
  APPHOST_PID=$!

  for _ in $(seq 1 180); do
    if [[ -s "$ENDPOINTS_FILE" ]] && grep -q "READY=1" "$ENDPOINTS_FILE"; then
      break
    fi
    if ! kill -0 "$APPHOST_PID" 2>/dev/null; then
      echo "FAIL: Isolated Aspire AppHost exited prematurely. Log:" >&2
      tail -n 60 "$APPHOST_LOG" >&2 || true
      exit 1
    fi
    sleep 1
  done

  if ! grep -q "READY=1" "$ENDPOINTS_FILE"; then
    echo "FAIL: Timed out waiting for isolated Aspire AppHost endpoints." >&2
    tail -n 60 "$APPHOST_LOG" >&2 || true
    exit 1
  fi

  # shellcheck disable=SC1090
  source "$ENDPOINTS_FILE"
  echo "==> Isolated Aspire ready: API_URL=$API_URL PHOTOS_URL=$PHOTOS_URL"

  API_PORT="$(echo "$API_URL" | sed -E 's|.*:([0-9]+).*|\1|')"
  PHOTOS_PORT="$(echo "$PHOTOS_URL" | sed -E 's|.*:([0-9]+)/.*|\1|')"

  export API_URL
  export PHOTOS_URL
  export IOS_APP_PATH="${IOS_APP_PATH:-$DERIVED_DATA/Build/Products/Debug-iphonesimulator/LAHistoricalMarkers.app}"
  export ANDROID_APK_PATH="${ANDROID_APK_PATH:-$ROOT_DIR/mobile/androidApp/build/outputs/apk/debug/androidApp-debug.apk}"

  if [[ "$RUN_ANDROID" == "1" ]]; then
    if command -v adb >/dev/null 2>&1; then
      for serial in $(adb devices | awk 'NR>1 && $2=="device" {print $1}'); do
        adb -s "$serial" reverse "tcp:${API_PORT}" "tcp:${API_PORT}" || true
        adb -s "$serial" reverse "tcp:${PHOTOS_PORT}" "tcp:${PHOTOS_PORT}" || true
      done
    fi
  fi

  cd "$ROOT_DIR/e2e"
  if [[ "$RUN_IOS" == "1" ]]; then
    echo "==> Resetting isolated DB and running iOS E2E suite..."
    curl -fsS -X POST "${API_URL}/api/dev/reset" >/dev/null || true
    if [[ ${#SPEC_FILTERS[@]} -gt 0 ]]; then
      npx e2e run --target ios "${SPEC_FILTERS[@]}"
    else
      npm run test:ios
    fi
  fi

  if [[ "$RUN_ANDROID" == "1" ]]; then
    echo "==> Resetting isolated DB and running Android E2E suite..."
    curl -fsS -X POST "${API_URL}/api/dev/reset" >/dev/null || true
    if [[ ${#SPEC_FILTERS[@]} -gt 0 ]]; then
      npx e2e run --target android "${SPEC_FILTERS[@]}"
    else
      npm run test:android
    fi
  fi
fi
