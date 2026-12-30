import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import {
  approveMarkerViaApi,
  devLogin,
  ensureApiHealthy,
  resetLocalDatabase,
  submitMarkerViaApi,
} from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Duplicates Audit, Dismiss/Restore & Merge Markers', () => {
  const duplicateName = 'Old State Capitol';

  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);

    const admin = await devLogin('local-admin', 'Local Dev Admin', 'Admin');
    // Seed an approved near-exact duplicate right next to seeded marker #1 (Old State Capitol)
    const created = await submitMarkerViaApi({
      name: duplicateName,
      description: 'Duplicate entry for Old State Capitol in Baton Rouge.',
      latitude: SEEDED_MARKERS.oldStateCapitol.latitude + 0.0001,
      longitude: SEEDED_MARKERS.oldStateCapitol.longitude + 0.0001,
      type: 0,
      accessToken: admin.accessToken,
    });
    await approveMarkerViaApi(created.id, admin.accessToken);
  });

  test('moderator signs in, dismisses and restores a duplicate pair, then merges them cleanly', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Launch app and sign in via local dev admin seam', async () => {
      await setupDeviceInBatonRouge({
        device,
        app,
        screen,
        clearState: true,
        acceptTerms: true,
      });

      await screen.getByTestId(TestIds.TAB_MORE).tap();
      await screen.scrollTo('bottom');
      const signOutBtn = screen.getByTestId(TestIds.AUTH_SIGN_OUT_BUTTON);
      if (await signOutBtn.isVisible()) {
        await signOutBtn.tap();
        await screen.scrollTo('bottom');
      }

      await screen.getByTestId(TestIds.MORE_ACCOUNT_ROW).tap();
      const devLoginBtn = screen.getByTestId(TestIds.AUTH_DEV_LOGIN_BUTTON);
      await expect(devLoginBtn).toBeVisible({ timeout: 10_000 });
      await devLoginBtn.tap();
      await expect(devLoginBtn).toBeHidden({ timeout: 15_000 });
      await screen.scrollTo('bottom');
      const modDashboardBtn = screen.getByTestId(TestIds.MODERATION_DASHBOARD_BUTTON);
      await expect(modDashboardBtn).toBeVisible({ timeout: 15_000 });
      await modDashboardBtn.tap();
    });

    await test.step('Open Moderate -> Duplicates and dismiss then restore the pair', async () => {
      await expect(screen.getByTestId(TestIds.MODERATION_TAB_PENDING)).toBeVisible({
        timeout: 10_000,
      });

      const dupTab = screen.getByTestId(TestIds.MODERATION_TAB_DUPLICATES);
      if (!(await dupTab.isVisible())) {
        // On iOS, tapping a tab centers it via ScrollViewReader, bringing trailing tabs into view.
        await screen.getByTestId(TestIds.MODERATION_TAB_FEEDBACK).tap();
        await new Promise((resolve) => setTimeout(resolve, 400));
      }
      if (!(await dupTab.isVisible())) {
        const passkeys = screen.getByTestId(TestIds.MODERATION_TAB_PASSKEYS);
        if (await passkeys.isVisible()) {
          await passkeys.tap();
          await new Promise((resolve) => setTimeout(resolve, 400));
        }
      }
      if (!(await dupTab.isVisible())) {
        // On Android, horizontalScroll Row doesn't auto-center on tap — swipe the strip left.
        await screen.getByTestId(TestIds.MODERATION_TAB_FEEDBACK).swipe({
          direction: 'left',
        });
        await new Promise((resolve) => setTimeout(resolve, 800));
      }
      if (!(await dupTab.isVisible())) {
        const invites = screen.getByTestId(TestIds.MODERATION_TAB_INVITES);
        if (await invites.isVisible()) {
          await invites.swipe({ direction: 'left' });
          await new Promise((resolve) => setTimeout(resolve, 800));
        }
      }
      await expect(dupTab).toBeVisible({ timeout: 10_000 });
      await dupTab.tap();

      const notDupBtn = screen.getByTestId(TestIds.DUPLICATE_NOT_DUPLICATES_BUTTON).first();
      await expect(notDupBtn).toBeVisible({ timeout: 15_000 });
      await notDupBtn.tap();

      // Dismissed pair disappears from active list; Show dismissed pairs toggle reveals Restore
      const showDismissedSwitch =
        device.unstable_raw.platform === 'ios'
          ? screen.getByRole('switch', { name: 'Show dismissed pairs' }).getByRole('switch')
          : screen.getByRole('switch').first();
      await expect(showDismissedSwitch).toBeVisible({ timeout: 10_000 });
      await showDismissedSwitch.tap();

      const restoreBtn = screen.getByText('Restore').first();
      await expect(restoreBtn).toBeVisible({ timeout: 15_000 });
      await restoreBtn.tap();
    });

    await test.step('Open Merge screen and complete a merge', async () => {
      const mergeBtn = screen.getByTestId(TestIds.DUPLICATE_MERGE_BUTTON).first();
      await expect(mergeBtn).toBeVisible({ timeout: 15_000 });
      await mergeBtn.tap();

      const submitMerge = screen.getByTestId(TestIds.MERGE_MARKERS_SUBMIT_BUTTON);
      await expect(submitMerge).toBeVisible({ timeout: 10_000 });
      await submitMerge.tap();

      // Confirm merge alert (iOS: "Merge & Delete #...", Android: "Yes")
      const confirmBtn =
        device.unstable_raw.platform === 'ios'
          ? screen.getByText('Merge & Delete', { exact: false }).first()
          : screen.getByText('Yes').first();
      await expect(confirmBtn).toBeVisible({ timeout: 10_000 });
      await confirmBtn.tap();

      // Returns to Duplicates tab cleanly after merge
      await expect(screen.getByTestId(TestIds.MODERATION_TAB_DUPLICATES)).toBeVisible({
        timeout: 15_000,
      });
    });
  });
});
