/*
 * Page list of the admin: create, publish, take off, delete — and what the website shows afterwards.
 */
import { test, expect } from '@playwright/test';
import { createPage, deletePage, findPageBySlug, loadMenu, saveMenu, uniqueSlug } from '../support/api.js';

test('pageListShowsDemoPagesWithLanguagesAndHomePage', async ({ page }) => {
    await page.goto('/admin/');
    await expect(page).toHaveURL(/\/admin\/pages$/);
    await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();

    const home = page.getByRole('row', { name: /Willkommen/ });
    await expect(home.getByText('Startseite', { exact: true })).toBeVisible();
    await expect(home.getByRole('listitem').filter({ hasText: 'DE Leicht' })).toBeVisible();
    await expect(home.getByText('Veröffentlicht', { exact: true })).toBeVisible();
});

test('newPageIsCreatedPublishedAndDeleted', async ({ page, request }) => {
    const title = `E2E Seite ${uniqueSlug('t')}`;
    await page.goto('/admin/pages');

    await page.getByRole('button', { name: 'Neue Seite' }).click();
    const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
    await dialog.getByLabel('Titel').fill(title);
    // address is suggested from the title
    const slug = await dialog.getByLabel('Adresse').inputValue();
    expect(slug).toMatch(/^e2e-seite-t-[a-z0-9]+$/);
    await dialog.getByText('Im Hauptmenü anzeigen').click();
    await dialog.getByRole('button', { name: 'Anlegen' }).click();

    await expect(page.getByText(`„${title}“ ist angelegt.`)).toBeVisible();
    const row = page.getByRole('row', { name: new RegExp(title) });
    await expect(row.getByText('Entwurf', { exact: true })).toBeVisible();
    expect((await request.get(`/${slug}/`)).status()).toBe(404);

    await row.getByRole('button', { name: `„${title}“ veröffentlichen` }).click();
    await expect(row.getByText('Veröffentlicht', { exact: true })).toBeVisible();
    expect((await request.get(`/${slug}/`)).status()).toBe(200);

    await row.getByRole('button', { name: `„${title}“ von der Website nehmen` }).click();
    await expect(row.getByText('Entwurf', { exact: true })).toBeVisible();
    expect((await request.get(`/${slug}/`)).status()).toBe(404);

    await row.getByRole('button', { name: `„${title}“ löschen` }).click();
    const confirm = page.getByRole('alertdialog', { name: 'Seite löschen?' });
    await confirm.getByRole('button', { name: 'Löschen' }).click();
    await expect(page.getByText(`„${title}“ ist gelöscht.`)).toBeVisible();
    await expect(page.getByRole('row', { name: new RegExp(title) })).toHaveCount(0);
});

test('newPageCanGoIntoTheMainMenu', async ({ page, request }) => {
    const title = `E2E Menü ${uniqueSlug('m')}`;
    const before = await loadMenu('MAIN');
    try {
        await page.goto('/admin/pages');
        await page.getByRole('button', { name: 'Neue Seite' }).click();
        const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
        await dialog.getByLabel('Titel').fill(title);
        const slug = await dialog.getByLabel('Adresse').inputValue();
        await dialog.getByRole('button', { name: 'Anlegen' }).click();
        await expect(page.getByText(`„${title}“ ist angelegt.`)).toBeVisible();
        await page.getByRole('row', { name: new RegExp(title) }).getByRole('button', { name: `„${title}“ veröffentlichen` }).click();
        await expect(page.getByRole('row', { name: new RegExp(title) }).getByText('Veröffentlicht', { exact: true })).toBeVisible();

        const home = await (await request.get('/')).text();
        expect(home).toContain(`href="/${slug}/">${title}</a>`);
        await deletePage((await findPageBySlug(slug)).id);
    } finally {
        await saveMenu('MAIN', before.filter((item) => !item.labels.de?.startsWith('E2E')));
    }
});

test('takenAddressIsShownAtTheField', async ({ page }) => {
    const slug = uniqueSlug('e2e-belegt');
    const existing = await createPage(slug, 'Belegt');
    try {
        await page.goto('/admin/pages');
        await page.getByRole('button', { name: 'Neue Seite' }).click();
        const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
        await dialog.getByLabel('Titel').fill('Doppelt');
        await dialog.getByLabel('Adresse').fill(slug);
        await dialog.getByText('Im Hauptmenü anzeigen').click();
        await dialog.getByRole('button', { name: 'Anlegen' }).click();

        await expect(dialog.getByText('Diese Adresse ist schon vergeben.')).toBeVisible();
        await expect(dialog.getByLabel('Adresse')).toHaveAttribute('aria-invalid', 'true');
        await dialog.getByRole('button', { name: 'Abbrechen' }).click();
        await expect(dialog).toHaveCount(0);
    } finally {
        await deletePage(existing.id);
    }
});

test('adminLanguageCanBeSwitchedToEnglish', async ({ page }) => {
    await page.goto('/admin/pages');
    await page.getByRole('button', { name: 'Sprache der Verwaltung: DE' }).click();
    await page.getByRole('menuitemradio', { name: 'English' }).click();

    await expect(page.getByRole('heading', { level: 1, name: 'Pages' })).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('lang', 'en');
    await page.getByRole('button', { name: 'Admin language: EN' }).click();
    await page.getByRole('menuitemradio', { name: 'Deutsch' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();
});
