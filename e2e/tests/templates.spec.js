/*
 * Page templates: a new page from a built-in template, an own template saved from a page, used and deleted again.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { createPageWith, deletePage, deletePageTemplatesNamed, findPageBySlug, loadPage, uniqueSlug } from '../support/api.js';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

const cleanup = [];
const templates = [];

test.afterEach(async () => {
    while (cleanup.length) {
        await deletePage(cleanup.pop());
    }
    while (templates.length) {
        await deletePageTemplatesNamed(templates.pop());
    }
});

async function openNewPageDialog(page, title) {
    await page.goto('/admin/pages');
    await page.getByRole('button', { name: 'Neue Seite' }).click();
    const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
    await dialog.getByLabel('Titel').fill(title);
    await dialog.getByLabel('Im Hauptmenü').selectOption({ label: 'Nicht im Menü' });
    return dialog;
}

test('newPageStartsWithTheBlocksOfABuiltInTemplate', async ({ page }) => {
    const title = `E2E Kontakt ${uniqueSlug('t')}`;
    const dialog = await openNewPageDialog(page, title);
    const slug = await dialog.getByLabel('Adresse').inputValue();

    await dialog.getByLabel('Vorlage').selectOption({ label: 'Kontakt & Anfahrt' });
    await expect(dialog.getByText('Kontakt-Box, Öffnungszeiten und Landkarte — mit Beispieltexten.')).toBeVisible();
    const result = await new AxeBuilder({ page }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => v.id)).toEqual([]);
    await dialog.getByRole('button', { name: 'Anlegen' }).click();
    await expect(page.getByText(`„${title}“ ist angelegt.`)).toBeVisible();

    const created = await findPageBySlug(slug);
    cleanup.push(created.id);
    const blocks = (await loadPage(created.id)).content.blocks;
    expect(blocks.map(b => b.type)).toEqual(['text', 'contact-box', 'opening-hours', 'map']);
    expect(blocks[1].data.heading).toEqual({ de: 'So erreichen Sie uns', en: 'How to reach us' });
});

test('ownTemplateIsSavedUsedAndDeleted', async ({ page }) => {
    const source = await createPageWith(uniqueSlug('e2e-vorlage'), { de: { title: 'Vorlagen-Quelle' } }, [
        { type: 'heading', id: 'h', data: { text: { de: 'Unser Angebot' } } },
        { type: 'faq', id: 'faq', data: { items: [{ question: { de: 'Frage?' }, answer: { de: 'Antwort.' } }] } },
    ]);
    cleanup.push(source.id);
    const name = `E2E-Vorlage ${uniqueSlug('v')}`;
    templates.push(name);

    await page.goto(`/admin/pages/${source.id}`);
    await expect(page.frameLocator('.cayu-editor__frame').locator('[data-cayu-block]').first()).toBeVisible();
    await page.getByRole('button', { name: 'Seite', exact: true }).click();
    await page.getByRole('button', { name: 'Als Vorlage speichern' }).click();
    const prompt = page.getByRole('dialog', { name: 'Als Vorlage speichern' });
    await prompt.getByLabel('Name der Vorlage').fill(name);
    await prompt.getByRole('button', { name: 'Speichern' }).click();
    await expect(page.getByText(`Vorlage „${name}“ ist gespeichert.`)).toBeVisible();

    const title = `E2E Aus Vorlage ${uniqueSlug('t')}`;
    const dialog = await openNewPageDialog(page, title);
    const slug = await dialog.getByLabel('Adresse').inputValue();
    await dialog.getByLabel('Vorlage').selectOption({ label: name });
    await expect(dialog.getByText('Überschrift, Fragen und Antworten')).toBeVisible();
    await dialog.getByRole('button', { name: 'Anlegen' }).click();
    await expect(page.getByText(`„${title}“ ist angelegt.`)).toBeVisible();
    const created = await findPageBySlug(slug);
    cleanup.push(created.id);
    expect((await loadPage(created.id)).content.blocks[0].data.text).toEqual({ de: 'Unser Angebot' });

    const again = await openNewPageDialog(page, 'Egal');
    await again.getByLabel('Vorlage').selectOption({ label: name });
    const question = page.getByRole('alertdialog', { name: 'Vorlage löschen?' });

    // Escape in the question only closes the question: the dialog below stays open, the template stays chosen
    await again.getByRole('button', { name: 'Diese Vorlage löschen' }).click();
    await expect(question).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(question).toHaveCount(0);
    await expect(again).toBeVisible();
    await expect(again.getByLabel('Vorlage').locator('option:checked')).toHaveText(name);

    await again.getByRole('button', { name: 'Diese Vorlage löschen' }).click();
    await question.getByRole('button', { name: 'Löschen' }).click();
    await expect(again.getByLabel('Vorlage').locator('option', { hasText: name })).toHaveCount(0);
    await expect(again.getByLabel('Vorlage')).toHaveValue('');
});

test('legalNoticeFromTheTemplateStaysOfflineUntilThePlaceholdersAreFilledIn', async ({ page }) => {
    const title = `E2E Impressum ${uniqueSlug('t')}`;
    const dialog = await openNewPageDialog(page, title);
    const slug = await dialog.getByLabel('Adresse').inputValue();
    await dialog.getByLabel('Vorlage').selectOption({ label: 'Impressum' });
    await expect(dialog.getByText(/Keine Rechtsberatung/)).toBeVisible();
    await dialog.getByRole('button', { name: 'Anlegen' }).click();
    await expect(page.getByText(`„${title}“ ist angelegt.`)).toBeVisible();
    const created = await findPageBySlug(slug);
    cleanup.push(created.id);

    // every text with a [[…]] spot is marked like a missing text, and the page cannot go online
    await page.goto(`/admin/pages/${created.id}`);
    const frame = page.frameLocator('.cayu-editor__frame');
    await expect(frame.locator('.cayu-missing').filter({ hasText: '[[Name der Praxis' }).first()).toBeVisible();
    await page.getByRole('button', { name: 'Veröffentlichen' }).click();
    await expect(page.getByRole('alert')).toContainText('nicht veröffentlicht werden');
    const result = await new AxeBuilder({ page }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => v.id)).toEqual([]);
});

