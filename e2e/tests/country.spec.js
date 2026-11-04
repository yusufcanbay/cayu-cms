/*
 * The country of the website (settings): found by typing, filled in with what CaYu suggests, changed where it has
 * nothing to suggest. The country before the test is kept and put back at the end — also when a step fails.
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';

const COUNTRY = '/api/admin/settings/country';

test('countryIsFoundByTypingFilledInWithTheSuggestionAndSaved', async ({ page, request }) => {
    const before = await (await request.get(COUNTRY)).json();
    try {
        await page.goto('/admin/settings');
        const section = page.getByRole('region', { name: 'Land' });
        const choice = section.getByRole('combobox', { name: 'Land' });

        // typing searches among all countries — the open list is accessible too
        await choice.click();
        await choice.fill('Vereinigte St');
        await expect(section.getByRole('option', { name: 'Vereinigte Staaten' })).toBeVisible();
        expect(await violations(page)).toEqual([]);
        await section.getByRole('option', { name: 'Vereinigte Staaten' }).click();

        // what CaYu suggests for it: calling code, no trunk prefix, city before the postal code
        await expect(section.getByLabel('Ländervorwahl')).toHaveValue('+1');
        await expect(section.getByLabel('Ziffer vor der Vorwahl im Inland')).toHaveValue('');
        await expect(section.getByLabel('Adresse', { exact: true })).toHaveValue('CITY_FIRST');
        await section.getByRole('button', { name: 'Speichern' }).click();
        await expect(section.getByText('Gespeichert: Vereinigte Staaten. Die Website wird neu erstellt.')).toBeVisible();
        expect(await (await request.get(COUNTRY)).json()).toMatchObject({ code: 'US', phone: { countryCode: '+1', trunkPrefix: '' }, addressOrder: 'CITY_FIRST' });

        // a country CaYu has no suggestion for: the people fill it in
        await choice.click();
        await choice.fill('Japan');
        await section.getByRole('option', { name: 'Japan' }).click();
        await expect(section.getByText(/^Für dieses Land hat CaYu keinen Vorschlag/)).toBeVisible();
        await expect(section.getByLabel('Ländervorwahl')).toHaveValue('');
        await section.getByLabel('Ländervorwahl').fill('+81');
        await section.getByLabel('Ziffer vor der Vorwahl im Inland').fill('0');
        await section.getByRole('button', { name: 'Speichern' }).click();
        await expect(section.getByText(/^Gespeichert: Japan/)).toBeVisible();
        expect(await (await request.get(COUNTRY)).json()).toMatchObject({ code: 'JP', phone: { countryCode: '+81', trunkPrefix: '0' } });
    } finally {
        await request.put(COUNTRY, { data: before });
    }
});
