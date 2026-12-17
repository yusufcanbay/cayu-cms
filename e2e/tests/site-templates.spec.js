/*
 * Website templates: the collection, a template as a whole website before it is chosen (pages to click through, as on
 * a phone), and the website saved as an own template, looked at and deleted again.
 */
import { test, expect } from '@playwright/test';
import { adminToken } from '../support/token.js';
import { violations } from '../support/axe.js';

const BASE = process.env.E2E_URL ?? 'http://localhost:8480';

async function axe(page) {
    expect(await violations(page)).toEqual([]);
}

test('aTemplateIsClickedThroughAsAWholeWebsiteBeforeItIsChosen', async ({ page }) => {
    await page.goto('/admin/site-templates');
    await expect(page.getByRole('heading', { name: 'Website-Vorlagen', level: 1 })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Arzt- und Therapiepraxis' })).toBeVisible();
    await axe(page);

    await page.getByRole('link', { name: 'Vorlage „Arzt- und Therapiepraxis“ ansehen' }).click();
    await expect(page.getByRole('heading', { name: 'Arzt- und Therapiepraxis', level: 1 })).toBeVisible();
    const frame = page.frameLocator('.cayu-template-preview__frame');
    // the example basics, not the placeholders
    await expect(frame.getByText('Praxis Dr. Sonne').first()).toBeVisible();
    await expect(frame.locator('body')).not.toContainText('[[Name]]');
    await axe(page);

    // a link of the template opens its page in the preview, the website itself stays where it is
    await frame.getByRole('navigation', { name: 'Hauptmenü' }).getByRole('link', { name: 'Team' }).click();
    await expect(page.getByLabel('Seite', { exact: true })).toHaveValue('/team/');
    await expect(page).toHaveURL(/\/admin\/site-templates\/praxis$/);
    await page.getByLabel('Seite', { exact: true }).selectOption({ label: 'Kontakt' });
    await expect(frame.getByRole('heading', { name: 'Kontakt', level: 1 })).toBeVisible();

    await page.getByText('Handy').click();
    const width = await page.locator('.cayu-template-preview__frame').evaluate(element => element.getBoundingClientRect().width);
    expect(width).toBeLessThanOrEqual(392);
});

test('theShopTemplateShowsItsBlackFooterAccessibly', async ({ page }) => {
    await page.goto('/admin/site-templates/laden');
    await expect(page.getByRole('heading', { name: 'Geschäft oder Boutique', level: 1 })).toBeVisible();
    const frame = page.frameLocator('.cayu-template-preview__frame');
    await expect(frame.getByText('Atelier Rosmarin').first()).toBeVisible();
    // black footer with white text: axe checks the contrast of every text in it, also of the opening hours and the links
    const footer = frame.locator('footer.cayu-footer--black');
    await expect(footer).toBeVisible();
    await expect(footer).toHaveCSS('background-color', 'rgb(0, 0, 0)');
    await axe(page);
    await page.getByLabel('Seite', { exact: true }).selectOption({ label: 'Kontakt & Termin' });
    await expect(frame.getByRole('heading', { name: 'Kontakt & Termin', level: 1 })).toBeVisible();
    await axe(page);
});

test('theCentredMenuOpensWhollyOnTheNarrowestPhone', async ({ page }) => {
    // the shop template has the menu in the middle: its list opens centred below the button, never past the left edge
    const narrowest = 320;
    await page.setViewportSize({ width: narrowest, height: 800 });
    await page.goto('/admin/site-templates/laden');
    await page.getByText('Handy').click();
    const frame = page.frameLocator('.cayu-template-preview__frame');
    await frame.getByRole('button', { name: 'Menü' }).click();
    const list = frame.getByRole('list').filter({ hasText: 'Kontakt & Termin' }).filter({ visible: true }).first();
    await expect(list).toBeVisible();
    const [left, right, width] = await list.evaluate(element => {
        const box = element.getBoundingClientRect();
        return [box.left, box.right, document.documentElement.clientWidth];
    });
    expect(left).toBeGreaterThanOrEqual(0);
    expect(right).toBeLessThanOrEqual(width);
});

test('theWebsiteIsSavedAsATemplateLookedAtAndDeletedAgain', async ({ page, browserName }) => {
    // saving makes the website belong to the new template: once (not in both browsers at the same time), and never on a
    // website that belongs to a template of someone working on it
    test.skip(browserName !== 'chromium', 'saving is the same in every browser');
    const state = await (await fetch(`${BASE}/api/admin/site-templates`, { headers: { Authorization: `Bearer ${adminToken()}` } })).json();
    test.skip(state.current !== null, 'the website belongs to a template — saving would take it from there');
    const name = `E2E Vorlage ${Math.random().toString(36).slice(2, 8)}`;
    await page.goto('/admin/site-templates');
    await page.getByLabel('Name der Vorlage').fill(name);
    await page.getByLabel('Kurze Beschreibung (freiwillig)').fill('Aus der Demo-Website');
    await page.getByRole('button', { name: 'Als Vorlage speichern' }).click();
    await expect(page.getByText(`Die Vorlage „${name}“ ist gespeichert.`)).toBeVisible();
    try {
        const tile = page.locator('.cayu-site-templates__item', { hasText: name });
        await expect(tile.getByText('Eigene Vorlage')).toBeVisible();
        await axe(page);

        await tile.getByRole('link', { name: `Vorlage „${name}“ ansehen` }).click();
        await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible();
        await expect(page.frameLocator('.cayu-template-preview__frame').locator('main')).toBeVisible();

        await page.getByRole('link', { name: 'Alle Vorlagen' }).click();
        await page.getByRole('button', { name: `Vorlage „${name}“ löschen` }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Löschen' }).click();
        await expect(page.getByText(`Die Vorlage „${name}“ ist gelöscht.`)).toBeVisible();
        await expect(page.locator('.cayu-site-templates__item', { hasText: name })).toHaveCount(0);
    } finally {
        // never left behind in the collection, even when a step fails
        const response = await fetch(`${BASE}/api/admin/site-templates`, { headers: { Authorization: `Bearer ${adminToken()}` } });
        const { templates } = await response.json();
        for (const template of templates.filter(found => found.name === name)) {
            await fetch(`${BASE}/api/admin/site-templates/${template.key}`, { method: 'DELETE', headers: { Authorization: `Bearer ${adminToken()}` } });
        }
    }
});

test('aTemplateDownloadedAsZipIsUploadedIntoTheCollection', async ({ page }) => {
    const response = await fetch(`${BASE}/api/admin/site-templates/handwerk/download?name=${encodeURIComponent('E2E Handwerk ' + Math.random().toString(36).slice(2, 8))}`,
        { headers: { Authorization: `Bearer ${adminToken()}` } });
    expect(response.ok).toBe(true);
    const zip = Buffer.from(await response.arrayBuffer());
    await page.goto('/admin/site-templates');
    await page.getByLabel('Vorlage (.zip)').setInputFiles({ name: 'vorlage.zip', mimeType: 'application/zip', buffer: zip });
    await axe(page);
    await page.getByRole('button', { name: 'Vorlage hochladen' }).click();
    const notice = page.getByText(/Die Vorlage „E2E Handwerk [a-z0-9]+“ ist in der Sammlung\./);
    await expect(notice).toBeVisible();
    const name = (await notice.textContent()).match(/„(.+)“/)[1];
    try {
        await expect(page.locator('.cayu-site-templates__item', { hasText: name }).getByText('Eigene Vorlage')).toBeVisible();
    } finally {
        const list = await fetch(`${BASE}/api/admin/site-templates`, { headers: { Authorization: `Bearer ${adminToken()}` } });
        const { templates } = await list.json();
        for (const template of templates.filter(found => found.name === name)) {
            await fetch(`${BASE}/api/admin/site-templates/${template.key}`, { method: 'DELETE', headers: { Authorization: `Bearer ${adminToken()}` } });
        }
    }
});
