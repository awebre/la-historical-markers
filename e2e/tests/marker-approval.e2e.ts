import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import {
  devLogin,
  ensureApiHealthy,
  getMarkerById,
  getMarkerStatus,
  reportMarkerViaApi,
  resetLocalDatabase,
  submitMarkerViaApi,
} from '../src/apiHelper';
import { SEEDED_MARKERS, ensureAppInstalled, setupDeviceInBatonRouge } from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Marker approval', () => {
  const name = 'E2E Approval Landing';
  let markerId = 0;

  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    if (!(await resetLocalDatabase())) throw new Error('Local database reset required');
    await ensureAppInstalled(device);
    const near = SEEDED_MARKERS.pendingTestMarker;
    const created = await submitMarkerViaApi({
      name,
      description: 'Landing on the riverfront.',
      latitude: near.latitude + 0.0002,
      longitude: near.longitude,
    });
    markerId = created.id;
  });

  test('save a pending marker, approve it, then move it back to pending', async ({ app, device, screen }) => {
    const ios = device.unstable_raw.platform === 'ios';
    const byId = (id: string) => screen.getByTestId(id);
    const wait = { timeout: 15_000 };
    const settle = async () => {
      if (ios) await new Promise((resolve) => setTimeout(resolve, 600));
    };
    const tapAtBottom = async (id: string) => {
      await expect(byId(TestIds.ADMIN_SUBMIT_BUTTON)).toBeVisible(wait);
      await screen.scrollTo('bottom');
      await byId(id).tap();
    };

    await test.step('Sign in and save a pending marker without approving it', async () => {
      await setupDeviceInBatonRouge({ app, device, screen, clearState: true, acceptTerms: true });
      await byId(TestIds.TAB_MORE).tap();
      const signOut = byId(TestIds.AUTH_SIGN_OUT_BUTTON);
      if (await signOut.isVisible()) await signOut.tap();
      await byId(TestIds.MORE_ACCOUNT_ROW).tap();
      const login = byId(TestIds.AUTH_DEV_LOGIN_BUTTON);
      await expect(login).toBeVisible(wait);
      await login.tap();
      await expect(login).toBeHidden(wait);
      await settle();
      await byId(TestIds.TAB_MODERATION).tap();
      await byId(TestIds.MODERATION_TAB_PENDING).tap();
      await screen.getByText(name, { exact: true }).last().tap();
      await expect(screen.getByText('PENDING REVIEW', { exact: true }).first()).toBeVisible(wait);
      await tapAtBottom(TestIds.ADMIN_SAVE_PENDING_BUTTON);
      await expect(byId(TestIds.ADMIN_SUBMIT_BUTTON)).toBeHidden(wait);
      await settle();
      expect(await getMarkerStatus(markerId)).toBe(404);
    });

    await test.step('Approve the marker from the top bar', async () => {
      await screen.getByText(name, { exact: true }).last().tap();
      await expect(screen.getByText('Approve', { exact: true }).first()).toBeVisible(wait);
      await byId(TestIds.ADMIN_SUBMIT_BUTTON).tap();
      await expect(byId(TestIds.ADMIN_SUBMIT_BUTTON)).toBeHidden(wait);
      await settle();
      expect((await getMarkerById(markerId)).isApproved).toBe(true);
    });

    await test.step('Open the live marker from a report and move it back to pending', async () => {
      await reportMarkerViaApi(markerId, 'E2E approval report');
      await byId(TestIds.MODERATION_TAB_REPORTS).tap();
      await screen.getByText(ios ? 'View Marker' : 'Edit Marker', { exact: true }).first().tap();
      await expect(screen.getByText('LIVE ON THE MAP', { exact: true }).first()).toBeVisible(wait);
      await tapAtBottom(TestIds.ADMIN_MOVE_TO_PENDING_BUTTON);
      await screen.getByText(ios ? 'Move to Pending' : 'Yes', { exact: true }).last().tap();
      await expect(byId(TestIds.ADMIN_SUBMIT_BUTTON)).toBeHidden(wait);
      await settle();
      expect(await getMarkerStatus(markerId)).toBe(404);
      await byId(TestIds.MODERATION_TAB_PENDING).tap();
      await expect(screen.getByText(name, { exact: true }).last()).toBeVisible(wait);
    });
  });
});
