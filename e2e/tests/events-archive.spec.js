/*
 * The past dates of an events block on a page of their own (ticket #32): switched on in the block, the button "Vergangene Termine" leads there — the
 * dates of the past year, the newest first, nothing older and nothing coming; back to the coming ones. Switched off the button and the page are gone,
 * switched on again both are back (on → off → on). Checked with axe.
 */
import { test, expect } from '@playwright/test';
import { createEvent, createEventCategory, createPageWith, deleteEvent, deleteEventCategory, deletePage, loadPage, publishPage, savePage, uniqueSlug }
    from '../support/api.js';
import { violations } from '../support/axe.js';

const MS_PER_DAY = 24 * 60 * 60 * 1000;
/** Days from today: one coming date, two of the past year (to see the order), one older than a year (left out). */
const COMING = 30;
const RECENTLY = -10;
const EARLIER = -60;
const OVER_A_YEAR = -400;
const NOT_FOUND = 404;

/** A day relative to today, as the API takes it. */
const day = (offset) => new Date(Date.now() + offset * MS_PER_DAY).toISOString().slice(0, 10);

test('pastDatesOnTheirOwnPageOnOffOn', async ({ page, browserName }) => {
    const suffix = `${browserName}-${Math.random().toString(36).slice(2, 7)}`;
    const category = await createEventCategory(`E2E Archiv ${suffix}`);
    const dated = (offset, title) => createEvent({ startDate: day(offset), titles: { de: `${title} ${suffix}` }, categories: [category.id],
        status: 'PUBLISHED' });
    const events = [await dated(COMING, 'E2E Sommerfest'), await dated(RECENTLY, 'E2E Laternenlauf'), await dated(EARLIER, 'E2E Herbstmarkt'),
        await dated(OVER_A_YEAR, 'E2E Altes Fest')];
    const slug = uniqueSlug('e2e-archiv');
    const block = (archive) => [{ type: 'events', id: 'b1', data: { source: 'calendar', categories: [category.id], archive } }];
    const created = await createPageWith(slug, { de: { title: `E2E Termine ${suffix}` } }, block(true));
    const switched = async (archive) => {
        const current = await loadPage(created.id);
        await savePage(created.id, { translations: current.translations, content: { blocks: block(archive) }, version: current.version });
        await publishPage(created.id);
    };
    try {
        await publishPage(created.id);
        await page.goto(`/${slug}/`);
        await expect(page.getByText(`E2E Sommerfest ${suffix}`)).toBeVisible();
        await expect(page.getByText(`E2E Laternenlauf ${suffix}`)).toHaveCount(0);

        await page.getByRole('link', { name: 'Vergangene Termine' }).click();
        await expect(page).toHaveURL(/\/archive\/[0-9a-f-]+\/$/);
        const archive = page.url();
        const items = page.locator('main').getByText(new RegExp(`E2E \\w+ ${suffix}`));
        // the newest first, only the past year, nothing coming
        await expect(items).toHaveText([`E2E Laternenlauf ${suffix}`, `E2E Herbstmarkt ${suffix}`].map(text => new RegExp(text)));
        expect(await violations(page)).toEqual([]);
        await page.getByRole('link', { name: 'Kommende Termine' }).click();
        await expect(page).toHaveURL(new RegExp(`/${slug}/$`));

        // off: no button, no page
        await switched(false);
        await page.goto(`/${slug}/`);
        await expect(page.getByRole('link', { name: 'Vergangene Termine' })).toHaveCount(0);
        expect((await page.request.get(archive)).status()).toBe(NOT_FOUND);

        // on again: both back
        await switched(true);
        await page.goto(`/${slug}/`);
        await expect(page.getByRole('link', { name: 'Vergangene Termine' })).toHaveAttribute('href', new URL(archive).pathname);
        await page.goto(archive);
        await expect(page.getByText(`E2E Laternenlauf ${suffix}`)).toBeVisible();
    } finally {
        await deletePage(created.id);
        for (const event of events) {
            await deleteEvent(event.id);
        }
        await deleteEventCategory(category.id);
    }
});
