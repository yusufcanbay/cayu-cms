/*
 * The preview beside the design and the own CSS: it shows the page asked for last, and says when it cannot be loaded.
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';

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
