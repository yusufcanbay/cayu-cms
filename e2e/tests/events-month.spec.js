/*
 * The month view of an events block (ticket #32): switched on in the block, each date links to the table of its month ("Monatsansicht" beside
 * "Anmelden") — weekdays as column heads, weeks as row heads, the dates on their days; leaf back to this month. Switched off the button and the pages
 * are gone, switched on again both are back (on → off → on). Checked with axe, also with the keyboard: the table scrolls sideways on a narrow screen.
 */
import { test, expect } from '@playwright/test';
import { createEvent, createEventCategory, createPageWith, deleteEvent, deleteEventCategory, deletePage, loadPage, publishPage, savePage, uniqueSlug }
    from '../support/api.js';
import { violations } from '../support/axe.js';

/** The date of the test lies in the month after the next: three months of tables, this one counted. */
const MONTHS_AHEAD = 2;
/** A day every month has, in its middle. */
const MID_MONTH = 15;
const NOT_FOUND = 404;
/** A small phone (360 × 740 CSS pixels): narrower than the table, which then scrolls sideways. */
const PHONE = { width: 360, height: 740 };

/** The first day of a month from now on, and a day in it, as the API takes them ("2027-02" / "2027-02-15"). */
const monthFromNow = (ahead) => {
    const now = new Date();
    const first = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() + ahead, 1));
    return first.toISOString().slice(0, 7);
};

test('monthViewOnOffOn', async ({ page, browserName }) => {
    const suffix = `${browserName}-${Math.random().toString(36).slice(2, 7)}`;
    const category = await createEventCategory(`E2E Monat ${suffix}`);
    const lastMonth = monthFromNow(MONTHS_AHEAD);
    const fest = await createEvent({ startDate: `${lastMonth}-${MID_MONTH}`, startTime: '15:00', titles: { de: `E2E Sommerfest ${suffix}` },
        categories: [category.id], status: 'PUBLISHED' });
    const slug = uniqueSlug('e2e-monat');
    const block = (month) => [{ type: 'events', id: 'b1', data: { source: 'calendar', categories: [category.id], month } }];
    const created = await createPageWith(slug, { de: { title: `E2E Monat ${suffix}` } }, block(true));
    const switched = async (month) => {
        const current = await loadPage(created.id);
        await savePage(created.id, { translations: current.translations, content: { blocks: block(month) }, version: current.version });
        await publishPage(created.id);
    };
    try {
        await publishPage(created.id);
        await page.goto(`/${slug}/`);
        // beside the date: its month — the fest on its day with its time; no way further than the last date
        await page.getByRole('link', { name: `Monatsansicht: E2E Sommerfest ${suffix}` }).click();
        await expect(page).toHaveURL(new RegExp(`/month/[0-9a-f-]+/${lastMonth}/$`));
        const festMonth = page.url();
        await expect(page.getByRole('cell', { name: new RegExp(`E2E Sommerfest ${suffix}`) })).toContainText('15:00');
        await expect(page.getByRole('link', { name: 'Nächster Monat' })).toHaveCount(0);
        const table = page.getByRole('table');
        await expect(table.getByRole('columnheader').first()).toHaveText(/Mo/);
        await expect(table.getByRole('rowheader').first()).toHaveText(/Woche \d+/);
        expect(await violations(page)).toEqual([]);

        // back to this month: the first, no way further back
        for (let step = 0; step < MONTHS_AHEAD; step++) {
            await page.getByRole('link', { name: 'Voriger Monat' }).click();
        }
        await expect(page).toHaveURL(new RegExp(`/${monthFromNow(0)}/$`));
        await expect(page.getByRole('link', { name: 'Voriger Monat' })).toHaveCount(0);
        expect(await violations(page)).toEqual([]);

        // narrow screen: the table scrolls inside its region, which the keyboard reaches
        await page.setViewportSize(PHONE);
        const region = page.getByRole('region', { name: /\d{4}/ });
        await region.focus();
        await expect(region).toBeFocused();
        expect(await violations(page)).toEqual([]);

        await page.getByRole('link', { name: 'Kommende Termine' }).click();
        await expect(page).toHaveURL(new RegExp(`/${slug}/$`));

        // off: no button, no page
        await switched(false);
        await page.goto(`/${slug}/`);
        await expect(page.getByRole('link', { name: /Monatsansicht/ })).toHaveCount(0);
        expect((await page.request.get(festMonth)).status()).toBe(NOT_FOUND);

        // on again: both back
        await switched(true);
        await page.goto(`/${slug}/`);
        await expect(page.getByRole('link', { name: `Monatsansicht: E2E Sommerfest ${suffix}` })).toHaveAttribute('href', new URL(festMonth).pathname);
    } finally {
        await deletePage(created.id);
        await deleteEvent(fest.id);
        await deleteEventCategory(category.id);
    }
});
