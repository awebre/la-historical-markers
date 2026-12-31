import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { ensureApiHealthy, resetLocalDatabase } from '../src/apiHelper';
import {
  dismissKeyboardIfVisible,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Submit Marker', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);
  });

  test('reviews edits, remembers notification opt-out and saves submitted markers', async ({
    app,
    device,
    screen,
  }) => {
    const markerName = `E2E Baton Rouge Marker ${Date.now()}`;
    const markerDescription =
      'Historical marker submitted by the cross-platform e2e parity test suite.';

    await test.step('Start signed out in Baton Rouge', async () => {
      await setupDeviceInBatonRouge({
        device,
        app,
        screen,
        clearState: true,
        acceptTerms: true,
      });
    });

    const byId = (id: string) => screen.getByTestId(id);
    const next = byId(TestIds.TUTORIAL_NEXT_BUTTON);
    const submit = byId(TestIds.SUBMIT_MARKER_BUTTON);
    const prompt = screen.getByText('Get Notified?');
    const skip = byId(TestIds.SUBMIT_NOTIFICATIONS_SKIP_BUTTON);

    await test.step('Close untouched location without a draft prompt', async () => {
      await byId(TestIds.EXPLORE_ADD_MARKER_BUTTON).tap();
      await expect(screen.getByText('Set Location')).toBeVisible();
      await expect(byId(TestIds.SUBMIT_HEADER_SAVE_DRAFT_BUTTON)).toBeHidden();
      await byId(TestIds.SUBMIT_CANCEL_BUTTON).tap();
      await expect(screen.getByText('Set Location')).toBeHidden();
      await expect(screen.getByText('Keep Editing')).toBeHidden();
      if (device.unstable_raw.platform === 'ios') {
        await new Promise((resolve) => setTimeout(resolve, 600));
      }
    });

    async function prepareMarker(name: string, latitude: string) {
      const add = byId(TestIds.EXPLORE_ADD_MARKER_BUTTON);
      await expect(add).toBeVisible({ timeout: 15_000 });
      await add.tap();
      await expect(screen.getByText('Set Location')).toBeVisible();
      await expect(byId(TestIds.SUBMIT_USE_MY_LOCATION_BUTTON)).toBeVisible();
      const lat = byId(TestIds.MANUAL_LAT_INPUT);
      const lng = byId(TestIds.MANUAL_LNG_INPUT);
      await expect(lat).toBeHidden();
      await expect(lng).toBeHidden();
      await byId(TestIds.SUBMIT_COORDINATES_TOGGLE).tap();
      await expect(lat).toBeVisible();
      await expect(lng).toBeVisible();
      await expect(screen.getByText(/Paste lat, lng/i)).toBeHidden();
      if (name === markerName) {
        await lat.fill('95');
        await dismissKeyboardIfVisible(device);
        await expect(lat).toHaveValue('95');
        await expect(screen.getByText(/enter a valid latitude|enter valid coordinates|enter latitude/i)).toBeVisible();
        await expect(next).toBeDisabled();
        await expect(byId(TestIds.SUBMIT_HEADER_SAVE_DRAFT_BUTTON)).toBeDisabled();
      }
      await lat.fill(latitude);
      await dismissKeyboardIfVisible(device);
      await lng.fill('-91.1871');
      await dismissKeyboardIfVisible(device);
      await next.tap();

      await expect(screen.getByText('Add Photos').first()).toBeVisible();
      await expect(byId(TestIds.ADD_IMAGES_BUTTON)).toBeVisible();
      await expect(screen.getByText(/tap Skip or Next/i).first()).toBeVisible();
      await expect(screen.getByText(/safely take one/i).first()).toBeVisible();
      await next.tap();

      await expect(screen.getByText('Marker Details')).toBeVisible();
      await byId(TestIds.MARKER_NAME_INPUT).fill(name);
      await dismissKeyboardIfVisible(device);
      await byId(TestIds.MARKER_DESCRIPTION_INPUT).fill(markerDescription);
      await dismissKeyboardIfVisible(device);
      await next.tap();
      await expect(screen.getByText('Review & Submit')).toBeVisible();
      await expect(submit).toBeVisible();
    }

    async function expectReceipt(name: string) {
      await expect(
        screen.getByText(`We received your submission of ${name}`, { exact: false }),
      ).toBeVisible({ timeout: 15_000 });
    }

    await test.step('Set coordinates, skip optional photos and enter details', async () => {
      await prepareMarker(markerName, '30.4515');
    });

    await test.step('Each Review card opens its step and Done returns to Review', async () => {
      for (const [id, title] of [
        [TestIds.SUBMIT_REVIEW_EDIT_LOCATION, 'Set Location'],
        [TestIds.SUBMIT_REVIEW_EDIT_PHOTOS, 'Add Photos'],
        [TestIds.SUBMIT_REVIEW_EDIT_DETAILS, 'Marker Details'],
      ] as const) {
        await expect(byId(id)).toBeVisible();
        await byId(id).tap();
        await expect(screen.getByText(title).first()).toBeVisible();
        await screen.getByText('Done').first().tap();
        await expect(screen.getByText('Review & Submit')).toBeVisible();
        await expect(submit).toBeVisible();
      }
    });

    await test.step('Decline account tracking and suppress future prompts', async () => {
      await submit.tap();
      await expect(prompt).toBeVisible();
      await expect(screen.getByText(/account/i).first()).toBeVisible();
      await expect(screen.getByText(/passkey/i).first()).toBeHidden();
      await expect(byId(TestIds.SUBMIT_NOTIFICATIONS_ENABLE_BUTTON)).toBeVisible();
      await byId(TestIds.SUBMIT_NOTIFICATIONS_DONT_ASK_TOGGLE).tap();
      await expect(screen.getByText('Submit without tracking')).toBeVisible();
      await skip.tap();
      await expectReceipt(markerName);
    });

    await test.step('Second submission succeeds without notification prompt', async () => {
      const secondName = `${markerName} Second`;
      await prepareMarker(secondName, '30.4615');
      await submit.tap();
      await expectReceipt(secondName);
      await expect(prompt).toBeHidden();
      await expect(skip).toBeHidden();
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
