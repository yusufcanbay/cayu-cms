/*
 * Second and third opinion on accessibility, besides axe-core: Siteimprove Alfa (W3C ACT rules) and the IBM Equal
 * Access engine — other rules, so they find other things. Both run locally: every request leaving the machine is
 * stopped and would fail the test.
 */
import { test, expect } from '@playwright/test';
import { createAllComponentsPage, removeAllComponentsPage } from '../support/components.js';
import { alfaFailures } from '../support/alfa.js';
import { ibmViolations } from '../support/ibm.js';

// the website allows no injected script — the engines need to be injected (only in this test)
test.use({ bypassCSP: true });

test.beforeEach(async ({ page, browserName }) => {
    test.skip(browserName !== 'chromium', 'the engines check the page, not the browser — once is enough');
    const outside = [];
    await page.context().route('**/*', (route) => {
        const host = new URL(route.request().url()).hostname;
        if (host === 'localhost' || host === '127.0.0.1') {
            return route.continue();
        }
        outside.push(route.request().url());
        return route.abort();
    });
    test.info().outside = outside;
});

test.afterEach(async () => {
    expect(test.info().outside ?? [], 'nothing leaves the machine').toEqual([]);
});

async function opinions(page) {
    return { alfa: await alfaFailures(page), ibm: await ibmViolations(page) };
}

test('websiteWithEveryComponentPassesAlfaAndIbm', async ({ page }) => {
    test.setTimeout(120_000);
    const setup = await createAllComponentsPage();
    try {
        await page.goto(setup.path);
        await expect(page.getByRole('heading', { level: 1, name: 'Willkommen in der Praxis' })).toBeVisible();
        expect(await opinions(page)).toEqual({ alfa: [], ibm: [] });
    } finally {
        await removeAllComponentsPage(setup);
    }
});

test('adminPagesAndTheEditorPassAlfaAndIbm', async ({ page }) => {
    test.setTimeout(120_000);
    const found = {};
    const setup = await createAllComponentsPage();
    try {
        await page.goto(`/admin/pages/${setup.page.id}`);
        // ready to type in, not only visible: the editor names fields and links once the preview is wholly loaded
        await expect(page.frameLocator('.cayu-editor__frame').locator('main [contenteditable]').first()).toBeVisible();
        found.editor = await opinions(page);
    } finally {
        await removeAllComponentsPage(setup);
    }
    for (const path of ['/admin/pages', '/admin/media', '/admin/accessibility', '/admin/settings', '/admin/design', '/admin/forms']) {
        await page.goto(path);
        await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
        await page.waitForLoadState('networkidle');
        found[path] = await opinions(page);
    }
    const expected = Object.fromEntries(Object.keys(found).map(path => [path, { alfa: [], ibm: [] }]));
    expect(found).toEqual(expected);
});
