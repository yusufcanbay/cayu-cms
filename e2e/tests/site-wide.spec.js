/*
 * Menu (main menu, footer) and website settings. Every test puts the demo state back.
 */
import { test, expect } from '@playwright/test';
import { loadMenu, loadSite, saveMenu, saveSite } from '../support/api.js';

test.describe.configure({ mode: 'serial' });

test('footerEntryIsAddedOrderedAndShownOnTheWebsite', async ({ page, request }) => {
    const before = await loadMenu('FOOTER');
    try {
        await page.goto('/admin/menu');
        const footer = page.getByRole('region', { name: 'Fußzeile' });
        await footer.getByRole('button', { name: 'Eintrag hinzufügen' }).click();
        const entry = footer.getByRole('listitem').last();
        await entry.getByLabel('Ziel').selectOption('url');
        await entry.getByLabel('Link', { exact: true }).fill('https://example.org/verband');
        await entry.getByLabel('Beschriftung DE', { exact: true }).fill('Ärzteverband');
        // move it to the top
        await entry.getByRole('button', { name: /Eintrag 2 nach oben/ }).click();
        await footer.getByRole('button', { name: 'Fußzeile speichern' }).click();
        await expect(page.getByText('Fußzeile ist gespeichert.')).toBeVisible();

        const html = await (await request.get('/kontakt/')).text();
        const footerHtml = html.slice(html.indexOf('<footer'));
        expect(footerHtml.indexOf('>Ärzteverband</a>')).toBeGreaterThan(-1);
        expect(footerHtml.indexOf('>Ärzteverband</a>')).toBeLessThan(footerHtml.indexOf('>Impressum</a>'));
    } finally {
        await saveMenu('FOOTER', before);
    }
});

test('entryWithoutTargetIsRefused', async ({ page }) => {
    await page.goto('/admin/menu');
    const footer = page.getByRole('region', { name: 'Fußzeile' });
    await footer.getByRole('button', { name: 'Eintrag hinzufügen' }).click();
    await footer.getByRole('listitem').last().getByLabel('Beschriftung DE', { exact: true }).fill('Ohne Ziel');
    await footer.getByRole('button', { name: 'Fußzeile speichern' }).click();
    await expect(page.getByRole('alert')).toHaveText('Jeder Eintrag braucht eine Seite oder einen Link.');
});

test('websiteNameAndLanguagesAreChanged', async ({ page, request }) => {
    const before = await loadSite();
    try {
        await page.goto('/admin/settings');
        await page.getByLabel('Name der Website').fill('Praxis am Markt');
        await page.getByRole('checkbox', { name: 'Français' }).check();
        await page.getByRole('checkbox', { name: 'Leichte Sprache (Deutsch)' }).uncheck();
        await page.getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByText('Die Einstellungen sind gespeichert.')).toBeVisible();

        const site = await loadSite();
        expect(site.name).toBe('Praxis am Markt');
        expect(site.languages).toEqual(['de', 'en', 'fr']);
        expect(site.easyLanguages).toEqual([]);
        const html = await (await request.get('/')).text();
        expect(html).toContain('<title>Willkommen – Praxis am Markt</title>');
        expect(html).not.toContain('Leichte Sprache</a>');
    } finally {
        await saveSite(before);
    }
});
