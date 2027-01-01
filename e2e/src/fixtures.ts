import { execFileSync } from 'node:child_process';
import { expect } from 'e2e';
import type { Agent, App, Locator, Screen } from 'e2e';
import type { Device } from '@e2e-dev/mobile';
import { TestIds } from './testIds';

/** Downtown Baton Rouge GPS coordinates matching seeded marker #1 (Old State Capitol). */
export const BATON_ROUGE_COORDS = {
  latitude: 30.4474,
  longitude: -91.189,
} as const;

/** Seeded markers inserted by AppHost/sql/init.sql against the local Aspire backend. */
export const SEEDED_MARKERS = {
  oldStateCapitol: {
    id: 1,
    name: 'Old State Capitol',
    type: 0,
    latitude: 30.4474,
    longitude: -91.189,
    descriptionSnippet: 'Built in 1847-1852',
  },
  ussKidd: {
    id: 2,
    name: 'USS Kidd Veterans Museum',
    type: 1,
    latitude: 30.4443,
    longitude: -91.1917,
    descriptionSnippet: 'Fletcher-class destroyer DD-661',
  },
  jacksonSquare: {
    id: 3,
    name: 'Jackson Square',
    type: 0,
    latitude: 29.9574,
    longitude: -90.063,
    descriptionSnippet: 'Historic park in the French Quarter',
  },
  boutteStation: {
    id: 4,
    name: 'Skirmish of Boutte Station',
    type: 0,
    latitude: 29.9008,
    longitude: -90.3887,
    descriptionSnippet: 'Union train with sixty men was ambushed here on September 4, 1862',
  },
  pendingTestMarker: {
    id: 5,
    name: 'Pending Test Marker',
    type: 0,
    latitude: 30.4515,
    longitude: -91.1871,
    descriptionSnippet: 'A pending marker submission awaiting moderator review via deep link.',
  },
} as const;

export const LOCAL_TEST_OTP = 'local-test-otp';

let installedInWorker = false;

/**
 * Installs the configured target build once per worker session so tests always
 * execute against the freshly built iOS .app or Android .apk without redundant
 * reinstalls across test files.
 */
export async function ensureAppInstalled(device: Device): Promise<void> {
  if (installedInWorker) {
    return;
  }
  if (process.env.E2E_SKIP_INSTALL === '1' && (await device.isAppInstalled())) {
    installedInWorker = true;
    return;
  }
  try {
    await device.installApp();
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    if (msg.includes('INSUFFICIENT_STORAGE') && (await device.isAppInstalled())) {
      await device.uninstallApp();
      await device.installApp();
    } else {
      throw err;
    }
  }
  installedInWorker = true;
}

/**
 * Accepts the first-launch Terms & Conditions modal if it is currently presented.
 */
export async function acceptTermsIfVisible(
  screen: Screen,
  timeout = 8_000,
): Promise<boolean> {
  const acceptButton = screen.getByTestId(TestIds.TERMS_ACCEPT_BUTTON);
  try {
    await acceptButton.waitFor({ state: 'visible', timeout });
  } catch {
    return false;
  }
  await acceptButton.tap();
  await expect(acceptButton).toBeHidden({ timeout: 10_000 });
  // Allow UIKit's fullScreenCover dismissal animation (~350ms) to finish accepting touches.
  await new Promise((resolve) => setTimeout(resolve, 600));
  return true;
}

export interface SetupBatonRougeOptions {
  readonly device: Device;
  readonly app: App;
  readonly screen: Screen;
  /** Clear persisted client state (terms acceptance & saved markers) before launching. */
  readonly clearState?: boolean;
  /** Automatically dismiss the Terms & Conditions modal if visible after launch. */
  readonly acceptTerms?: boolean;
}

/**
 * Configures simulated Baton Rouge GPS coordinates, launches (or resets) the app,
 * and optionally accepts the Terms modal so tests start on a clean Explore map.
 */
async function setSimulatedLocation(
  device: Device,
  coords: { latitude: number; longitude: number },
): Promise<void> {
  if (device.unstable_raw.platform === 'ios') {
    execFileSync('xcrun', [
      'simctl',
      'location',
      device.unstable_raw.deviceId,
      'set',
      `${coords.latitude},${coords.longitude}`,
    ]);
    return;
  }
  await device.setLocation(coords);
}

const IOS_BUNDLE_ID = 'com.austinwebre.lahistoricalmarkers';
const ANDROID_PACKAGE_ID = 'com.austinwebre.lahistoricalmarkers.v2';
const ANDROID_MAIN_ACTIVITY = `${ANDROID_PACKAGE_ID}/com.austinwebre.lahistoricalmarkers.android.MainActivity`;

/**
 * Applies dynamic isolated-Aspire API_URL / PHOTOS_URL overrides to the Debug mobile app
 * when running against non-default ports (Option B).
 */
function applyDynamicEndpointOverrides(device: Device): boolean {
  const apiUrl = process.env.API_URL?.trim();
  const photosUrl = process.env.PHOTOS_URL?.trim();
  const hasCustomApi = Boolean(apiUrl && apiUrl !== 'http://localhost:5295');
  const hasCustomPhotos = Boolean(
    photosUrl && photosUrl !== 'http://localhost:10000/devstoreaccount1/marker-photos',
  );
  if (!hasCustomApi && !hasCustomPhotos) {
    return false;
  }

  const deviceId = device.unstable_raw.deviceId;
  if (device.unstable_raw.platform === 'ios') {
    if (apiUrl) {
      execFileSync('xcrun', [
        'simctl',
        'spawn',
        deviceId,
        'defaults',
        'write',
        IOS_BUNDLE_ID,
        'LAHM_API_URL',
        '-string',
        apiUrl,
      ]);
    }
    if (photosUrl) {
      execFileSync('xcrun', [
        'simctl',
        'spawn',
        deviceId,
        'defaults',
        'write',
        IOS_BUNDLE_ID,
        'LAHM_PHOTOS_URL',
        '-string',
        photosUrl,
      ]);
    }
    return false;
  }

  const args = ['-s', deviceId, 'shell', 'am', 'start', '-S', '-n', ANDROID_MAIN_ACTIVITY];
  if (apiUrl) {
    args.push('-e', 'LAHM_API_URL', apiUrl);
  }
  if (photosUrl) {
    args.push('-e', 'LAHM_PHOTOS_URL', photosUrl);
  }
  execFileSync('adb', args);
  return true;
}

export async function setupDeviceInBatonRouge({
  device,
  app,
  screen,
  clearState = false,
  acceptTerms = true,
}: SetupBatonRougeOptions): Promise<void> {
  await ensureAppInstalled(device);
  await setSimulatedLocation(device, BATON_ROUGE_COORDS);

  if (clearState) {
    await app.clearState();
    const relaunchedAndroid = applyDynamicEndpointOverrides(device);
    if (!relaunchedAndroid && device.unstable_raw.platform === 'ios' && (process.env.API_URL || process.env.PHOTOS_URL)) {
      // Terminate & reopen so UserDefaults endpoint overrides are read at AppState.init()
      try {
        execFileSync('xcrun', ['simctl', 'terminate', device.unstable_raw.deviceId, IOS_BUNDLE_ID]);
      } catch {
        // App may already be terminated.
      }
      await app.open();
    }
  } else {
    const relaunchedAndroid = applyDynamicEndpointOverrides(device);
    if (!relaunchedAndroid) {
      await app.open();
    }
  }

  // Dismiss any leftover iOS system confirmation alert (e.g. "Open in LAHM?" from a deep link).
  if (device.unstable_raw.platform === 'ios') {
    try {
      await device.alert('dismiss');
    } catch {
      // No system alert visible.
    }
  }

  // Re-assert simulated GPS after launch so Android emulators and fresh iOS sessions
  // immediately deliver Baton Rouge coordinates to Explore's location listener.
  await setSimulatedLocation(device, BATON_ROUGE_COORDS);

  if (acceptTerms) {
    // Cleared state always shows the modal, but the first launch after an install can take
    // longer than 30s on an Android emulator. Otherwise use a fast 1.5s probe.
    await acceptTermsIfVisible(screen, clearState ? 60_000 : 1_500);
  }
}

/**
 * Waits for the two seeded downtown Baton Rouge markers to appear in the Explore list.
 */
export async function waitForBatonRougeMarkers(
  screen: Screen,
  timeout = 20_000,
): Promise<void> {
  await expect(
    screen.getByTestId(TestIds.markerListItem(SEEDED_MARKERS.oldStateCapitol.id)),
  ).toBeVisible({ timeout });
  await expect(
    screen.getByTestId(TestIds.markerListItem(SEEDED_MARKERS.ussKidd.id)),
  ).toBeVisible({ timeout });
}

/**
 * Best-effort soft-keyboard dismissal that tolerates screens where the keyboard
 * is already hidden or iOS cannot dismiss via gesture.
 */
export async function dismissKeyboardIfVisible(device: Device): Promise<void> {
  if (device.unstable_raw.platform === 'ios') {
    const doneBtn = device.locator('id=keyboard_done_button').first();
    try {
      if (await doneBtn.isVisible()) {
        await doneBtn.tap();
        return;
      }
    } catch {
      // Fall through to generic dismissal if toolbar button isn't present.
    }
  }

  try {
    const shown = await device.isKeyboardShown();
    if (!shown) {
      return;
    }
  } catch {
    // Some providers cannot probe keyboard visibility; fall through to dismiss attempt.
  }

  try {
    await device.dismissKeyboard();
  } catch {
    // Ignore when keyboard is already dismissed or unsupported on the current view.
  }
}

/**
 * Hybrid interaction helper: attempts a fast deterministic tap first and falls
 * back to a bounded agent step if the element cannot be tapped directly.
 */
export async function tapWithAgentFallback(
  locator: Locator,
  agent: Agent | undefined,
  fallbackInstruction: string,
): Promise<void> {
  try {
    await locator.tap({ timeout: 10_000 });
  } catch (err) {
    if (!agent) {
      throw err;
    }
    await agent.act(fallbackInstruction, { maxSteps: 3 });
  }
}
