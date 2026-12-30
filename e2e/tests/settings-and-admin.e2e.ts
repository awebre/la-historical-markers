import { afterEach, beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { ensureApiHealthy, getMarkerById, resetLocalDatabase } from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  dismissKeyboardIfVisible,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Settings, Feedback & Admin Deep Link', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);
  });

  afterEach(async ({ device }) => {
    if (device.unstable_raw.platform === 'ios') {
      try {
        await device.alert('dismiss');
      } catch {
        // No leftover system alert.
      }
    }
  });

  test('Settings tab displays account, feedback, and links above the fold and submits feedback via modal sheet', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Open app and switch to Settings tab', async () => {
      await setupDeviceInBatonRouge({ device, app, screen, clearState: false });
      await screen.getByTestId(TestIds.TAB_MORE).tap();
    });

    await test.step('Verify Account, Send Feedback, and external links are visible without scrolling', async () => {
      await expect(screen.getByTestId(TestIds.SETTINGS_FEEDBACK_ROW)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByTestId(TestIds.LINK_WEBSITE)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByText('Our Website').first()).toBeVisible();
      await expect(screen.getByTestId(TestIds.LINK_GITHUB)).toBeVisible();
      await expect(screen.getByText('Source Code on GitHub').first()).toBeVisible();
      await expect(screen.getByTestId(TestIds.LINK_PRIVACY)).toBeVisible();
      await expect(screen.getByText('Privacy Policy').first()).toBeVisible();
    });

    await test.step('Open Feedback sheet, submit feedback, and verify toast notification', async () => {
      await screen.getByTestId(TestIds.SETTINGS_FEEDBACK_ROW).tap();

      const emailInput = screen.getByTestId(TestIds.FEEDBACK_EMAIL_INPUT);
      const feedbackInput = screen.getByTestId(TestIds.FEEDBACK_TEXT_INPUT);
      await expect(emailInput).toBeVisible({ timeout: 10_000 });
      await emailInput.fill('e2e@lahistoricalmarkers.com');
      await dismissKeyboardIfVisible(device);

      await feedbackInput.fill(
        'Cross-platform e2e parity test feedback submission.',
      );
      await dismissKeyboardIfVisible(device);

      const submitButton = screen.getByTestId(TestIds.FEEDBACK_SUBMIT_BUTTON);
      await expect(submitButton).toBeVisible({ timeout: 10_000 });
      await submitButton.tap();

      await expect(screen.getByText('Thanks for your feedback!').first()).toBeVisible({
        timeout: 15_000,
      });
    });
  });

  test('Admin deep link with invalid OTP displays 401 unauthorized alert', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Verify seeded pending marker #5 exists on Aspire backend', async () => {
      const pending = await getMarkerById(SEEDED_MARKERS.pendingTestMarker.id);
      expect(pending.name).toBe(SEEDED_MARKERS.pendingTestMarker.name);
      expect(pending.isApproved).toBe(false);
    });

    await test.step('Open deep link lahm://admin/marker/5?otp=invalid-otp', async () => {
      await setupDeviceInBatonRouge({ device, app, screen, clearState: false });
      await device.openLink('lahm://admin/marker/5?otp=invalid-otp');

      // iOS Simulator shows a system "Open in LAHM?" confirmation alert for custom URL schemes.
      if (device.unstable_raw.platform === 'ios') {
        try {
          await device.alert('accept');
        } catch {
          // Alert not shown (already trusted).
        }
      }

      await expect(screen.getByTestId(TestIds.ADMIN_SUBMIT_BUTTON)).toBeVisible({
        timeout: 15_000,
      });
      await screen.scrollTo('bottom');
      const nameInput = screen.getByTestId(TestIds.MARKER_NAME_INPUT);
      await expect(nameInput).toHaveValue(
        SEEDED_MARKERS.pendingTestMarker.name,
        { timeout: 15_000 },
      );
    });

    await test.step('Submit with invalid OTP and verify 401 unauthorized alert', async () => {
      await screen.getByTestId(TestIds.ADMIN_SUBMIT_BUTTON).tap();

      await screen.scrollTo('top');
      const errorAlert = screen.getByTestId(TestIds.ADMIN_ERROR_ALERT);
      await expect(errorAlert).toBeVisible({
        timeout: 15_000,
      });
      await expect(
        screen
          .getByText(
            'The supplied OTP was invalid. You are not authorized to make changes.',
            { exact: false },
          )
          .first(),
      ).toBeVisible({ timeout: 10_000 });
    });
  });
});
