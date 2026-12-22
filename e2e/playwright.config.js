import { defineConfig, devices } from '@playwright/test';
import { adminToken } from './support/token.js';

/*
 * End-to-end tests against the running Docker environment, whatever the website holds — the global setup makes a test
 * website of its own (support/test-site.js) and removes it at the end:
 *   scripts/docker.sh up && (cd e2e && npm test)
 * Other address: E2E_URL=http://<host>:8480 npm test
 */
export default defineConfig({
    testDir: './tests',
    // a known design and known languages while testing, the ones in use put back afterwards (support/design-state.js)
    globalSetup: './global-setup.js',
    globalTeardown: './global-teardown.js',
    timeout: 60_000,
    expect: { timeout: 10_000 },
    workers: 2,
    // GitHub's computers are slower and shared: once more there, the report still names the test as "flaky"
    retries: process.env.CI ? 1 : 0,
    reporter: [['list'], ['html', { open: 'never' }]],
    use: {
        baseURL: process.env.E2E_URL ?? 'http://localhost:8480',
        locale: 'de-DE',
        trace: 'retain-on-failure',
        // Signed in as admin through the admin token (docker/.env); the passkey flow itself has its own test
        extraHTTPHeaders: { Authorization: `Bearer ${adminToken()}` },
        screenshot: 'only-on-failure',
    },
    projects: [
        { name: 'chrome',  use: { ...devices['Desktop Chrome'],  locale: 'de-DE' }, testIgnore: /site-wide/ },
        { name: 'firefox', use: { ...devices['Desktop Firefox'], locale: 'de-DE' }, testIgnore: /site-wide/ },
        // Tests that change the whole website (settings, menus) run alone, after all others
        {
            name: 'site-wide',
            use: { ...devices['Desktop Chrome'], locale: 'de-DE' },
            testMatch: /site-wide/,
            dependencies: ['chrome', 'firefox'],
            fullyParallel: false,
        },
    ],
});
