/*
 * Accessibility hints on the content: marked in the editor, asked about before publishing (publishing anyway stays
 * possible), and listed for the whole website — each one leads to its place in the editor.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deletePage, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

const VAGUE = { type: 'text', id: 'vage', data: { text: { de: '<p>Den Anmeldebogen gibt es <a href="/anmeldung/">hier</a>.</p>' } } };
const SHOUTED = { type: 'heading', id: 'laut', data: { text: { de: 'BITTE VORHER ANRUFEN DANKE' }, level: 2 } };
const FINE = { type: 'text', id: 'gut', data: { text: { de: '<p>Den <a href="/anmeldung/">Anmeldebogen</a> bitte mitbringen.</p>' } } };

test('hintsAreMarkedAskedBeforePublishingAndLeadToTheirPlace', async ({ page: browserPage }) => {
    const page = await createPageWith(uniqueSlug('e2e-hinweise'), { de: { title: 'E2E Hinweise' } }, [SHOUTED, VAGUE]);
    try {
        await browserPage.goto(`/admin/pages/${page.id}`);
        const frame = browserPage.frameLocator('.cayu-editor__frame');
        // in the editor: at the block, while working on it
        await expect(frame.locator('[data-cayu-block="vage"] .cayu-edit-notice')).toContainText('Link „hier“');
        await expect(frame.locator('[data-cayu-block="laut"] .cayu-edit-notice')).toContainText('Großbuchstaben');

        // publishing asks first — "show" leads to the block, nothing went online
        await browserPage.getByRole('button', { name: 'Veröffentlichen' }).click();
        const dialog = browserPage.getByRole('dialog', { name: 'Bevor die Seite online geht' });
        await expect(dialog).toContainText('2 Hinweise zur Barrierefreiheit');
        await expect(dialog.getByRole('button', { name: 'Zurück zur Seite' })).toBeFocused();
        expect(await violations(browserPage)).toEqual([]);
        await dialog.getByRole('button', { name: 'In der Seite zeigen: Link „hier“' }).click();
        await expect(dialog).toBeHidden();
        await expect(browserPage.getByRole('complementary').getByRole('heading', { name: 'Text' })).toBeVisible();
        await expect(browserPage.getByText(/^Veröffentlicht: /)).toHaveCount(0);

        // publishing anyway: only hints
        await browserPage.getByRole('button', { name: 'Veröffentlichen' }).click();
        await dialog.getByRole('button', { name: 'Trotzdem veröffentlichen' }).click();
        await expect(browserPage.getByText(/^Veröffentlicht: /)).toBeVisible();

        // the overview of the website names the page; its hint opens the editor at the block
        await browserPage.goto('/admin/accessibility');
        const section = browserPage.getByRole('region', { name: /E2E Hinweise/ });
        await expect(section).toContainText('Link „hier“');
        expect(await violations(browserPage)).toEqual([]);
        await section.getByRole('link', { name: 'In der Seite zeigen: Link „hier“' }).click();
        await expect(browserPage).toHaveURL(new RegExp(`/admin/pages/${page.id}\\?view=de&block=vage$`));
        await expect(browserPage.getByRole('complementary').getByRole('heading', { name: 'Text' })).toBeVisible();
    } finally {
        await deletePage(page.id);
    }
});

test('pageWithoutHintsGoesOnlineWithoutAQuestion', async ({ page: browserPage }) => {
    const page = await createPageWith(uniqueSlug('e2e-ohne-hinweise'), { de: { title: 'E2E Ohne Hinweise' } }, [FINE]);
    try {
        await browserPage.goto(`/admin/pages/${page.id}`);
        await expect(browserPage.frameLocator('.cayu-editor__frame').locator('[data-cayu-block="gut"]')).toBeVisible();
        await browserPage.getByRole('button', { name: 'Veröffentlichen' }).click();
        await expect(browserPage.getByText(/^Veröffentlicht: /)).toBeVisible();
        await expect(browserPage.getByRole('dialog')).toHaveCount(0);
    } finally {
        await deletePage(page.id);
    }
});
