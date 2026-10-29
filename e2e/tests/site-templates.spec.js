/*
 * Website templates: the collection, a template as a whole website before it is chosen (pages to click through, as on
 * a phone), and the website saved as an own template, looked at and deleted again.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { adminToken } from '../support/token.js';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];
const BASE = process.env.E2E_URL ?? 'http://localhost:8480';

async function axe(page) {
    const result = await new AxeBuilder({ page }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => `${v.id}: ${v.nodes.map(n => n.target).join(' ')}`)).toEqual([]);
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

test('theWebsiteIsSavedAsATemplateLookedAtAndDeletedAgain', async ({ page }) => {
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
