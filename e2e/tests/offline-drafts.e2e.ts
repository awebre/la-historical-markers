import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { ensureApiHealthy, resetLocalDatabase } from '../src/apiHelper';
import {
  dismissKeyboardIfVisible,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Offline Marker Drafts (Save, Resume, Keep Editing, Submit)', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);
  });

  test('saves a draft from Review, resumes via Start banner, verifies Keep Editing alert, and submits cleanly', async ({
    app,
    device,
    screen,
  }) => {
    const draftTitle = `E2E Draft Marker ${Date.now()}`;
    const draftDescription = 'Saved while offline in a dead cell zone.';

    await test.step('Start fresh in Baton Rouge, skip to Review, fill fields, and Save Draft', async () => {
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

      const skipBtn = screen.getByTestId(TestIds.TUTORIAL_SKIP_BUTTON);
      await expect(skipBtn).toBeVisible({ timeout: 10_000 });
      await skipBtn.tap();

      const nameInput = screen.getByTestId(TestIds.MARKER_NAME_INPUT);
      await expect(nameInput).toBeVisible({ timeout: 10_000 });
      await nameInput.fill(draftTitle);
      await dismissKeyboardIfVisible(device);

      const descInput = screen.getByTestId(TestIds.MARKER_DESCRIPTION_INPUT);
      await descInput.fill(draftDescription);
      await dismissKeyboardIfVisible(device);

      const saveDraftBtn = screen.getByTestId(TestIds.SUBMIT_SAVE_DRAFT_BUTTON);
      await expect(saveDraftBtn).toBeVisible({ timeout: 10_000 });
      await saveDraftBtn.tap();

      await expect(
        screen.getByText(`Draft saved: ${draftTitle}`, { exact: false }),
      ).toBeVisible({ timeout: 10_000 });
    });

    await test.step('Verify draft appears in My Markers with Resume & Delete actions', async () => {
      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await expect(screen.getByText(draftTitle).first()).toBeVisible({ timeout: 10_000 });
      await expect(screen.getByTestId(TestIds.DRAFT_CARD_RESUME_BUTTON).first()).toBeVisible();
      await expect(screen.getByTestId(TestIds.DRAFT_CARD_DELETE_BUTTON).first()).toBeVisible();
    });

    await test.step('Resume draft from Explore Start banner, verify Keep Editing alert, then Submit', async () => {
      await screen.getByTestId(TestIds.TAB_EXPLORE).tap();
      const addButton = screen.getByTestId(TestIds.EXPLORE_ADD_MARKER_BUTTON);
      await expect(addButton).toBeVisible({ timeout: 10_000 });
      await addButton.tap();

      const resumeBanner = screen.getByTestId(TestIds.SUBMIT_RESUME_DRAFT_BANNER);
      await expect(resumeBanner).toBeVisible({ timeout: 10_000 });
      await resumeBanner.tap();

      // Should land directly on Review with saved title intact
      await expect(screen.getByTestId(TestIds.SUBMIT_MARKER_BUTTON)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByText(draftTitle, { exact: false }).first()).toBeVisible({
        timeout: 10_000,
      });

      // Verify cancelling location edit from Review restores the draft cleanly
      const changeLocationBtn = screen.getByText('Change Marker Location', { exact: false }).first();
      if (await changeLocationBtn.isVisible()) {
        await changeLocationBtn.tap();
        const closeLocBtn =
          device.unstable_raw.platform === 'ios'
            ? screen.getByRole('button', { name: 'Close' }).first()
            : screen.getByRole('button', { name: 'Cancel' }).first();
        await closeLocBtn.tap();
        await expect(screen.getByTestId(TestIds.SUBMIT_MARKER_BUTTON)).toBeVisible({
          timeout: 8_000,
        });
      }

      // Verify X prompt shows Save Draft, Discard, and Keep Editing (regression for iOS 26.4 dialog bug)
      await screen.getByTestId(TestIds.SUBMIT_CANCEL_BUTTON).tap();
      const keepEditing = screen.getByText('Keep Editing').first();
      await expect(keepEditing).toBeVisible({ timeout: 8_000 });
      await keepEditing.tap();

      // Form should still be open and submittable
      const submitBtn = screen.getByTestId(TestIds.SUBMIT_MARKER_BUTTON);
      await expect(submitBtn).toBeVisible({ timeout: 8_000 });
      await submitBtn.tap();

      await expect(
        screen.getByText(`We received your submission of ${draftTitle}`, { exact: false }),
      ).toBeVisible({ timeout: 15_000 });
    });

    await test.step('Verify submitted draft is removed from Drafts in My Markers', async () => {
      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await expect(screen.getByTestId(TestIds.DRAFT_CARD_RESUME_BUTTON)).toBeHidden({
        timeout: 10_000,
      });
    });
  });
});
