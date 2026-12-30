import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { ensureApiHealthy, resetLocalDatabase } from '../src/apiHelper';
import {
  dismissKeyboardIfVisible,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Auth & Moderation Dashboard (Passkey + Policies)', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);
  });

  test('signs in via local dev admin seam, inspects pending markers, invites, and device link code, then signs out', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Launch app and open More tab -> Account & Moderation', async () => {
      await setupDeviceInBatonRouge({
        device,
        app,
        screen,
        clearState: true,
        acceptTerms: true,
      });

      await screen.getByTestId(TestIds.TAB_MORE).tap();
      await screen.scrollTo('bottom');

      // iOS Keychain persists across app.clearState; if already signed in, sign out first so we exercise full sign-in.
      const signOutBtn = screen.getByTestId(TestIds.AUTH_SIGN_OUT_BUTTON);
      if (await signOutBtn.isVisible()) {
        await signOutBtn.tap();
        await screen.scrollTo('bottom');
      }

      const accountRow = screen.getByTestId(TestIds.MORE_ACCOUNT_ROW);
      await expect(accountRow).toBeVisible({ timeout: 10_000 });
      await accountRow.tap();
    });

    await test.step('Verify Passkey UI options and sign in via local dev admin seam', async () => {
      await expect(screen.getByTestId(TestIds.AUTH_SIGN_IN_PASSKEY_BUTTON)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByTestId(TestIds.AUTH_HAVE_INVITE_BUTTON)).toBeVisible();

      const devLoginBtn = screen.getByTestId(TestIds.AUTH_DEV_LOGIN_BUTTON);
      await expect(devLoginBtn).toBeVisible({ timeout: 10_000 });
      await devLoginBtn.tap();

      await screen.scrollTo('bottom');
      await expect(screen.getByTestId(TestIds.TAB_MODERATION)).toBeVisible({
        timeout: 15_000,
      });
      const modDashboardBtn = screen.getByTestId(TestIds.MODERATION_DASHBOARD_BUTTON);
      await expect(modDashboardBtn).toBeVisible({ timeout: 15_000 });
      await modDashboardBtn.tap();
    });

    await test.step('Verify Pending Markers tab loads pending submissions', async () => {
      await expect(screen.getByTestId(TestIds.MODERATION_TAB_PENDING)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByText('photo', { exact: false }).first()).toBeVisible({
        timeout: 15_000,
      });
    });

    await test.step('Create an email invite on Invites tab and verify it appears', async () => {
      await screen.getByTestId(TestIds.MODERATION_TAB_FEEDBACK).swipe({ direction: 'left' });
      // Allow horizontal tab strip momentum scroll to settle on Android before tapping.
      await new Promise((resolve) => setTimeout(resolve, 1_000));
      const invitesTab = screen.getByTestId(TestIds.MODERATION_TAB_INVITES);
      await expect(invitesTab).toBeVisible({ timeout: 10_000 });
      await invitesTab.tap();

      const emailInput = screen.getByTestId(TestIds.MODERATION_INVITE_EMAIL_INPUT);
      await expect(emailInput).toBeVisible({ timeout: 10_000 });
      const testEmail = `e2e-mod-${Date.now()}@lahistoricalmarkers.com`;
      await emailInput.fill(testEmail);
      await dismissKeyboardIfVisible(device);

      await screen.getByTestId(TestIds.MODERATION_INVITE_SEND_BUTTON).tap();
      await expect(screen.getByText(testEmail, { exact: false }).first()).toBeVisible({
        timeout: 15_000,
      });
    });

    await test.step('Generate a 15-minute device link code on Passkeys tab', async () => {
      const passkeysTab = screen.getByTestId(TestIds.MODERATION_TAB_PASSKEYS);
      if (!(await passkeysTab.isVisible())) {
        await screen.getByTestId(TestIds.MODERATION_TAB_FEEDBACK).swipe({
          direction: 'left',
          momentum: 'fast',
        });
      }
      if (!(await passkeysTab.isVisible())) {
        await screen.getByTestId(TestIds.MODERATION_TAB_INVITES).swipe({
          direction: 'left',
          momentum: 'fast',
        });
      }
      await expect(passkeysTab).toBeVisible({ timeout: 10_000 });
      await passkeysTab.tap();

      const deviceLinkBtn = screen.getByTestId(TestIds.MODERATION_DEVICE_LINK_BUTTON);
      await expect(deviceLinkBtn).toBeVisible({ timeout: 10_000 });
      await deviceLinkBtn.tap();

      await expect(screen.getByText('LAHM-', { exact: false }).first()).toBeVisible({
        timeout: 15_000,
      });

      // Dismiss Android's device-link modal dialog if open before navigating back
      const doneBtn = screen.getByText('Done').first();
      if (await doneBtn.isVisible()) {
        await doneBtn.tap();
      }
    });

    await test.step('Return to More tab and sign out cleanly', async () => {
      await screen.getByTestId(TestIds.TAB_MORE).tap();
      await screen.scrollTo('bottom');
      const signOutBtn = screen.getByTestId(TestIds.AUTH_SIGN_OUT_BUTTON);
      await expect(signOutBtn).toBeVisible({ timeout: 10_000 });
      await signOutBtn.tap();
      await expect(screen.getByTestId(TestIds.MORE_ACCOUNT_ROW)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByTestId(TestIds.TAB_MODERATION)).toBeHidden();
    });
  });
});
