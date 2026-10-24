/*
 * Editor: texts typed directly in the page, view switch with missing texts, components inserted/moved/deleted,
 * side panel, publishing — each test on its own page.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deletePage, loadPage, uniqueSlug } from '../support/api.js';

const HERO = { type: 'hero', id: 'hero', data: { heading: { de: 'Hallo Welt' } } };
const HOURS = { type: 'opening-hours', id: 'hours', data: { days: [{ day: 'mon', from: '08:00', to: '12:00' }] } };

let page;

test.afterEach(async () => {
    if (page) {
        await deletePage(page.id);
        page = null;
    }
});

async function openEditor(browserPage, translations, blocks) {
    page = await createPageWith(uniqueSlug('e2e-editor'), translations, blocks);
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    await expect(frame.locator('[data-cayu-block]').first()).toBeVisible();
    return frame;
}

async function saved(browserPage) {
    await expect(browserPage.getByRole('status').filter({ hasText: /^Gespeichert$/ })).toBeVisible();
}

test('textTypedInThePageIsSavedAutomatically', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [HERO]);

    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    await heading.click();
    await heading.press('End');
    await heading.pressSequentially(' und Hallo Musterstadt');
    await saved(browserPage);

    expect((await loadPage(page.id)).content.blocks[0].data.heading.de).toBe('Hallo Welt und Hallo Musterstadt');
});

test('englishViewShowsMissingTextsUntilTheyAreFilled', async ({ page: browserPage }) => {
    await openEditor(browserPage, { de: { title: 'Editor' }, en: { title: 'Editor EN' } }, [HERO]);
    const en = browserPage.getByRole('button', { name: /^EN/ });
    await expect(en).toContainText('1');

    await en.click();
    await expect(en).toHaveAttribute('aria-pressed', 'true');
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    await expect(heading).toHaveClass(/cayu-missing/);

    await heading.click();
    await heading.pressSequentially('Hello world');
    await saved(browserPage);
    await expect(en).not.toContainText('1');
    expect((await loadPage(page.id)).content.blocks[0].data.heading).toEqual({ de: 'Hallo Welt', en: 'Hello world' });
});

test('componentsAreInsertedMovedAndDeleted', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [HERO, HOURS]);

    await frame.locator('[data-cayu-block="hero"]').hover();
    await frame.getByRole('button', { name: 'Komponente unter Hero einfügen' }).click();
    await browserPage.getByRole('dialog', { name: 'Komponente einfügen' }).getByRole('button', { name: /^Überschrift/ }).click();
    await saved(browserPage);
    let blocks = (await loadPage(page.id)).content.blocks;
    expect(blocks.map(b => b.type)).toEqual(['hero', 'heading', 'opening-hours']);

    const newId = blocks[1].id;
    await frame.locator(`[data-cayu-block="${newId}"]`).hover();
    await frame.getByRole('button', { name: 'Überschrift nach unten' }).click();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks.map(b => b.type)).toEqual(['hero', 'opening-hours', 'heading']);

    await frame.locator(`[data-cayu-block="${newId}"]`).hover();
    await frame.getByRole('button', { name: 'Überschrift löschen' }).click();
    await browserPage.getByRole('alertdialog').getByRole('button', { name: 'Löschen' }).click();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks.map(b => b.type)).toEqual(['hero', 'opening-hours']);
});

test('sidePanelChangesTimesAndAddsEntries', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [HOURS]);

    await frame.locator('[data-cayu-block="hours"]').hover();
    await frame.getByRole('button', { name: 'Einstellungen von Öffnungszeiten' }).click();
    const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
    await expect(panel.getByRole('heading', { name: 'Öffnungszeiten' })).toBeVisible();

    await panel.getByLabel('Bis', { exact: true }).fill('13:30');
    await panel.getByLabel('Bis', { exact: true }).blur();
    await saved(browserPage);
    await expect(frame.locator('.cayu-hours')).toContainText('08:00–13:30');

    await panel.getByRole('button', { name: 'Eintrag hinzufügen' }).click();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks[0].data.days).toHaveLength(2);
});

test('publishingFromTheEditorReportsTheLanguages', async ({ page: browserPage, request }) => {
    await openEditor(browserPage, { de: { title: 'Editor' }, en: { title: 'Editor EN' } }, [HERO]);
    await browserPage.getByRole('button', { name: 'Veröffentlichen' }).click();

    await expect(browserPage.getByText('Veröffentlicht: DE. Noch nicht: EN (1 Texte fehlen).')).toBeVisible();
    const slug = (await loadPage(page.id)).translations.de.slug;
    expect((await request.get(`/${slug}/`)).status()).toBe(200);
});

test('postDateIsChosenInThePageSettings', async ({ page: browserPage }) => {
    page = await createPageWith(uniqueSlug('e2e-beitrag'), { de: { title: 'Ein Beitrag' } }, [], 'POST');
    await browserPage.goto(`/admin/pages/${page.id}`);
    await browserPage.getByRole('button', { name: 'Seite', exact: true }).click();

    await browserPage.getByLabel('Datum des Beitrags').fill('2025-03-14');
    await browserPage.getByLabel('Datum des Beitrags').blur();
    await saved(browserPage);
    expect((await loadPage(page.id)).postDate).toBe('2025-03-14');
});
