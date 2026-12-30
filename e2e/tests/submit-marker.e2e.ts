import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { ensureApiHealthy, resetLocalDatabase } from '../src/apiHelper';
import {
  dismissKeyboardIfVisible,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
  tapWithAgentFallback,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Submit Marker Tutorial & Live Submission', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);
  });

  test('walks through submission tutorial with manual coordinates, submits marker, verifies toast and My Markers auto-save', async ({
    agent,
    app,
    device,
    screen,
  }) => {
    const markerName = `E2E Baton Rouge Marker ${Date.now()}`;
    const markerDescription =
      'Historical marker submitted by the cross-platform e2e parity test suite.';

    await test.step('Start fresh in Baton Rouge and tap Add a Marker', async () => {
      await setupDeviceInBatonRouge({
        device,
        app,
        screen,
        clearState: true,
        acceptTerms: true,
      });
      const addButton = screen.getByTestId(TestIds.EXPLORE_ADD_MARKER_BUTTON);
      await expect(addButton).toBeVisible({ timeout: 15_000 });
      await addButton.tap();
    });

    await test.step('Switch tutorial to manual location and set coordinates', async () => {
      const locationSwitch = screen.getByTestId(TestIds.LOCATION_ENTRY_SWITCH);
      await expect(locationSwitch).toBeVisible({ timeout: 10_000 });
      await expect(screen.getByTestId(TestIds.TUTORIAL_SKIP_BUTTON)).toBeVisible();

      // Toggle off "I would like to use my location" so the manual-location step opens.
      await tapWithAgentFallback(
        locationSwitch,
        agent,
        'Toggle the "I would like to use my location" switch off',
      );
      await screen.getByTestId(TestIds.TUTORIAL_NEXT_BUTTON).tap();

      const latInput = screen.getByTestId(TestIds.MANUAL_LAT_INPUT);
      const lngInput = screen.getByTestId(TestIds.MANUAL_LNG_INPUT);
      await expect(latInput).toBeVisible({ timeout: 10_000 });
      await expect(lngInput).toBeVisible();

      await latInput.fill('30.4515');
      await dismissKeyboardIfVisible(device);
      await lngInput.fill('-91.1871');
      await dismissKeyboardIfVisible(device);

      await screen.getByTestId(TestIds.TUTORIAL_NEXT_BUTTON).tap();
    });

    await test.step('Advance past photo step and enter marker Name & Description', async () => {
      await expect(screen.getByTestId(TestIds.ADD_IMAGES_BUTTON)).toBeVisible({
        timeout: 10_000,
      });
      await screen.getByTestId(TestIds.TUTORIAL_NEXT_BUTTON).tap();

      const nameInput = screen.getByTestId(TestIds.MARKER_NAME_INPUT);
      const descriptionInput = screen.getByTestId(TestIds.MARKER_DESCRIPTION_INPUT);
      await expect(nameInput).toBeVisible({ timeout: 10_000 });
      await expect(descriptionInput).toBeVisible();

      await nameInput.fill(markerName);
      await dismissKeyboardIfVisible(device);
      await descriptionInput.fill(markerDescription);
      await dismissKeyboardIfVisible(device);

      await screen.getByTestId(TestIds.TUTORIAL_NEXT_BUTTON).tap();
    });

    await test.step('Submit marker on review card and verify confirmation toast', async () => {
      const submitButton = screen.getByTestId(TestIds.SUBMIT_MARKER_BUTTON);
      await expect(submitButton).toBeVisible({ timeout: 10_000 });
      await submitButton.tap();

      await expect(
        screen.getByText(`We received your submission of ${markerName}`, {
          exact: false,
        }),
      ).toBeVisible({ timeout: 15_000 });
    });

    await test.step('Verify submitted marker is automatically saved on My Markers tab', async () => {
      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await expect(screen.getByTestId(TestIds.MY_MARKERS_MAP)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByTestId(TestIds.MY_MARKERS_EMPTY)).toBeHidden();
      await expect(screen.getByText('Authored').first()).toBeVisible({ timeout: 10_000 });
      await expect(screen.getByText('Visited').first()).toBeVisible({ timeout: 10_000 });
    });
  });
});
