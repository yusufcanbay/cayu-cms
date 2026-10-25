/*
 * Versions in the editor: saves are listed, an earlier version is shown read-only and restored as the new draft.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deletePage, loadPage, uniqueSlug } from '../support/api.js';

const HERO = { type: 'hero', id: 'hero', data: { heading: { de: 'Hallo Welt' } } };

let page;

test.afterEach(async () => {
    if (page) {
        await deletePage(page.id);
        page = null;
    }
});

test('earlierVersionIsShownAndRestored', async ({ page: browserPage }) => {
    page = await createPageWith(uniqueSlug('e2e-versionen'), { de: { title: 'Versionen' } }, [HERO]);
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    await heading.click();
    await heading.press('End');
    await heading.pressSequentially(' und Tschüss');
    await expect(browserPage.getByRole('status').filter({ hasText: /^Gespeichert$/ })).toBeVisible();

    await browserPage.getByRole('button', { name: 'Versionen' }).click();
    const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
    const versions = panel.getByRole('listitem');
    await expect(versions).toHaveCount(2);
    await expect(versions.nth(0)).toContainText('Bearbeitet');
    await expect(versions.nth(0)).toContainText('Aktueller Stand');
    await expect(versions.nth(1)).toContainText('Erstellt');

    // the earlier version: shown in the page, but not editable
    await versions.nth(1).getByRole('button', { name: /^Version vom .* ansehen$/ }).click();
    await expect(browserPage.getByText(/Sie sehen die Version vom/)).toBeVisible();
    await expect(frame.getByRole('heading', { name: 'Hallo Welt', exact: true })).toBeVisible();
    await expect(frame.getByRole('textbox')).toHaveCount(0);
    await expect(browserPage.getByRole('button', { name: 'Veröffentlichen' })).toBeDisabled();

    await browserPage.getByRole('button', { name: 'Diese Version wiederherstellen' }).click();
    await browserPage.getByRole('alertdialog').getByRole('button', { name: 'Wiederherstellen' }).click();
    await expect(browserPage.getByText(/wiederhergestellt — noch nicht veröffentlicht/)).toBeVisible();
    await expect(frame.getByRole('textbox', { name: 'Überschrift' })).toHaveText('Hallo Welt');
    expect((await loadPage(page.id)).content.blocks[0].data.heading.de).toBe('Hallo Welt');
    await expect(versions.nth(0)).toContainText('Wiederhergestellt');
    // the edited state stays available as a version
    await expect(versions).toHaveCount(3);
});
