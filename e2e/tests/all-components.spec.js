/*
 * Every component on one page (support/components.js): on the website nothing from other servers, no JavaScript but the copy button of the donations,
 * no accessibility violations (desktop and phone); in the editor every block is there and accessible.
 */
import { test, expect } from '@playwright/test';
import { createAllComponentsPage, removeAllComponentsPage } from '../support/components.js';
import { violations } from '../support/axe.js';

test.use({ reducedMotion: 'reduce' });

let setup;

test.beforeAll(async () => {
    setup = await createAllComponentsPage();
});

test.afterAll(async () => {
    await removeAllComponentsPage(setup);
});

// the page was really checked: an empty result must not come from an empty page
const checked = (page) => violations(page, { minPasses: 6 });

test('everyComponentHasASample', () => {
    expect(setup.missing).toEqual([]);
});

test('everyComponentOnTheWebsiteIsAccessibleAndLoadsNothingFromOtherServers', async ({ page, baseURL }) => {
    const origin = new URL(baseURL).origin;
    const foreign = [];
    const scripts = [];
    page.on('request', (request) => {
        if (new URL(request.url()).origin !== origin) {
            foreign.push(request.url());
        }
        if (request.resourceType() === 'script') {
            scripts.push(request.url());
        }
    });
    await page.goto(setup.path);
    await expect(page.getByRole('heading', { level: 1, name: 'Willkommen in der Praxis' })).toBeVisible();
    // lazy images and the video poster are loaded too
    await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight));
    await page.waitForLoadState('networkidle');
    const found = { desktop: await checked(page) };
    await page.setViewportSize({ width: 390, height: 844 });
    found.phone = await checked(page);

    expect(found).toEqual({ desktop: [], phone: [] });
    expect(foreign).toEqual([]);
    // only the button that copies the IBAN needs one
    expect(scripts.map(script => new URL(script).pathname)).toEqual(['/assets/copy.js']);
});

test('everyComponentInTheEditorIsAccessible', async ({ page }) => {
    await page.goto(`/admin/pages/${setup.page.id}`);
    const frame = page.frameLocator('.cayu-editor__frame').locator('main');
    await expect(frame.locator('[data-cayu-block]')).toHaveCount(setup.page.content.blocks.length);
    await expect(frame.locator('[data-cayu-unknown]')).toHaveCount(0);
    expect(await checked(page)).toEqual([]);
});
