/*
 * The preview beside the design and the own CSS: it shows the page asked for last, and says when it cannot be loaded. A choice of the design shows
 * there at once; the website only changes when it is applied.
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';
import { loadDesign } from '../support/api.js';

/** An answer that comes clearly after the one asked for next (ms). */
const SLOW_ANSWER = 1500;
/** Long enough for a late answer to be drawn, if it were (ms): nothing visible tells that it was left out. */
const DRAWN = 500;
/** Wide enough for the website in half the window to show its menu, not the menu button. */
const WIDE = { width: 2400, height: 1000 };

const PREVIEW = /\/api\/admin\/pages\/[^/]+\/preview\/website/;

for (const address of ['/admin/design', '/admin/design/css']) {
    test(`aPreviewThatCannotBeLoadedIsSaidAndLoadedAgain ${address}`, async ({ page }) => {
        await page.route(PREVIEW, (route) => route.fulfill({ status: 500, json: {} }));
        await page.goto(address);
        const preview = page.getByRole('region', { name: 'Vorschau', exact: true });
        await expect(preview.getByRole('alert')).toHaveText('Die Vorschau konnte nicht geladen werden.');
        expect(await violations(page)).toEqual([]);

        await page.unroute(PREVIEW);
        await preview.getByRole('button', { name: 'Vorschau neu laden' }).click();
        await expect(preview.getByRole('alert')).toHaveCount(0);
        await expect(page.frameLocator('.cayu-design__frame').locator('main')).toBeVisible();
    });

    test(`thePreviewShowsThePageClickedLast ${address}`, async ({ page }) => {
        await page.setViewportSize(WIDE);
        await page.goto(address);
        const frame = page.frameLocator('.cayu-design__frame');
        const link = (name) => frame.getByRole('navigation').getByRole('link', { name, exact: true }).first();
        await expect(link('Kontakt')).toBeVisible();

        // only the first page clicked is slow: its answer comes after the one for the second
        const slowAnswer = new Promise((answered) => {
            page.route(PREVIEW, async (route) => {
                const response = await route.fetch();
                await new Promise(resolve => { setTimeout(resolve, SLOW_ANSWER); });
                await route.fulfill({ response });
                answered();
            }, { times: 1 });
        });
        await link('Kontakt').click();
        await link('Über uns').click();
        await expect(frame.getByRole('heading', { level: 1 })).toContainText('Über uns');
        await slowAnswer;
        await page.waitForTimeout(DRAWN);
        await expect(frame.getByRole('heading', { level: 1 })).toContainText('Über uns');
    });
}

const group = (page, legend) => page.locator('fieldset').filter({ has: page.locator('legend', { hasText: new RegExp(`^${legend}$`) }) });

/** Until the preview is drawn anew (ms): reading it in the middle of that fails and is tried again. */
const LOADING = { timeout: 10_000 };

/** A colour role as the page in the preview really uses it. */
const roleInPreview = (page, role) => page.frameLocator('.cayu-design__frame').locator('body')
    .evaluate((body, name) => getComputedStyle(body).getPropertyValue(`--md-sys-color-${name}`).trim(), role);

test('aChoiceShowsInThePreviewAtOnceAndOnTheWebsiteOnlyWhenApplied', async ({ page, request }) => {
    const before = await loadDesign();
    const websiteCss = async () => (await request.get('/assets/design.css')).text();
    const online = await websiteCss();
    await page.goto('/admin/design');
    const body = page.frameLocator('.cayu-design__frame').locator('body');
    await expect(body.locator('main')).toBeVisible();
    const note = page.getByText('Nur in der Vorschau.');
    await expect(note).toHaveCount(0);
    const primary = await roleInPreview(page, 'primary');

    await group(page, 'Farbe').locator('label', { hasText: 'Terrakotta' }).click();
    await expect(async () => expect(await roleInPreview(page, 'primary')).not.toBe(primary)).toPass(LOADING);
    await group(page, 'Stil').locator('label', { hasText: 'Solide' }).click();
    await page.locator('label', { hasText: 'Seitlich links' }).click();
    await expect(body).toHaveClass(/cayu-nav-side/);
    // only the style "Solide" has this line below the header
    await expect(body.locator('.cayu-header')).toHaveCSS('border-bottom-width', '4px');
    await expect(note).toBeVisible();
    expect(await violations(page)).toEqual([]);

    // nothing of it is saved or on the website
    expect(await loadDesign()).toEqual(before);
    expect(await websiteCss()).toBe(online);

    // leaving asks, as what was chosen would be lost
    await page.getByRole('link', { name: 'Medien', exact: true }).click();
    await expect(page.getByRole('alertdialog', { name: 'Änderungen verwerfen?' })).toBeVisible();
});

test('theAccentColourGoesBackToAutomaticInThePreviewAndTheSketches', async ({ page }) => {
    await page.goto('/admin/design');
    await expect(page.frameLocator('.cayu-design__frame').locator('main')).toBeVisible();
    const accents = group(page, 'Akzentfarbe');
    // the third dot of a colour mood is its accent
    const sketch = group(page, 'Farbwirkung').locator('.cayu-scheme-sketch').first().locator('span').nth(2);
    const sketched = () => sketch.evaluate(dot => getComputedStyle(dot).backgroundColor);
    const automatic = { preview: await roleInPreview(page, 'tertiary-container'), sketch: await sketched() };

    await accents.locator('label').filter({ has: page.getByText('Pink', { exact: true }) }).click();
    await expect(async () => expect(await roleInPreview(page, 'tertiary-container')).not.toBe(automatic.preview)).toPass(LOADING);
    expect(await sketched()).not.toBe(automatic.sketch);

    await accents.locator('label', { hasText: 'Automatisch' }).click();
    await expect(async () => expect(await roleInPreview(page, 'tertiary-container')).toBe(automatic.preview)).toPass(LOADING);
    expect(await sketched()).toBe(automatic.sketch);
    await expect(page.getByText('Nur in der Vorschau.')).toHaveCount(0);
});
