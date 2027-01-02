import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import {
  addPhotosToMarkerViaApi,
  ensureApiHealthy,
  getMarkerById,
  resetLocalDatabase,
  submitMarkerViaApi,
  uploadTinyPhotoViaApi,
} from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Marker Photo Contributions, Unified Pending Queue & Consolidated Admin Warnings', () => {
  let approvePhotoGuid = '';
  let rejectPhotoGuid = '';
  const noPhotoDupName = 'Old State Capitol';

  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);

    // 1. Seed two pending community photos: one on marker #1 (to approve) and one on marker #2 (to reject)
    approvePhotoGuid = await uploadTinyPhotoViaApi();
    const res1 = await addPhotosToMarkerViaApi(SEEDED_MARKERS.oldStateCapitol.id, [
      approvePhotoGuid,
    ]);
    expect(res1.approvedImmediately).toBe(false);

    rejectPhotoGuid = await uploadTinyPhotoViaApi();
    const res2 = await addPhotosToMarkerViaApi(SEEDED_MARKERS.ussKidd.id, [
      rejectPhotoGuid,
    ]);
    expect(res2.approvedImmediately).toBe(false);

    // 2. Seed a pending marker with NO photo right next to Old State Capitol to trigger both warnings
    await submitMarkerViaApi({
      name: noPhotoDupName,
      description: 'Nearby submission without a photo for warning consolidation check.',
      latitude: SEEDED_MARKERS.oldStateCapitol.latitude + 0.0001,
      longitude: SEEDED_MARKERS.oldStateCapitol.longitude + 0.0001,
      type: 0,
    });
  });

  test('shows Add Photo on marker detail, unifies pending photos & markers with filter pills, and consolidates Admin warnings', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Verify Add Photo button on marker detail card in Explore', async () => {
      await setupDeviceInBatonRouge({
        device,
        app,
        screen,
        clearState: true,
        acceptTerms: true,
      });

      const markerItem = screen.getByTestId(
        TestIds.markerListItem(SEEDED_MARKERS.oldStateCapitol.id),
      );
      await expect(markerItem).toBeVisible({ timeout: 15_000 });
      await markerItem.tap();

      await expect(screen.getByTestId(TestIds.VIEW_MARKER_CARD)).toBeVisible({
        timeout: 10_000,
      });
      const detailAddPhoto = screen.getByTestId(TestIds.VIEW_MARKER_ADD_PHOTO_BUTTON);
      if (!(await detailAddPhoto.isVisible())) {
        // The photo can push the button below the fold of the card.
        await screen.swipe({ from: { x: 200, y: 690 }, to: { x: 200, y: 540 }, duration: 400 });
      }
      await expect(detailAddPhoto).toBeVisible({ timeout: 10_000 });
      await screen.getByTestId(TestIds.VIEW_MARKER_DONE_BUTTON).tap();
    });

    await test.step('Sign in as local admin and open Moderate -> Pending unified queue', async () => {
      await screen.getByTestId(TestIds.TAB_MORE).tap();
      const signOutBtn = screen.getByTestId(TestIds.AUTH_SIGN_OUT_BUTTON);
      if (await signOutBtn.isVisible()) {
        await signOutBtn.tap();
      }
      await screen.getByTestId(TestIds.MORE_ACCOUNT_ROW).tap();
      const devLoginBtn = screen.getByTestId(TestIds.AUTH_DEV_LOGIN_BUTTON);
      await expect(devLoginBtn).toBeVisible({ timeout: 10_000 });
      await devLoginBtn.tap();
      await expect(devLoginBtn).toBeHidden({ timeout: 15_000 });

      const modDashboardBtn = screen.getByTestId(TestIds.MODERATION_DASHBOARD_BUTTON);
      await expect(modDashboardBtn).toBeVisible({ timeout: 15_000 });
      await modDashboardBtn.tap();

      await expect(screen.getByTestId(TestIds.PENDING_FILTER_ALL)).toBeVisible({
        timeout: 15_000,
      });
      await expect(screen.getByTestId(TestIds.PENDING_FILTER_MARKERS)).toBeVisible();
      await expect(screen.getByTestId(TestIds.PENDING_FILTER_PHOTOS)).toBeVisible();
    });

    await test.step('Filter to Photos, reject anonymous photo & approve community photo, and verify backend state', async () => {
      await screen.getByTestId(TestIds.PENDING_FILTER_PHOTOS).tap();

      // Reject the newest pending photo (USS Kidd, anonymous -> confirm alert, no reason input)
      const rejectBtn = screen.getByTestId(TestIds.PENDING_PHOTO_REJECT_BUTTON).first();
      await expect(rejectBtn).toBeVisible({ timeout: 10_000 });
      await rejectBtn.tap();

      const confirmReject =
        device.unstable_raw.platform === 'ios'
          ? screen.getByText('Reject').last()
          : screen.getByText('Yes').first();
      await expect(confirmReject).toBeVisible({ timeout: 8_000 });
      await confirmReject.tap();

      // Approve the remaining pending photo (Old State Capitol)
      const approveBtn = screen.getByTestId(TestIds.PENDING_PHOTO_APPROVE_BUTTON).first();
      await expect(approveBtn).toBeVisible({ timeout: 10_000 });
      await approveBtn.tap();

      // Wait for photo approval to persist on marker #1 and confirm rejected photo is NOT on marker #2
      let foundLive = false;
      for (let i = 0; i < 20; i++) {
        const updated = await getMarkerById(SEEDED_MARKERS.oldStateCapitol.id);
        if (
          updated.photos.some(
            (p) => p.fileGuid.toLowerCase() === approvePhotoGuid.toLowerCase(),
          )
        ) {
          foundLive = true;
          break;
        }
        await new Promise((r) => setTimeout(r, 300));
      }
      expect(foundLive).toBe(true);

      const ussKidd = await getMarkerById(SEEDED_MARKERS.ussKidd.id);
      expect(
        ussKidd.photos.some(
          (p) => p.fileGuid.toLowerCase() === rejectPhotoGuid.toLowerCase(),
        ),
      ).toBe(false);
    });

    await test.step('Filter to Markers, open pending marker, and verify consolidated Warnings card & Add Photo', async () => {
      await screen.getByTestId(TestIds.PENDING_FILTER_MARKERS).tap();
      const dupMarkerRow = screen
        .getByText('Nearby submission without a photo', { exact: false })
        .first();
      await expect(dupMarkerRow).toBeVisible({ timeout: 10_000 });
      await dupMarkerRow.tap();

      await expect(screen.getByTestId(TestIds.ADMIN_SUBMIT_BUTTON)).toBeVisible({
        timeout: 15_000,
      });

      const warningsCard = screen.getByTestId(TestIds.ADMIN_WARNINGS_CARD);
      if (!(await warningsCard.isVisible())) {
        await screen.swipe({ direction: 'up' });
      }
      await expect(warningsCard).toBeVisible({ timeout: 15_000 });
      await expect(screen.getByText('No photo attached', { exact: false }).first()).toBeVisible({
        timeout: 10_000,
      });
      await expect(
        screen.getByText('Verify plaque location', { exact: false }),
      ).toBeHidden();
      const addPhotoBtn = screen.getByTestId(TestIds.ADMIN_ADD_PHOTO_BUTTON);
      if (!(await addPhotoBtn.isVisible())) {
        await screen.swipe({ from: { x: 200, y: 760 }, to: { x: 200, y: 260 } });
      }
      await expect(addPhotoBtn).toBeVisible({
        timeout: 10_000,
      });
    });
  });
});
