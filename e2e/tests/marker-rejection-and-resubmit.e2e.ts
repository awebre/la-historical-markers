import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { devLogin, ensureApiHealthy, resetLocalDatabase, submitMarkerViaApi } from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  dismissKeyboardIfVisible,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Marker rejection and resubmission', () => {
  const nearby = SEEDED_MARKERS.pendingTestMarker;
  const original = 'E2E River Landing';
  const revised = 'E2E Historic Ferry Landing';
  const reason = 'Duplicate of an existing marker';

  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    if (!(await resetLocalDatabase())) throw new Error('Local database reset required');
    await ensureAppInstalled(device);
    // The app's dev login uses local-admin, who can also review pending markers.
    const owner = await devLogin();
    await submitMarkerViaApi({
      name: original,
      description: 'Landing on the riverfront.',
      latitude: nearby.latitude + 0.0002,
      longitude: nearby.longitude,
      accessToken: owner.accessToken,
    });
  });

  test('reject, warn nearby, revise as author, then reject again and permanently delete', async ({
    app,
    device,
    screen,
  }) => {
    const ios = device.unstable_raw.platform === 'ios';
    const byId = (id: string) => screen.getByTestId(id);
    const title = (name: string) => screen.getByText(name, { exact: true }).last();
    const pending = byId(TestIds.MODERATION_TAB_PENDING);
    const rejected = byId(TestIds.MODERATION_TAB_REJECTED);
    const wait = { timeout: 15_000 };
    // Both delete steps use the plain confirmation, without a note for the submitter.
    const confirmDelete = ios
      ? { title: 'Delete Marker?', yes: 'Delete', no: 'Cancel' }
      : { title: 'Confirm', yes: 'Yes', no: 'No' };

    async function settleDismissal() {
      if (ios) await new Promise((resolve) => setTimeout(resolve, 600));
    }

    async function openPendingAction(action: 'reject' | 'delete') {
      const row = byId(TestIds.MODERATION_PENDING_MARKER_ROW).first();
      const box = (await row.boundingBox())!;
      const y = box.y + box.height / 2;
      const right = box.x + box.width;
      if (!ios) {
        // `swipe({ direction })` names the scroll direction, opposite to the finger.
        const near = { x: box.x + box.width * 0.15, y };
        const far = { x: box.x + box.width * 0.85, y };
        const [from, to] = action === 'reject' ? [far, near] : [near, far];
        await screen.swipe({ from, to, duration: 300 });
        return;
      }
      // A short, slow drag reveals both buttons without a full swipe.
      await screen.swipe({ from: { x: right - 30, y }, to: { x: right - 190, y }, duration: 600 });
      await byId(
        action === 'reject'
          ? TestIds.MODERATION_REJECT_BUTTON
          : TestIds.MODERATION_DELETE_PERMANENTLY_BUTTON,
      )
        .first()
        .tap();
    }

    async function rejectNewest(name: string) {
      // The API sorts newest first, ahead of the seeded pending marker.
      await expect(title(name)).toBeVisible(wait);
      const dialog = screen.getByText('Reject Marker?');
      await openPendingAction('reject');
      await expect(dialog).toBeVisible();
      await screen.getByText(reason).first().tap();
      await screen.getByText('Reject', { exact: true }).last().tap();
      await expect(dialog).toBeHidden(wait);
      await settleDismissal();
      await expect(title(nearby.name)).toBeVisible(wait);
      await expect(screen.getByText('All (1)')).toBeVisible(wait);
      await rejected.tap();
      await expect(title(name)).toBeVisible(wait);
      await expect(screen.getByText(reason, { exact: false }).first()).toBeVisible(wait);
    }

    await test.step('Sign in and move the submission from Pending to Rejected', async () => {
      await setupDeviceInBatonRouge({ app, device, screen, clearState: true, acceptTerms: true });
      await byId(TestIds.TAB_MORE).tap();
      const signOut = byId(TestIds.AUTH_SIGN_OUT_BUTTON);
      if (await signOut.isVisible()) await signOut.tap();
      await byId(TestIds.MORE_ACCOUNT_ROW).tap();
      const login = byId(TestIds.AUTH_DEV_LOGIN_BUTTON);
      await expect(login).toBeVisible(wait);
      await login.tap();
      await expect(login).toBeHidden(wait);
      await settleDismissal();
      await byId(TestIds.TAB_MODERATION).tap();
      await pending.tap();
      await rejectNewest(original);
    });

    await test.step('Show prior rejection on a nearby pending marker', async () => {
      await pending.tap();
      await title(nearby.name).tap();
      const warning = byId(TestIds.ADMIN_PRIOR_REJECTIONS_WARNING);
      await expect(byId(TestIds.ADMIN_SUBMIT_BUTTON)).toBeVisible(wait);
      if (!(await warning.isVisible())) await screen.swipe({ direction: 'up' });
      await expect(warning).toBeVisible(wait);
      await (ios ? screen.getByText('Back') : screen.getByLabel('Back')).first().tap();
      await expect(pending).toBeVisible(wait);
      await settleDismissal();
    });

    await test.step('Read the reason in Authored and resubmit corrected details', async () => {
      await byId(TestIds.TAB_MY_MARKERS).tap();
      await screen.getByText('Authored').first().tap();
      const edit = byId(TestIds.MY_MARKERS_EDIT_RESUBMIT_BUTTON);
      await expect(edit).toBeVisible(wait);
      await expect(title(original)).toBeVisible();
      await expect(title(reason)).toBeVisible();
      if (!ios) {
        // The tab bar covers the button until the sheet is pulled up.
        const box = (await title(original).boundingBox())!;
        const x = box.x + box.width / 2;
        await screen.swipe({ from: { x, y: box.y }, to: { x, y: box.y * 0.4 }, duration: 400 });
      }
      await edit.tap();
      await expect(screen.getByText('Fix & Resubmit')).toBeVisible();
      const details = byId(TestIds.SUBMIT_REVIEW_EDIT_DETAILS);
      if (!(await details.isVisible())) await screen.scrollTo('bottom');
      await details.tap();
      const nameInput = byId(TestIds.MARKER_NAME_INPUT);
      await expect(nameInput).toBeVisible(wait);
      await settleDismissal();
      await nameInput.tap();
      await settleDismissal();
      await nameInput.fill(revised);
      await dismissKeyboardIfVisible(device);
      await screen.getByText('Done').first().tap();
      const submit = byId(TestIds.SUBMIT_RESUBMIT_BUTTON);
      await expect(submit).toBeEnabled();
      await submit.tap();
      await expect(submit).toBeHidden(wait);
      await settleDismissal();
      await byId(TestIds.TAB_MODERATION).tap();
      await pending.tap();
      await expect(title(revised)).toBeVisible(wait);
      await expect(screen.getByText(/resubmitted/i).first()).toBeVisible(wait);
    });

    await test.step('Reject again and permanently delete from the rejected marker editor', async () => {
      await rejectNewest(revised);
      await title(revised).tap();
      await expect(byId(TestIds.ADMIN_SUBMIT_BUTTON)).toBeVisible(wait);
      await screen.scrollTo('bottom');
      await byId(TestIds.MODERATION_DELETE_PERMANENTLY_BUTTON).last().tap();
      const dialog = screen.getByText(confirmDelete.title, { exact: true });
      await expect(dialog).toBeVisible();
      await screen.getByText(confirmDelete.yes, { exact: true }).last().tap();
      await expect(dialog).toBeHidden(wait);
      await settleDismissal();
      await expect(rejected).toBeVisible(wait);
      await rejected.tap();
      await expect(screen.getByText('No rejected markers')).toBeVisible(wait);
      await expect(screen.getByText(reason, { exact: false }).first()).toBeHidden(wait);
    });

    await test.step('Swipe to delete a pending marker, cancel, then confirm', async () => {
      await pending.tap();
      await expect(title(nearby.name)).toBeVisible(wait);
      async function openDelete() {
        await openPendingAction('delete');
        await expect(screen.getByText(confirmDelete.no, { exact: true }).last()).toBeVisible(wait);
      }

      await openDelete();
      await screen.getByText(confirmDelete.no, { exact: true }).last().tap();
      await settleDismissal();
      await expect(title(nearby.name)).toBeVisible(wait);

      await openDelete();
      await screen.getByText(confirmDelete.yes, { exact: true }).last().tap();
      await settleDismissal();
      await expect(byId(TestIds.MODERATION_PENDING_MARKER_ROW)).toBeHidden(wait);
      await rejected.tap();
      await expect(screen.getByText('No rejected markers')).toBeVisible(wait);
    });
  });
});
