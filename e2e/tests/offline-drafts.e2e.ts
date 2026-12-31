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

  test('saves from Details and Review, restores cancelled edits and submits a resumed draft', async ({
    app,
    device,
    screen,
  }) => {
    const draftTitle = `E2E Draft Marker ${Date.now()}`;
    const draftDescription = 'Saved while offline in a dead cell zone.';

    await test.step('Save from the header while entering details', async () => {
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

      await expect(screen.getByText('Set Location')).toBeVisible();
      await screen.getByTestId(TestIds.SUBMIT_COORDINATES_TOGGLE).tap();
      await screen.getByTestId(TestIds.MANUAL_LAT_INPUT).fill('30.4515');
      await dismissKeyboardIfVisible(device);
      await screen.getByTestId(TestIds.MANUAL_LNG_INPUT).fill('-91.1871');
      await dismissKeyboardIfVisible(device);
      await screen.getByTestId(TestIds.TUTORIAL_NEXT_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.ADD_IMAGES_BUTTON)).toBeVisible();
      await screen.getByTestId(TestIds.TUTORIAL_NEXT_BUTTON).tap();

      const nameInput = screen.getByTestId(TestIds.MARKER_NAME_INPUT);
      await expect(nameInput).toBeVisible({ timeout: 10_000 });
      await nameInput.fill(draftTitle);
      await dismissKeyboardIfVisible(device);

      const descInput = screen.getByTestId(TestIds.MARKER_DESCRIPTION_INPUT);
      await descInput.fill(draftDescription);
      await dismissKeyboardIfVisible(device);

      await screen.getByTestId(TestIds.SUBMIT_HEADER_SAVE_DRAFT_BUTTON).tap();
      await expect(
        screen.getByText(`Draft saved: ${draftTitle}`, { exact: false }),
      ).toBeVisible({ timeout: 10_000 });
    });

    await test.step('Resume from My Markers and save again from Review', async () => {
      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await screen.getByTestId(TestIds.DRAFT_CARD_RESUME_BUTTON).first().tap();
      await expect(screen.getByText('Review & Submit')).toBeVisible();
      await expect(screen.getByText(draftDescription, { exact: false }).first()).toBeVisible();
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

    await test.step('Resume draft from Set Location banner, verify Keep Editing alert, then Submit', async () => {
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

      const edit = screen.getByTestId(TestIds.SUBMIT_REVIEW_EDIT_LOCATION);
      const toggle = screen.getByTestId(TestIds.SUBMIT_COORDINATES_TOGGLE);
      const lat = screen.getByTestId(TestIds.MANUAL_LAT_INPUT);
      const lng = screen.getByTestId(TestIds.MANUAL_LNG_INPUT);
      async function openCoordinates() {
        await edit.tap();
        await expect(toggle).toBeVisible();
        if (!(await lat.isVisible())) await toggle.tap();
        await expect(lat).toBeVisible();
      }

      await openCoordinates();
      await lat.fill('30.5215');
      await dismissKeyboardIfVisible(device);
      await lng.fill('-91.1211');
      await dismissKeyboardIfVisible(device);
      await expect(lat).toHaveValue('30.5215');
      await expect(lng).toHaveValue('-91.1211');
      await screen.getByTestId(TestIds.SUBMIT_CANCEL_BUTTON).tap();
      await expect(screen.getByText('Review & Submit')).toBeVisible();
      await openCoordinates();
      await expect(lat).toHaveValue('30.4515');
      await expect(lng).toHaveValue('-91.1871');
      await screen.getByText('Done').first().tap();
      await expect(screen.getByText('Review & Submit')).toBeVisible();

      // Verify X prompt shows Save Draft, Discard, and Keep Editing (regression for iOS 26.4 dialog bug)
      await screen.getByTestId(TestIds.SUBMIT_CANCEL_BUTTON).tap();
      const keepEditing = screen.getByText('Keep Editing').first();
      await expect(keepEditing).toBeVisible({ timeout: 8_000 });
      await keepEditing.tap();
      await expect(keepEditing).toBeHidden({ timeout: 8_000 });
      await new Promise((resolve) => setTimeout(resolve, 600));

      // Form should still be open and submittable
      const submitBtn = screen.getByTestId(TestIds.SUBMIT_MARKER_BUTTON);
      await expect(submitBtn).toBeVisible({ timeout: 8_000 });
      await submitBtn.tap();
      await expect(screen.getByText('Get Notified?')).toBeVisible();
      await screen.getByTestId(TestIds.SUBMIT_NOTIFICATIONS_SKIP_BUTTON).tap();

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
