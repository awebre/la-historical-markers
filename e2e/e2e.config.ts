import { defineConfig } from 'e2e';
import { mobile } from '@e2e-dev/mobile';
import { acp, claudeCode } from '@e2e-dev/acp';

const IOS_BUNDLE_ID = 'com.austinwebre.lahistoricalmarkers';
const ANDROID_PACKAGE_ID = 'com.austinwebre.lahistoricalmarkers.v2';
const WORKERS = Number(process.env.E2E_WORKERS ?? '1') || 1;

export default defineConfig({
  projectId: 'la-historical-markers-mobile',
  tests: 'tests/**/*.e2e.ts',
  workers: WORKERS,
  launchTimeout: 180_000,
  timeout: 180_000,
  actionTimeout: 30_000,
  assertionTimeout: 10_000,
  trace: 'retain-on-failure',
  targets: [
    {
      name: 'ios',
      engine: mobile({
        platform: 'ios',
        device: process.env.IOS_DEVICE ?? 'iPhone 17 Pro',
      }),
      app: {
        bundleId: IOS_BUNDLE_ID,
        appPath:
          process.env.IOS_APP_PATH ??
          '../mobile/iosApp/build/Build/Products/Debug-iphonesimulator/LAHistoricalMarkers.app',
        permissions: {
          location: 'grant',
          photos: 'grant',
        },
      },
    },
    {
      name: 'android',
      engine: mobile({
        platform: 'android',
        device: process.env.ANDROID_DEVICE ?? 'Pixel_7_API_34',
      }),
      app: {
        bundleId: ANDROID_PACKAGE_ID,
        appPath:
          process.env.ANDROID_APK_PATH ??
          '../mobile/androidApp/build/outputs/apk/debug/androidApp-debug.apk',
        permissions: {
          location: 'grant',
          camera: 'grant',
        },
      },
    },
  ],
  agents: {
    // Primary: local Antigravity CLI over ACP stdio
    default: {
      executor: acp({
        command: process.env.AGY_BIN ?? '/Users/austinwebre/.local/bin/agy',
        args: ['acp'],
        name: 'antigravity',
      }),
    },
    // Instant fallback: Claude Code (Sonnet) via ACP
    claude: {
      executor: claudeCode({
        model: 'sonnet',
      }),
    },
  },
});
