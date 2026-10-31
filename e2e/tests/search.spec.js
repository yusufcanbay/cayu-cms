/*
 * Search on the website: from the header to the search page, results from the index in the browser, announced for
 * screen readers; without JavaScript the list of all pages. Nothing is loaded from other servers.
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';

test.use({ reducedMotion: 'reduce' });

test('searchFindsPagesAndAnnouncesTheResults', async ({ page, baseURL }) => {
    const foreign = [];
    page.on('request', (request) => {
        if (new URL(request.url()).origin !== new URL(baseURL).origin) {
            foreign.push(request.url());
        }
    });
    await page.goto('/');
    await page.getByRole('link', { name: 'Suche', exact: true }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Suche' })).toBeVisible();

    const field = page.getByRole('searchbox', { name: 'Suchbegriff' });
    await field.fill('grippe');
    await field.press('Enter');
    const status = page.getByRole('status');
    await expect(status).toHaveText(/^\d+ Treffer für „grippe“$/);
    const results = page.locator('[data-search-results]');
    await expect(results.getByRole('link').first()).toHaveAttribute('href', /grippe/);
    // the address keeps the search, so it can be shared or reloaded
    await expect(page).toHaveURL(/\/search\/\?q=grippe$/);
    await page.reload();
    await expect(status).toHaveText(/Treffer für „grippe“/);

    // umlauts and case do not matter
    await field.fill('ÖFFNUNGSZEITEN');
    await field.press('Enter');
    await expect(status).toHaveText(/Treffer für „ÖFFNUNGSZEITEN“/);

    await field.fill('xylophonunterricht');
    await field.press('Enter');
    await expect(status).toHaveText('Keine Treffer für „xylophonunterricht“. Versuchen Sie ein anderes Wort oder sehen Sie unten alle Seiten.');
    await expect(results).toBeHidden();

    expect(await violations(page)).toEqual([]);
    expect(foreign).toEqual([]);
});

test.describe('without JavaScript', () => {
    test.use({ javaScriptEnabled: false });

    test('searchPageListsAllPages', async ({ page }) => {
        await page.goto('/search/?q=grippe');
        await expect(page.getByRole('heading', { level: 2, name: 'Alle Seiten' })).toBeVisible();
        await expect(page.getByRole('link', { name: 'Kontakt' }).last()).toBeVisible();
    });
});
