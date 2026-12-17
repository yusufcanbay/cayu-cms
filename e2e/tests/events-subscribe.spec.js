/*
 * The dates of an events block to subscribe to (ticket #32): switched on in the block, "Im Kalender abonnieren" links to an iCal file, the address to
 * copy and a QR code for the phone stand beside it. The file comes as text/calendar (so phones offer to add it), holds the dates of the block. Switched off link and file are
 * gone, switched on again both are back (on → off → on). Checked with axe.
 */
import { test, expect } from '@playwright/test';
import { createEvent, createEventCategory, createPageWith, deleteEvent, deleteEventCategory, deletePage, loadPage, publishPage, savePage, uniqueSlug }
    from '../support/api.js';
import { violations } from '../support/axe.js';

const MS_PER_DAY = 24 * 60 * 60 * 1000;
/** The date lies this many days ahead: always coming while the test runs. */
const AHEAD = 20;
const OK = 200;
const NOT_FOUND = 404;

test('subscribeOnOffOn', async ({ page, browserName }) => {
    const suffix = `${browserName}-${Math.random().toString(36).slice(2, 7)}`;
    const category = await createEventCategory(`E2E Abo ${suffix}`);
    const day = new Date(Date.now() + AHEAD * MS_PER_DAY).toISOString().slice(0, 10);
    const fest = await createEvent({ startDate: day, startTime: '15:00', titles: { de: `E2E Sportfest ${suffix}` }, categories: [category.id],
        status: 'PUBLISHED' });
    const slug = uniqueSlug('e2e-abo');
    const block = (subscribe) => [{ type: 'events', id: 'b1', data: { source: 'calendar', categories: [category.id], subscribe } }];
    const created = await createPageWith(slug, { de: { title: `E2E Abo ${suffix}` } }, block(true));
    const switched = async (subscribe) => {
        const current = await loadPage(created.id);
        await savePage(created.id, { translations: current.translations, content: { blocks: block(subscribe) }, version: current.version });
        await publishPage(created.id);
    };
    try {
        await publishPage(created.id);
        await page.goto(`/${slug}/`);
        const link = page.getByRole('link', { name: 'Im Kalender abonnieren' });
        await expect(link).toHaveAttribute('href', `/ical/${created.id}.ics`);
        await expect(page.locator('.cayu-events-subscribe code')).toContainText(`/ical/${created.id}.ics`);
        expect(await violations(page)).toEqual([]);

        // the QR code for the phone, without a script: opens, is checked, closes
        await page.getByRole('button', { name: 'Mit dem Handy (QR-Code)' }).click();
        const dialog = page.getByRole('dialog', { name: 'Im Kalender abonnieren' });
        await expect(dialog.getByRole('img', { name: 'QR-Code: Termine im Kalender abonnieren' })).toHaveAttribute('src', `/ical/${created.id}.svg`);
        expect(await violations(page)).toEqual([]);
        await dialog.getByRole('button', { name: 'QR-Code schließen' }).click();
        await expect(dialog).toBeHidden();
        const qr = await page.request.get(`/ical/${created.id}.svg`);
        expect(qr.status()).toBe(OK);
        expect(qr.headers()['content-type']).toContain('image/svg+xml');

        const file = await page.request.get(`/ical/${created.id}.ics`);
        expect(file.status()).toBe(OK);
        expect(file.headers()['content-type']).toContain('text/calendar');
        expect(await file.text()).toContain(`SUMMARY:E2E Sportfest ${suffix}`);

        // off: no link, no file
        await switched(false);
        await page.goto(`/${slug}/`);
        await expect(page.getByRole('link', { name: 'Im Kalender abonnieren' })).toHaveCount(0);
        expect((await page.request.get(`/ical/${created.id}.ics`)).status()).toBe(NOT_FOUND);

        // on again: both back
        await switched(true);
        await page.goto(`/${slug}/`);
        await expect(page.getByRole('link', { name: 'Im Kalender abonnieren' })).toBeVisible();
        expect((await page.request.get(`/ical/${created.id}.ics`)).status()).toBe(OK);
    } finally {
        await deletePage(created.id);
        await deleteEvent(fest.id);
        await deleteEventCategory(category.id);
    }
});
