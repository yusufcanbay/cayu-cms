/*
 * A person of the editorial team with an area (ticket #34) sees all files, but changes and deletes only their own: a file someone else uploaded
 * opens only to look at — no fields to type in, no delete, a hint why. Signs in with password + code (no passkey), in every browser.
 */
import { test, expect } from '@playwright/test';
import { createPage, createUser, deleteMedia, deletePage, deleteUser, setAreas, uniqueSlug, uploadMediaFile } from '../support/api.js';
import { violations } from '../support/axe.js';
import { png } from '../support/images.js';
import { totp } from '../support/totp.js';

test.use({ extraHTTPHeaders: {} });

/** Size of the test images (pixels) — small, the content does not matter here. */
const IMAGE_SIZE = 200;

test('editorWithAnAreaChangesOnlyOwnFiles', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const name = `E2E Bereich ${suffix}`;
    const loginName = `e2e-bereich-${suffix}`;
    const foreignName = uniqueSlug('e2e-fremd');
    const ownName = uniqueSlug('e2e-eigen');
    const area = await createPage(uniqueSlug('e2e-bereich'), 'E2E Bereich');
    const foreign = await uploadMediaFile(`${foreignName}.png`, 'image/png', png(IMAGE_SIZE, IMAGE_SIZE));
    const { user, inviteToken } = await createUser(name, 'EDITOR');
    try {
        await setAreas(user.id, [area.id]);
        await page.goto(`/admin/invite#${inviteToken}`);
        await page.getByRole('button', { name: 'Passwort und Code einrichten' }).click();
        await page.getByLabel('Anmeldename').fill(loginName);
        await page.getByLabel('Passwort', { exact: true }).fill('ein ganzer Satz als Passwort');
        await page.getByLabel('Passwort wiederholen').fill('ein ganzer Satz als Passwort');
        const secret = await page.getByLabel('Schlüssel für die App').textContent();
        await page.getByLabel('Code aus der App').fill(totp(secret));
        await page.getByRole('button', { name: 'Einrichten' }).click();
        await page.getByRole('button', { name: 'Weiter zur Verwaltung' }).click();

        await page.goto('/admin/media');
        await page.getByLabel('Hochladen').setInputFiles({ name: `${ownName}.png`, mimeType: 'image/png', buffer: png(IMAGE_SIZE, IMAGE_SIZE) });
        await expect(page.getByText('1 Datei(en) hochgeladen.')).toBeVisible();
        // the grid is drawn again with the new file first: wait for it, so a click does not land on a card that moves
        await expect(page.getByRole('button', { name: new RegExp(ownName) })).toBeVisible();

        // someone else's file: only to look at
        await page.getByRole('button', { name: new RegExp(foreignName) }).click();
        const dialog = page.getByRole('dialog', { name: 'Medium bearbeiten' });
        await expect(dialog.getByText('Diese Datei hat jemand anderes hochgeladen.', { exact: false })).toBeVisible();
        await expect(dialog.getByLabel('Dateiname')).not.toBeEditable();
        await expect(dialog.getByRole('button', { name: 'Löschen' })).toHaveCount(0);
        await expect(dialog.getByRole('button', { name: 'Speichern' })).toHaveCount(0);
        expect(await violations(page)).toEqual([]);
        await dialog.getByRole('button', { name: 'Schließen' }).click();
        await expect(dialog).toHaveCount(0);

        // the own one: changed and deleted as always
        await page.getByRole('button', { name: new RegExp(ownName) }).click();
        await expect(dialog.getByLabel('Dateiname')).toBeEditable();
        await dialog.getByRole('button', { name: 'Löschen' }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Löschen' }).click();
        await expect(page.getByText(new RegExp(`„${ownName}\\.\\w+“ ist gelöscht\\.`))).toBeVisible();
    } finally {
        await deleteUser(user.id);
        await deleteMedia(foreign.id);
        await deletePage(area.id);
    }
});
