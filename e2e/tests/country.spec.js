/*
 * The country of the website (settings): filled in in the form, a broken file refused in words, a country that comes
 * with CaYu taken again. The country before the test is kept and put back at the end — also when a step fails.
 */
import { test, expect } from '@playwright/test';

const COUNTRY = '/api/admin/settings/country';

test('countryIsFilledInCheckedAndTakenBack', async ({ page, request }) => {
    const before = await (await request.get(COUNTRY)).json();
    try {
        await page.goto('/admin/settings');
        const section = page.getByRole('region', { name: 'Land' });
        await expect(section).toBeVisible();

        // filled in: the USA — calling code, no trunk prefix, city before the postal code
        await section.getByLabel('Ländercode').fill('US');
        await section.getByLabel('Ländervorwahl').fill('+1');
        await section.getByLabel('Ziffer vor der Vorwahl im Inland').fill('');
        await section.getByLabel('Adresse', { exact: true }).selectOption('CITY_FIRST');
        await section.getByRole('button', { name: 'Speichern' }).click();
        await expect(section.getByText(/^Gespeichert:/)).toBeVisible();
        const saved = await (await request.get(COUNTRY)).json();
        expect(saved).toMatchObject({ code: 'US', phone: { countryCode: '+1', trunkPrefix: '' }, addressOrder: 'CITY_FIRST' });

        // a file that is no country file: refused in words, nothing changed
        await section.getByLabel('Länder-Datei hochladen').setInputFiles({ name: 'kaputt.json', mimeType: 'application/json',
            buffer: Buffer.from('{"format": "cayu-site-template", "version": 1}') });
        await expect(section.getByText('Das ist keine Länder-Datei von CaYu.')).toBeVisible();
        await section.getByLabel('Länder-Datei hochladen').setInputFiles({ name: 'kein-json.json', mimeType: 'application/json',
            buffer: Buffer.from('nicht { json') });
        await expect(section.getByText(/Die Datei lässt sich nicht lesen/)).toBeVisible();
        expect((await (await request.get(COUNTRY)).json()).code).toBe('US');

        // the file of the country: what the form shows, in the format of a country file
        const file = await (await request.get(`${COUNTRY}/file`)).json();
        expect(file).toMatchObject({ format: 'cayu-country', version: 1, code: 'US' });

        // Germany again, as it comes with CaYu
        await section.getByLabel('Land aus CaYu übernehmen').selectOption('DE');
        await section.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(section.getByText(/übernommen/)).toBeVisible();
        await expect(section.getByLabel('Ländervorwahl')).toHaveValue('+49');
    } finally {
        await request.put(COUNTRY, { data: before });
    }
});
