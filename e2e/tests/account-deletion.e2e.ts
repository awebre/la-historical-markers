import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import {
  devLogin,
  ensureApiHealthy,
  getMarkerById,
  getMarkerStatus,
  resetLocalDatabase,
  submitMarkerViaApi,
} from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
  waitForBatonRougeMarkers,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Delete My Account', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    expect(await resetLocalDatabase()).toBe(true);
    await ensureAppInstalled(device);
  });

  test('deletes pending submissions and clears Authored while keeping Visited', async ({
    app, device, screen,
  }) => {
    const approved = SEEDED_MARKERS.oldStateCapitol;
    const pendingName = 'E2E Account Deletion Submission';
    const submitter = await devLogin('local-moderator', 'Local Dev Moderator', 'Moderator');
    const pending = await submitMarkerViaApi({
      name: pendingName,
      description: 'Pending submission for the account deletion regression.',
      latitude: 30.461,
      longitude: -91.181,
      accessToken: submitter.accessToken,
    });
    expect((await getMarkerById(pending.id)).isApproved).toBe(false);

    await test.step('Save Old State Capitol as Visited', async () => {
      await setupDeviceInBatonRouge({ device, app, screen, clearState: true, acceptTerms: true });
      await waitForBatonRougeMarkers(screen);
      await screen.getByTestId(TestIds.markerListItem(approved.id)).tap();
      await screen.getByTestId(TestIds.VIEW_MARKER_SAVE_BUTTON).tap();
      await screen.getByTestId(TestIds.SAVED_CATEGORY_VISITED).tap();
      await screen.getByTestId(TestIds.SAVED_DONE_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.SAVED_DONE_BUTTON)).toBeHidden();
      await new Promise((resolve) => setTimeout(resolve, 600));
      await screen.getByTestId(TestIds.VIEW_MARKER_DONE_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_CARD)).toBeHidden();
    });

    const deleteButton = screen.getByTestId(TestIds.SETTINGS_DELETE_ACCOUNT_BUTTON);
    const authored = screen.getByText('Authored').first();
    const pendingRow = screen.getByText(pendingName).first();
    await test.step('Sign in as the moderator and verify Authored synced', async () => {
      await screen.getByTestId(TestIds.TAB_MORE).tap();
      const signOut = screen.getByTestId(TestIds.AUTH_SIGN_OUT_BUTTON);
      if (await signOut.isVisible()) await signOut.tap();
      await screen.getByTestId(TestIds.MORE_ACCOUNT_ROW).tap();
      const login = screen.getByTestId(TestIds.AUTH_DEV_MODERATOR_BUTTON);
      await expect(screen.getByTestId(TestIds.AUTH_DEV_LOGIN_BUTTON)).toBeVisible();
      if (!(await login.isVisible())) await screen.scrollTo('bottom');
      await login.tap();
      await expect(deleteButton).toBeVisible({ timeout: 15_000 });
      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await expect(authored).toBeVisible({ timeout: 15_000 });
      await expect(pendingRow).toBeVisible();
    });

    await test.step('Opt in to deleting one pending marker and confirm sign-out', async () => {
      await screen.getByTestId(TestIds.TAB_MORE).tap();
      await deleteButton.tap();
      const toggle = screen.getByTestId(TestIds.DELETE_ACCOUNT_PENDING_TOGGLE);
      await expect(toggle).toBeVisible({ timeout: 10_000 });
      await expect(screen.getByText('1 pending marker', { exact: false }).first()).toBeVisible();
      await expect(toggle).toBeChecked({ checked: false });
      await toggle.tap();
      await expect(toggle).toBeChecked();
      const confirm = screen.getByTestId(TestIds.DELETE_ACCOUNT_CONFIRM_BUTTON);
      if (!(await confirm.isVisible())) await screen.scrollTo('bottom');
      await confirm.tap();
      await expect(screen.getByTestId(TestIds.MORE_ACCOUNT_ROW)).toBeVisible({ timeout: 15_000 });
      await expect(deleteButton).toBeHidden();
      await new Promise((resolve) => setTimeout(resolve, 600));
    });

    await test.step('Verify local categories and server records after deletion', async () => {
      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await expect(screen.getByText('Visited').first()).toBeVisible({ timeout: 10_000 });
      await expect(screen.getByText(approved.name).first()).toBeVisible();
      await expect(authored).toBeHidden();
      await expect(pendingRow).toBeHidden();
      expect(await getMarkerStatus(pending.id)).toBe(404);
      expect((await getMarkerById(approved.id)).isApproved).toBe(true);
    });
  });
});
