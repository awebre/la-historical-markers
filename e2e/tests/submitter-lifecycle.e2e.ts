import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import {
  deleteMarkerViaApi,
  devLogin,
  ensureApiHealthy,
  mergeMarkersViaApi,
  resetLocalDatabase,
  submitMarkerViaApi,
} from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Submitter Lifecycle (Merged & Removed Outcomes, View Live Marker)', () => {
  const customDeleteReason = 'Duplicate of an existing marker';
  const removedMarkerTitle = 'E2E Removed Submission';
  const mergedMarkerTitle = 'E2E Merged Submission';

  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);

    // Submitter is local-admin (the account dev-login signs into inside the app)
    const submitter = await devLogin('local-admin', 'Local Dev Admin', 'Admin');
    // Reviewer is a separate moderator so outcomes & notifications aren't self-actions
    const reviewer = await devLogin('local-reviewer', 'Reviewer Mod', 'Moderator');

    const toRemove = await submitMarkerViaApi({
      name: removedMarkerTitle,
      description: 'Will be removed with a custom moderator note.',
      latitude: 30.461,
      longitude: -91.181,
      accessToken: submitter.accessToken,
    });
    await deleteMarkerViaApi(toRemove.id, customDeleteReason, reviewer.accessToken);

    const toMerge = await submitMarkerViaApi({
      name: mergedMarkerTitle,
      description: 'Will be merged into Old State Capitol.',
      latitude: SEEDED_MARKERS.oldStateCapitol.latitude + 0.0002,
      longitude: SEEDED_MARKERS.oldStateCapitol.longitude + 0.0002,
      accessToken: submitter.accessToken,
    });
    await mergeMarkersViaApi(
      SEEDED_MARKERS.oldStateCapitol.id,
      toMerge.id,
      {
        name: SEEDED_MARKERS.oldStateCapitol.name,
        description: SEEDED_MARKERS.oldStateCapitol.descriptionSnippet,
        latitude: SEEDED_MARKERS.oldStateCapitol.latitude,
        longitude: SEEDED_MARKERS.oldStateCapitol.longitude,
        isApproved: true,
      },
      reviewer.accessToken,
    );
  });

  test('My Markers Authored displays Merged & Removed outcomes with moderator note and opens live marker in Explore', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Sign in via local dev seam', async () => {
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
      await expect(screen.getByTestId(TestIds.TAB_MODERATION)).toBeVisible({
        timeout: 15_000,
      });
    });

    await test.step('Open My Markers and verify Merged + Removed outcome cards', async () => {
      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await expect(screen.getByText('SUBMISSION UPDATES', { exact: false })).toBeVisible({
        timeout: 15_000,
      });
      await expect(screen.getByText(removedMarkerTitle, { exact: false }).first()).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByText(customDeleteReason, { exact: false }).first()).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByText(mergedMarkerTitle, { exact: false }).first()).toBeVisible({
        timeout: 10_000,
      });
    });

    await test.step('Tap View live marker on Merged card and confirm Explore opens Old State Capitol', async () => {
      const viewLive = screen.getByText('View live marker').first();
      await expect(viewLive).toBeVisible({ timeout: 10_000 });
      await viewLive.tap();

      await expect(screen.getByTestId(TestIds.VIEW_MARKER_CARD)).toBeVisible({
        timeout: 15_000,
      });
      await expect(
        screen.getByText(SEEDED_MARKERS.oldStateCapitol.name, { exact: false }).first(),
      ).toBeVisible({ timeout: 10_000 });
    });
  });
});
