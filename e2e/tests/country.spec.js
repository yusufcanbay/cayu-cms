/*
 * The country of the website (settings): filled in in the form, a broken file refused in words, a country that comes
 * with CaYu taken again; a law added there is offered for the accessibility statement. The country before the test is kept and put back at the end — also when a step fails.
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

test('aLawAddedToTheCountryIsOfferedForTheStatement', async ({ page, request }) => {
    const before = await (await request.get(COUNTRY)).json();
    try {
        await page.goto('/admin/settings');
        const section = page.getByRole('region', { name: 'Land' });
        await section.getByRole('button', { name: 'Rechtsgrundlage hinzufügen' }).click();
        const entries = section.locator('.cayu-country-settings__entry');
        const added = entries.last();
        await added.getByLabel('Kurzname', { exact: true }).fill('bayern');
        await added.getByLabel('Name in der Auswahl (Deutsch)').fill('E2E Öffentliche Stelle in Bayern');
        await added.getByLabel('Verlangt die Erklärung').check();
        await added.getByLabel('Text zum Gesetz (Deutsch)').fill('<p>{organisation}</p><p>Nach dem Bayerischen Behindertengleichstellungsgesetz.</p>');
        await added.getByLabel('Beschwerdestelle (Deutsch)', { exact: true }).fill('<p>Durchsetzungs- und Überwachungsstelle Bayern</p>');
        await section.getByRole('button', { name: 'Speichern' }).click();
        await expect(section.getByText(/^Gespeichert:/)).toBeVisible();
        const saved = await (await request.get(COUNTRY)).json();
        expect(saved.jurisdictions.map(law => law.key)).toEqual(['federal', 'berlin', 'voluntary', 'bayern']);

        // the statement offers it — no code changed
        await page.goto('/admin/accessibility');
        const statement = page.getByRole('region', { name: 'Erklärung zur Barrierefreiheit' });
        await expect(statement.getByText('E2E Öffentliche Stelle in Bayern')).toBeVisible();
        // only Berlin exempts schools: the question is not asked for Bavaria
        await statement.getByText('E2E Öffentliche Stelle in Bayern').click();
        await expect(statement.getByText('Schule, Kita oder Krippe')).toHaveCount(0);
    } finally {
        await request.put(COUNTRY, { data: before });
    }
});
