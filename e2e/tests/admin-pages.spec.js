/*
 * Page list of the admin: create, publish, take off, delete — and what the website shows afterwards.
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';
import { createPage, createPageWith, deletePage, uniqueSlug } from '../support/api.js';
import { HOME_TITLE } from '../support/test-site.js';

test('typedAdminAddressKeepsThePort', async ({ page, baseURL }) => {
    await page.goto('/admin');
    await expect(page).toHaveURL(new URL('/admin/pages', baseURL).href);
});

test('pageListShowsPagesWithLanguagesAndHomePage', async ({ page }) => {
    await page.goto('/admin/');
    await expect(page).toHaveURL(/\/admin\/pages$/);
    await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();

    const home = page.getByRole('row', { name: new RegExp(HOME_TITLE) });
    await expect(home.getByText('Startseite', { exact: true })).toBeVisible();
    await expect(home.getByRole('listitem').filter({ hasText: 'DE Leicht' })).toBeVisible();
    // online — with or without changes not yet published (the start page may just have been edited)
    await expect(home.getByText(/^(Veröffentlicht|Geänderter Entwurf)$/)).toBeVisible();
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
    await dialog.getByLabel('Im Hauptmenü').selectOption({ label: 'Nicht im Menü' });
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

test('takenAddressIsShownAtTheField', async ({ page }) => {
    const slug = uniqueSlug('e2e-belegt');
    const existing = await createPage(slug, 'Belegt');
    try {
        await page.goto('/admin/pages');
        await page.getByRole('button', { name: 'Neue Seite' }).click();
        const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
        await dialog.getByLabel('Titel').fill('Doppelt');
        await dialog.getByLabel('Adresse').fill(slug);
        await dialog.getByLabel('Im Hauptmenü').selectOption({ label: 'Nicht im Menü' });
        await dialog.getByRole('button', { name: 'Anlegen' }).click();

        await expect(dialog.getByText('Diese Adresse ist schon vergeben.')).toBeVisible();
        await expect(dialog.getByLabel('Adresse')).toHaveAttribute('aria-invalid', 'true');
        await dialog.getByRole('button', { name: 'Abbrechen' }).click();
        await expect(dialog).toHaveCount(0);
    } finally {
        await deletePage(existing.id);
    }
});

// The page is created before its entry of the menu: refused there (the menu is full), the dialog says so and does not ask for a second page.
test('aPageWhoseMenuEntryIsRefusedIsCreatedAndSaidSo', async ({ page }) => {
    const title = `E2E Menü voll ${uniqueSlug('t')}`;
    await page.route('**/api/admin/menus/MAIN', async (route) => {
        if (route.request().method() !== 'PUT') {
            return route.continue();
        }
        return route.fulfill({ status: 400, json: { code: 'menu.tooManyMainEntries', details: { max: '15' } } });
    });
    await page.goto('/admin/pages');
    await page.getByRole('button', { name: 'Neue Seite' }).click();
    const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
    await dialog.getByLabel('Titel').fill(title);
    await dialog.getByRole('button', { name: 'Anlegen' }).click();

    const said = page.getByRole('alertdialog', { name: 'Die Seite ist angelegt, steht aber nicht im Menü' });
    await expect(said.getByText('Höchstens 15 Hauptpunkte im Hauptmenü.')).toBeVisible();
    expect(await violations(page)).toEqual([]);
    await said.getByRole('button', { name: 'Schließen' }).click();
    await expect(dialog).toHaveCount(0);

    const row = page.getByRole('row', { name: new RegExp(title) });
    await expect(row).toHaveCount(1);
    await row.getByRole('button', { name: `„${title}“ löschen` }).click();
    await page.getByRole('alertdialog', { name: 'Seite löschen?' }).getByRole('button', { name: 'Löschen' }).click();
    await expect(row).toHaveCount(0);
});

// The server does not answer: said as it is — the login would look as if the person had been signed out.
test('aServerThatDoesNotAnswerIsSaidInsteadOfTheLogin', async ({ page }) => {
    await page.route('**/api/auth/me', (route) => route.fulfill({ status: 503, body: '' }));
    await page.goto('/admin/pages');
    await expect(page.getByRole('heading', { level: 1, name: 'CaYu ist gerade nicht erreichbar' })).toBeVisible();
    expect(await violations(page)).toEqual([]);
    await page.unroute('**/api/auth/me');
    await page.getByRole('button', { name: 'Neu laden' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();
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

test('successMessageIsClosedOrGoesAfterAWhileButNotWhileItIsRead', async ({ page }) => {
    await page.clock.install();
    await page.goto('/admin/settings');
    const save = page.locator('form.cayu-settings__form').getByRole('button', { name: 'Speichern' });
    const message = page.getByRole('status').filter({ hasText: 'Die Einstellungen sind gespeichert.' });

    // closed by hand
    await save.click();
    await expect(message).toBeVisible();
    await message.getByRole('button', { name: 'Meldung schließen' }).click();
    await expect(message).toHaveCount(0);

    // gone by itself after five seconds — but not while the pointer rests on it
    await save.click();
    await expect(message).toBeVisible();
    await message.hover();
    await page.clock.fastForward(8000);
    await expect(message).toBeVisible();
    await page.mouse.move(0, 0);
    await page.clock.fastForward(6000);
    await expect(message).toHaveCount(0);
});

test('openAdminOffersToReloadWhenCaYuWasUpdated', async ({ page }) => {
    // the server answers for the admin's script as if a new version had come after the page was opened
    let version = 'v1';
    await page.route('**/admin/app.js', (route) => route.request().method() === 'HEAD'
        ? route.fulfill({ status: 200, headers: { 'last-modified': version } })
        : route.continue());
    await page.goto('/admin/pages');
    const notice = page.locator('cayu-update-notice');
    await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();
    await page.waitForTimeout(500);
    await expect(notice.getByRole('button', { name: 'Neu laden' })).toHaveCount(0);

    version = 'v2';
    // looked at again (back from another tab)
    await page.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));
    await expect(notice).toContainText('Die Verwaltung wurde aktualisiert.');
    await page.unroute('**/admin/app.js');
    const reloaded = page.waitForEvent('load');
    await notice.getByRole('button', { name: 'Neu laden' }).click();
    await reloaded;
    await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();
    await expect(notice.getByRole('button', { name: 'Neu laden' })).toHaveCount(0);
});

test('deletingAPageSaysWhichPagesStillLinkToIt', async ({ page }) => {
    const slug = uniqueSlug('e2e-verlinkt');
    const target = await createPageWith(slug, { de: { title: `E2E Ziel ${slug}` } }, []);
    const linking = await createPageWith(uniqueSlug('e2e-verlinkend'), { de: { title: `E2E Verweis ${slug}` } }, [
        { type: 'button', id: 'b1', data: { label: { de: 'Hin' }, link: `page:${target.id}` } }]);
    try {
        await page.goto('/admin/pages');
        await page.getByRole('button', { name: `„E2E Ziel ${slug}“ löschen` }).click();
        const dialog = page.getByRole('alertdialog', { name: 'Seite löschen?' });
        await expect(dialog).toContainText(`Achtung: Von „E2E Verweis ${slug}“ führen Knöpfe oder Links hierher`);
        await dialog.getByRole('button', { name: 'Abbrechen' }).click();

        // a page nothing links to: the usual question only
        await page.getByRole('button', { name: `„E2E Verweis ${slug}“ löschen` }).click();
        await expect(dialog).toBeVisible();
        await expect(dialog).not.toContainText('Achtung');
        await dialog.getByRole('button', { name: 'Abbrechen' }).click();
    } finally {
        await deletePage(linking.id);
        await deletePage(target.id);
    }
});
