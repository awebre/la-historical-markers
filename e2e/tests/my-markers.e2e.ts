import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { ensureApiHealthy, resetLocalDatabase } from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  dismissKeyboardIfVisible,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
  waitForBatonRougeMarkers,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('My Markers Save, Stats & Delete Flow', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);
  });

  test('saves Old State Capitol with Visited and custom Road Trip category, verifies stats, then deletes back to empty state', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Start fresh in Baton Rouge and open Old State Capitol detail card', async () => {
      await setupDeviceInBatonRouge({
        device,
        app,
        screen,
        clearState: true,
        acceptTerms: true,
      });
      await waitForBatonRougeMarkers(screen);

      await screen
        .getByTestId(TestIds.markerListItem(SEEDED_MARKERS.oldStateCapitol.id))
        .tap();
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_CARD)).toBeVisible({
        timeout: 10_000,
      });
    });

    await test.step('Save marker with Visited and custom "Road Trip" category', async () => {
      await screen.getByTestId(TestIds.VIEW_MARKER_SAVE_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.SAVED_CATEGORY_VISITED)).toBeVisible({
        timeout: 10_000,
      });

      await screen.getByTestId(TestIds.SAVED_CATEGORY_VISITED).tap();
      await screen.getByTestId(TestIds.SAVED_CATEGORY_CUSTOM).tap();

      const customInput = screen.getByTestId(TestIds.SAVED_CUSTOM_INPUT);
      await expect(customInput).toBeVisible({ timeout: 10_000 });
      await customInput.fill('Road Trip');
      await dismissKeyboardIfVisible(device);

      await screen.getByTestId(TestIds.SAVED_DONE_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.SAVED_DONE_BUTTON)).toBeHidden({
        timeout: 10_000,
      });
      await new Promise((resolve) => setTimeout(resolve, 600));
    });

    await test.step('Switch to My Markers tab and verify Visited & Road Trip stat cards with count 1', async () => {
      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await expect(screen.getByTestId(TestIds.MY_MARKERS_MAP)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByTestId(TestIds.MY_MARKERS_EMPTY)).toBeHidden();

      await expect(screen.getByText('Visited').first()).toBeVisible({ timeout: 10_000 });
      await expect(screen.getByText('Road Trip').first()).toBeVisible({ timeout: 10_000 });
      await expect(screen.getByText('1').first()).toBeVisible({ timeout: 10_000 });
    });

    await test.step('Reopen saved marker, delete it, and verify My Markers empty state', async () => {
      await screen.getByTestId(TestIds.TAB_EXPLORE).tap();

      const saveOrViewSaved = screen.getByTestId(TestIds.VIEW_MARKER_SAVE_BUTTON);
      if (!(await saveOrViewSaved.isVisible())) {
        await screen
          .getByTestId(TestIds.markerListItem(SEEDED_MARKERS.oldStateCapitol.id))
          .tap();
      }
      await expect(saveOrViewSaved).toBeVisible({ timeout: 10_000 });
      await saveOrViewSaved.tap();

      const deleteButton = screen.getByTestId(TestIds.SAVED_DELETE_BUTTON);
      await expect(deleteButton).toBeVisible({ timeout: 10_000 });
      await deleteButton.tap();
      await expect(deleteButton).toBeHidden({ timeout: 10_000 });
      await new Promise((resolve) => setTimeout(resolve, 600));

      await screen.getByTestId(TestIds.TAB_MY_MARKERS).tap();
      await expect(screen.getByTestId(TestIds.MY_MARKERS_EMPTY)).toBeVisible({
        timeout: 10_000,
      });
      await expect(screen.getByText('Nothing to see here yet...')).toBeVisible();
    });
  });
});
