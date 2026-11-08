/*
 * The school template as people see it before choosing it: every page with the example school (name, address, phone, e-mail filled in — what only
 * the school itself can write stays as [[…]] on purpose, e.g. on "Unsere Schule"), accessible — and the dates
 * showing every case a school has (one day with and without time, several days with time, a project week with its daily time in the note, holidays).
 * Only the preview here, the website stays as it is; the template applied as a whole website (with Leichte Sprache) is in site-wide.spec.js.
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';

const PREVIEW = '/api/admin/site-templates/schule/preview';

test('everyPageOfTheSchoolTemplateShowsTheExampleSchoolAndIsAccessible', async ({ page, request }) => {
    const pages = await (await request.get(`${PREVIEW}/pages`)).json();
    expect(pages.map(found => found.title)).toEqual(expect.arrayContaining(['Willkommen', 'Für Eltern', 'Schulessen', 'Termine', 'Anmeldung', 'Kontakt',
        'Impressum', 'Datenschutz', 'Barrierefreiheit']));
    for (const found of pages) {
        await page.goto(`${PREVIEW}?path=${encodeURIComponent(found.path)}`);
        await expect(page.getByRole('heading', { level: 1 }), found.path).toBeVisible();
        await expect(page.locator('body'), found.path).toContainText('Grundschule am Lindenpark');
        for (const basic of ['[[Name]]', '[[Straße', '[[PLZ]]', '[[Ort]]', '[[Telefon]]', '[[E-Mail]]']) {
            await expect(page.locator('body'), found.path).not.toContainText(basic);
        }
        expect(await violations(page), found.path).toEqual([]);
    }
});

test('theDatesOfTheSchoolShowEveryCase', async ({ page }) => {
    await page.goto(`${PREVIEW}?path=/termine/`);
    const main = page.locator('main');
    // one day with a time and a place
    await expect(main).toContainText(/Elternabend der 1\. Klassen/);
    await expect(main).toContainText(/19:00\s*–\s*20:30 · Aula/);
    // one day without a time
    await expect(main).toContainText('Sportfest');
    // several days with times at start and end
    await expect(main).toContainText(/08:00\s*–\s*Mi\.,\s*\d+\.\s*\w+\s*\d{4},\s*15:30\s*Klassenfahrt/);
    // several days, the daily time in the note
    await expect(main).toContainText(/Projektwoche „Unsere Umwelt“\s*Täglich 8:00–12:30 Uhr/);
    // holidays over the turn of the year
    await expect(main).toContainText(/Ferien\s*Kein Unterricht/);
});

test('theContactPageSaysSickNotesDoNotGoThroughTheForm', async ({ page }) => {
    await page.goto(`${PREVIEW}?path=/kontakt/`);
    await expect(page.locator('main form')).toBeVisible();
    await expect(page.locator('main')).toContainText(/Krankmeldung/);
});
