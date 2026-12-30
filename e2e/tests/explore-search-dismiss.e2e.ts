import { beforeAll, describe, test } from '@e2e-dev/mobile';
import { expect, type Screen } from 'e2e';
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
  waitForBatonRougeMarkers,
} from '../src/fixtures';
import { TestIds } from '../src/testIds';

describe('Explore search, filters and card dismissal', () => {
  const query = 'Capitol';
  const landingName = 'Capitol Landing';
  let landingId: number;

  beforeAll(async ({ device }) => {
    await ensureApiHealthy();
    expect(await resetLocalDatabase()).toBe(true);
    await ensureAppInstalled(device);

    // About 620 m north of the launch location, beyond USS Kidd (~430 m).
    const { accessToken } = await devLogin();
    const landing = await submitMarkerViaApi({
      name: landingName,
      description: 'A river landing in downtown Baton Rouge.',
      latitude: 30.453,
      longitude: -91.189,
      type: 1,
      accessToken,
    });
    await approveMarkerViaApi(landing.id, accessToken);
    landingId = landing.id;
  });

  function controls(screen: Screen) {
    const byId = (id: string) => screen.getByTestId(id);
    const capitol = byId(TestIds.markerListItem(SEEDED_MARKERS.oldStateCapitol.id));
    const landing = byId(TestIds.markerListItem(landingId));
    const input = byId(TestIds.EXPLORE_SEARCH_INPUT);
    const card = byId(TestIds.VIEW_MARKER_CARD);
    const filter = byId(TestIds.EXPLORE_FILTER_BUTTON);
    const popover = byId(TestIds.EXPLORE_FILTER_POPOVER);

    async function expectResults() {
      await expect(input).toHaveValue(query);
      await expect(screen.getByText('Search Results')).toBeVisible();
      await expect(screen.getByText('Nearby Historical Markers')).toBeHidden();
      await expect(capitol).toBeVisible();
      await expect(landing).toBeVisible();
    }

    async function search() {
      await byId(TestIds.EXPLORE_SEARCH_BAR).tap();
      await expect(input).toBeVisible();
      await expect(screen.getByText('Search Results')).toBeVisible();
      await expect(
        screen.getByText(/Search Louisiana Markers|Type a marker name or keyword/),
      ).toBeVisible();
      await expect(screen.getByText('No Markers Found')).toBeHidden();
      await input.fill(query);
      await expectResults();
    }

    async function expectNearby() {
      await expect(input).toBeHidden();
      await expect(screen.getByText('Nearby Historical Markers')).toBeVisible();
      await waitForBatonRougeMarkers(screen);
    }

    async function openCapitol() {
      await capitol.tap();
      await expect(card).toBeVisible();
      await expect(card.getByText(SEEDED_MARKERS.oldStateCapitol.name)).toBeVisible();
    }

    async function dismissCard() {
      await byId(TestIds.VIEW_MARKER_DONE_BUTTON).tap();
      await expect(card).toBeHidden();
    }

    return {
      capitol, landing, card, filter, popover,
      search, expectResults, expectNearby, openCapitol, dismissCard,
    };
  }

  test('dismissing the third Nearby card leaves the first two rows interactive', async ({
    app,
    device,
    screen,
  }) => {
    await setupDeviceInBatonRouge({ app, device, screen, clearState: true });
    const ui = controls(screen);
    await ui.expectNearby();
    await expect(ui.landing).toBeVisible();
    await ui.landing.tap();
    await expect(ui.card).toBeVisible();
    await expect(screen.getByText(landingName).first()).toBeVisible();
    await ui.dismissCard();
    await ui.expectNearby();
    await ui.openCapitol();
    await ui.dismissCard();
    await ui.expectNearby();
  });

  test('filters live results and preserves the query through card dismissal until Cancel', async ({
    app,
    device,
    screen,
  }) => {
    await setupDeviceInBatonRouge({ app, device, screen, clearState: true });
    const ui = controls(screen);
    await ui.expectNearby();
    await ui.filter.tap();
    await expect(ui.popover).toBeVisible();
    await ui.filter.tap();
    await expect(ui.popover).toBeHidden();

    await ui.search();
    await ui.filter.tap();
    await expect(ui.popover).toBeVisible();
    const official = screen.getByTestId(TestIds.EXPLORE_FILTER_OFFICIAL);
    await official.tap();
    await expect(ui.capitol).toBeHidden();
    await expect(ui.landing).toBeVisible();
    await official.tap();
    await expect(ui.capitol).toBeVisible();
    await ui.filter.tap();
    await expect(ui.popover).toBeHidden();
    await ui.expectResults();

    await ui.openCapitol();
    await ui.dismissCard();
    await ui.expectResults();
    await screen.getByTestId(TestIds.EXPLORE_SEARCH_DONE).tap();
    await ui.expectNearby();
  });

  test('Android Back dismisses Filter and marker detail before exiting search', async ({
    app,
    device,
    screen,
  }) => {
    if (device.unstable_raw.platform !== 'android') return;
    await setupDeviceInBatonRouge({ app, device, screen, clearState: true });
    const ui = controls(screen);
    await ui.expectNearby();
    await ui.search();
    await ui.filter.tap();
    await expect(ui.popover).toBeVisible();
    await device.back();
    await expect(ui.popover).toBeHidden();
    await ui.expectResults();

    await ui.openCapitol();
    await device.back();
    await expect(ui.card).toBeHidden();
    await ui.expectResults();

    await device.back();
    await ui.expectNearby();
  });
});
