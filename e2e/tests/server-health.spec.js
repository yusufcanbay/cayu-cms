/*
 * The state of the server under Settings: the people of a website have no access to the server, so the admin shows what runs behind it —
 * the same checks Docker reads (/q/health/ready, closed to the outside), and the room on the disk. When something is wrong the server mails
 * (only on a server with HTTPS — the local Docker runs over http, so here only the address for it is set).
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';
import { loadWarnings, saveWarnings } from '../support/api.js';

test('stateOfTheServerShowsEveryPartInWordsAndIsCheckedAgain', async ({ page, request }) => {
    await page.goto('/admin/settings');
    const section = page.getByRole('region', { name: 'Zustand des Servers' });
    await expect(section.getByText('Alles in Ordnung.')).toBeVisible();
    // each part says in words that it is fine — not by colour alone — and the folders how much room is left
    for (const part of ['Datenbank', 'Ordner der Website', 'Ordner der Medien']) {
        const line = section.getByRole('listitem').filter({ hasText: part });
        await expect(line.getByText('In Ordnung')).toBeVisible();
    }
    await expect(section.getByRole('listitem').filter({ hasText: 'Ordner der Medien' }).getByText(/frei$/)).toBeVisible();
    // the disk says of how much — and whom the server tells when something is wrong
    const disk = section.getByRole('listitem').filter({ hasText: 'Speicherplatz' });
    await expect(disk.getByText('In Ordnung')).toBeVisible();
    await expect(disk.getByText(/frei von/)).toBeVisible();
    await expect(section.getByText(/schickt eine Mail — an wen, stellen Sie unter „E-Mail-Versand“ ein/)).toBeVisible();
    expect(await violations(page)).toEqual([]);

    await section.getByRole('button', { name: 'Erneut prüfen' }).click();
    await expect(section.getByText('Alles in Ordnung.')).toBeVisible();

    // the checks themselves stay inside the server
    expect((await request.get('/q/health/ready')).status()).toBe(404);
});

test('warningsGoToTheAddressSetForThemOrToTheMainAddress', async ({ page }) => {
    // the address of this installation stays as it was
    const before = await loadWarnings();
    try {
        await saveWarnings({ to: '' });
        await page.goto('/admin/settings');
        const section = page.getByRole('region', { name: 'E-Mail-Versand' });
        const field = section.getByLabel('Warnungen an');
        const save = section.getByRole('button', { name: 'Adresse für Warnungen speichern' });
        await expect(field).toHaveValue('');

        // set → saved, still there after a reload
        await field.fill('technik@example.org');
        await save.click();
        await expect(section.getByText('Gespeichert — Warnungen gehen an technik@example.org.')).toBeVisible();
        expect(await violations(page)).toEqual([]);
        await page.reload();
        await expect(field).toHaveValue('technik@example.org');

        // emptied → to the main address again
        await field.fill('');
        await save.click();
        await expect(section.getByText('Gespeichert — Warnungen gehen an die Mail-Adresse der Hauptadresse.')).toBeVisible();
        expect((await loadWarnings()).to).toBe('');

        // and set once more
        await field.fill('technik@example.org');
        await save.click();
        await expect(section.getByText('Gespeichert — Warnungen gehen an technik@example.org.')).toBeVisible();
        expect((await loadWarnings()).to).toBe('technik@example.org');

        // no mail address: the browser says so before anything is sent
        await field.fill('keine adresse');
        await save.click();
        expect(await field.evaluate((input) => input.validity.valid)).toBe(false);
        expect((await loadWarnings()).to).toBe('technik@example.org');
    } finally {
        await saveWarnings({ to: before.to });
    }
});
