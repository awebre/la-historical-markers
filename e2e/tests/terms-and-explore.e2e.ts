import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { ensureApiHealthy, getMarkerById, resetLocalDatabase } from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
  waitForBatonRougeMarkers,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Terms Gate & Explore Nearby Markers', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);
  });

  test('fresh launch shows Terms modal and Accept dismisses it', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Reset app state and launch with Baton Rouge GPS', async () => {
      await setupDeviceInBatonRouge({
        device,
        app,
        screen,
        clearState: true,
        acceptTerms: false,
      });
    });

    await test.step('Verify Terms & Conditions modal is displayed', async () => {
      await expect(
        screen.getByText('Read and Accept the Terms and Conditions to Continue'),
      ).toBeVisible({ timeout: 15_000 });
      await expect(screen.getByTestId(TestIds.TERMS_READ_BUTTON)).toBeVisible();
      await expect(screen.getByTestId(TestIds.TERMS_ACCEPT_BUTTON)).toBeVisible();
    });

    await test.step('Accept Terms and confirm Explore screen appears', async () => {
      await screen.getByTestId(TestIds.TERMS_ACCEPT_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.TERMS_ACCEPT_BUTTON)).toBeHidden({
        timeout: 10_000,
      });
      await expect(screen.getByText('Nearby Historical Markers')).toBeVisible({
        timeout: 15_000,
      });
    });
  });

  test('Baton Rouge GPS loads seeded markers and filter popover enforces at least one active filter', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Verify seeded Baton Rouge markers exist on Aspire backend', async () => {
      const capitol = await getMarkerById(SEEDED_MARKERS.oldStateCapitol.id);
      const kidd = await getMarkerById(SEEDED_MARKERS.ussKidd.id);
      expect(capitol.name).toBe(SEEDED_MARKERS.oldStateCapitol.name);
      expect(capitol.type).toBe(0);
      expect(kidd.name).toBe(SEEDED_MARKERS.ussKidd.name);
      expect(kidd.type).toBe(1);
    });

    await test.step('Open Explore at Baton Rouge coordinates and verify nearby list', async () => {
      await setupDeviceInBatonRouge({ device, app, screen, clearState: false });
      await waitForBatonRougeMarkers(screen);
      await expect(screen.getByText(SEEDED_MARKERS.oldStateCapitol.name).first()).toBeVisible();
      await expect(screen.getByText(SEEDED_MARKERS.ussKidd.name).first()).toBeVisible();
      await expect(screen.getByTestId(TestIds.EXPLORE_RESULTS_BADGE)).toBeVisible();
    });

    await test.step('Toggle LA Historical Marker filter off leaving only USS Kidd Veterans Museum', async () => {
      await screen.getByTestId(TestIds.EXPLORE_FILTER_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.EXPLORE_FILTER_POPOVER)).toBeVisible();
      await expect(screen.getByText('Filter Signs by Type')).toBeVisible();
      await expect(screen.getByTestId(TestIds.EXPLORE_FILTER_OFFICIAL)).toBeVisible();
      await expect(screen.getByTestId(TestIds.EXPLORE_FILTER_OTHER)).toBeVisible();

      await screen.getByTestId(TestIds.EXPLORE_FILTER_OFFICIAL).tap();

      await expect(
        screen.getByTestId(TestIds.markerListItem(SEEDED_MARKERS.oldStateCapitol.id)),
      ).toBeHidden({ timeout: 15_000 });
      await expect(
        screen.getByTestId(TestIds.markerListItem(SEEDED_MARKERS.ussKidd.id)),
      ).toBeVisible({ timeout: 10_000 });
    });

    await test.step('Verify last remaining filter (Other) cannot be toggled off', async () => {
      await screen.getByTestId(TestIds.EXPLORE_FILTER_OTHER).tap();

      // USS Kidd must remain visible because at least one filter must stay active.
      await expect(
        screen.getByTestId(TestIds.markerListItem(SEEDED_MARKERS.ussKidd.id)),
      ).toBeVisible({ timeout: 10_000 });
      await expect(screen.getByText('No Markers Found')).toBeHidden();
    });

    await test.step('Re-enable LA Historical Marker filter and close popover', async () => {
      await screen.getByTestId(TestIds.EXPLORE_FILTER_OFFICIAL).tap();
      await screen.getByTestId(TestIds.EXPLORE_FILTER_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.EXPLORE_FILTER_POPOVER)).toBeHidden();
      await waitForBatonRougeMarkers(screen);
    });
  });
});
