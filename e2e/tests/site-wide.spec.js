/*
 * Menu (main menu, footer) and website settings. Every test puts the demo state back.
 */
import { test, expect } from '@playwright/test';
import { deletePage, findPageBySlug, loadDesign, loadMenu, loadSite, saveDesign, saveMenu, saveSite, uniqueSlug } from '../support/api.js';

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
        // move it to the top, however many entries the footer already has
        for (let number = before.length + 1; number > 1; number--) {
            await footer.getByRole('button', { name: `Eintrag ${number} nach oben` }).click();
        }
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

test('designIsChosenAndAppliedToTheWebsite', async ({ page, request }) => {
    const before = await loadDesign();
    try {
        await page.goto('/admin/design');
        await expect(page.locator('.cayu-design__frame')).toBeVisible();
        // the radios are visually hidden — people click the labels
        await page.locator('label', { hasText: 'Petrol' }).click();
        await page.locator('label', { hasText: 'Seitlich links' }).click();
        await page.locator('label', { hasText: 'Eckig' }).click();
        await page.locator('label', { hasText: 'Systemschrift' }).click();
        await expect(page.getByRole('radio', { name: 'Petrol' })).toBeChecked();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();

        const css = await (await request.get('/assets/design.css')).text();
        expect(css).toContain('palette "teal"');
        expect(css).toContain('--md-sys-shape-corner-full: 0;');
        expect(css).toContain('--md-ref-typeface-plain: system-ui');
        await page.goto('/');
        await expect(page.locator('body')).toHaveClass(/cayu-nav-side/);
        // side navigation: the menu is a column next to the content on large screens
        const header = await page.locator('.cayu-header').boundingBox();
        const main = await page.locator('main').boundingBox();
        expect(header.x + header.width).toBeLessThanOrEqual(main.x + 1);
    } finally {
        await saveDesign(before);
    }
});

test('everyNavigationVariantIsAccessibleOnDesktopAndPhone', async ({ page }) => {
    const { default: AxeBuilder } = await import('@axe-core/playwright');
    const before = await loadDesign();
    const found = {};
    try {
        for (const nav of ['top', 'centered', 'side', 'hamburger']) {
            await saveDesign({ ...before, nav });
            for (const [device, viewport] of [['desktop', { width: 1280, height: 900 }], ['phone', { width: 390, height: 844 }]]) {
                await page.setViewportSize(viewport);
                await page.goto('/kontakt/');
                const result = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze();
                found[`${nav}-${device}`] = result.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`);
                // the menu can always be reached: as a list or behind the menu button
                const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
                if (!(await menu.getByRole('link', { name: 'Kontakt' }).first().isVisible())) {
                    await menu.getByText('Menü', { exact: true }).click();
                }
                await expect(menu.getByRole('link', { name: 'Kontakt' }).first()).toBeVisible();
            }
        }
    } finally {
        await saveDesign(before);
    }
    expect(Object.values(found).flat()).toEqual([]);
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
