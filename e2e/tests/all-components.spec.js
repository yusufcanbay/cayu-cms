/*
 * Every component on one page (support/components.js): on the website nothing from other servers, no JavaScript,
 * no accessibility violations (desktop and phone); in the editor every block is there and accessible.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { createAllComponentsPage, removeAllComponentsPage } from '../support/components.js';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

test.use({ reducedMotion: 'reduce' });

let setup;

test.beforeAll(async () => {
    setup = await createAllComponentsPage();
});

test.afterAll(async () => {
    await removeAllComponentsPage(setup);
});

async function violations(page) {
    const result = await new AxeBuilder({ page }).withTags(WCAG_AA).analyze();
    expect(result.passes.length).toBeGreaterThan(5);
    return result.violations.map((v) => `${v.id} (${v.impact}): ${v.help} — ${v.nodes.map((n) => n.target.join(' ')).slice(0, 5).join(' | ')}`);
}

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
    const found = { desktop: await violations(page) };
    await page.setViewportSize({ width: 390, height: 844 });
    found.phone = await violations(page);

    expect(found).toEqual({ desktop: [], phone: [] });
    expect(foreign).toEqual([]);
    expect(scripts).toEqual([]);
});

test('everyComponentInTheEditorIsAccessible', async ({ page }) => {
    await page.goto(`/admin/pages/${setup.page.id}`);
    const frame = page.frameLocator('.cayu-editor__frame');
    await expect(frame.locator('[data-cayu-block]')).toHaveCount(setup.page.content.blocks.length);
    await expect(frame.locator('[data-cayu-unknown]')).toHaveCount(0);
    expect(await violations(page)).toEqual([]);
});
