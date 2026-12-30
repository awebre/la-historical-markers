import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect } from 'e2e';
import { ensureApiHealthy, resetLocalDatabase, searchMarkers } from '../src/apiHelper';
import {
  SEEDED_MARKERS,
  dismissKeyboardIfVisible,
  ensureAppInstalled,
  setupDeviceInBatonRouge,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Search, Marker Detail & Report Flow', () => {
  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    await resetLocalDatabase();
    await ensureAppInstalled(device);
  });

  test('searches Boutte, views marker detail card, and submits a report to Aspire API', async ({
    app,
    device,
    screen,
  }) => {
    await test.step('Verify Aspire search API returns Skirmish of Boutte Station', async () => {
      const results = await searchMarkers('Boutte');
      expect(
        results.some(
          (m) =>
            m.id === SEEDED_MARKERS.boutteStation.id &&
            m.name === SEEDED_MARKERS.boutteStation.name,
        ),
      ).toBe(true);
    });

    await test.step('Launch Explore in Baton Rouge and open marker search', async () => {
      await setupDeviceInBatonRouge({ device, app, screen, clearState: false });
      await expect(screen.getByTestId(TestIds.EXPLORE_SEARCH_BAR)).toBeVisible({
        timeout: 15_000,
      });
      await screen.getByTestId(TestIds.EXPLORE_SEARCH_BAR).tap();
      await expect(screen.getByTestId(TestIds.EXPLORE_SEARCH_INPUT)).toBeVisible({
        timeout: 10_000,
      });
    });

    await test.step('Search for "Boutte" and select "Skirmish of Boutte Station"', async () => {
      await screen.getByTestId(TestIds.EXPLORE_SEARCH_INPUT).fill('Boutte');
      const boutteRow = screen.getByTestId(
        TestIds.markerListItem(SEEDED_MARKERS.boutteStation.id),
      );
      await expect(boutteRow).toBeVisible({ timeout: 15_000 });
      await boutteRow.tap();
    });

    await test.step('Verify marker detail card shows description and action buttons', async () => {
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_CARD)).toBeVisible({
        timeout: 15_000,
      });
      await expect(
        screen.getByText(SEEDED_MARKERS.boutteStation.name).first(),
      ).toBeVisible();
      await expect(
        screen.getByText(SEEDED_MARKERS.boutteStation.descriptionSnippet, {
          exact: false,
        }),
      ).toBeVisible();
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_GO_BUTTON)).toBeVisible();
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_REPORT_BUTTON)).toBeVisible();
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_SAVE_BUTTON)).toBeVisible();
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_DONE_BUTTON)).toBeVisible();
    });

    await test.step('Open Report modal, submit a report to Aspire API, and verify clean dismissal', async () => {
      await screen.getByTestId(TestIds.VIEW_MARKER_REPORT_BUTTON).tap();
      await expect(
        screen.getByText('Something wrong with this marker?'),
      ).toBeVisible({ timeout: 10_000 });

      const reportInput = screen.getByTestId(TestIds.REPORT_INPUT);
      await expect(reportInput).toBeVisible();
      await reportInput.fill(
        'E2E parity check: verifying report submission to live local Aspire API.',
      );
      await dismissKeyboardIfVisible(device);

      await screen.getByTestId(TestIds.REPORT_SUBMIT_BUTTON).tap();

      await expect(reportInput).toBeHidden({ timeout: 15_000 });
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_CARD)).toBeVisible({
        timeout: 10_000,
      });
      // Wait for iOS fullScreenCover dismissal animation to complete before tapping Done.
      await new Promise((r) => setTimeout(r, 600));
    });

    await test.step('Return to Boutte results with Done, then cancel search', async () => {
      await screen.getByTestId(TestIds.VIEW_MARKER_DONE_BUTTON).tap();
      await expect(screen.getByTestId(TestIds.VIEW_MARKER_CARD)).toBeHidden({
        timeout: 10_000,
      });
      await expect(screen.getByTestId(TestIds.EXPLORE_SEARCH_INPUT)).toBeVisible();
      await expect(
        screen.getByTestId(TestIds.markerListItem(SEEDED_MARKERS.boutteStation.id)),
      ).toBeVisible();
      await screen.getByTestId(TestIds.EXPLORE_SEARCH_DONE).tap();
      await expect(screen.getByText('Nearby Historical Markers')).toBeVisible({
        timeout: 10_000,
      });
    });
  });
});
